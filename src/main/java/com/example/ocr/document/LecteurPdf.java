package com.example.ocr.document;

import com.example.ocr.image.FichierNonLisibleException;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.DrawObject;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.contentstream.operator.state.Concatenate;
import org.apache.pdfbox.contentstream.operator.state.Restore;
import org.apache.pdfbox.contentstream.operator.state.Save;
import org.apache.pdfbox.contentstream.operator.state.SetGraphicsStateParameters;
import org.apache.pdfbox.contentstream.operator.state.SetMatrix;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;
import org.springframework.stereotype.Component;

/**
 * Lit un PDF page par page : le texte du fichier quand il existe (exact), l'OCR quand la page est un
 * scan, et les codes-barres dans tous les cas.
 */
@Component
@RequiredArgsConstructor
public class LecteurPdf {

    static final int PAGES_MAX = 20;
    private static final float DPI = 200f;
    /** Seconde lecture, plus fine, pour les petits codes-barres. */
    private static final float DPI_CODES = 300f;
    private static final double PIXELS_MAX = 20_000_000;
    /** En dessous, la page est consideree comme un scan. */
    private static final int TEXTE_MIN = 30;
    /** Une image qui couvre cette part de la page est un scan, meme avec un peu de texte par-dessus. */
    private static final double PART_SCAN = 0.4;

    private final LecteurPage lecteurPage;
    private final LecteurCodesBarres lecteurCodes;

    ContenuDocument lire(byte[] contenu, boolean codesBarres) {
        try (PDDocument pdf = Loader.loadPDF(contenu)) {
            int total = pdf.getNumberOfPages(), pages = Math.min(total, PAGES_MAX);
            if (total == 0) {
                throw new FichierNonLisibleException("Le PDF ne contient aucune page.");
            }
            List<LigneDocument> lignes = new ArrayList<>();
            List<ReferenceTrouvee> codes = new ArrayList<>();
            List<String> alertes = new ArrayList<>();
            if (total > pages) {
                alertes.add("Document de " + total + " pages : seules les " + pages + " premieres sont lues");
            }
            PDFRenderer rendu = new PDFRenderer(pdf);
            for (int p = 0; p < pages; p++) {
                PDPage page = pdf.getPage(p);
                List<LigneDocument> texte = texte(pdf, p + 1);
                int lettres = texte.stream().mapToInt(l -> (int) l.texte().chars()
                        .filter(Character::isLetterOrDigit).count()).sum();
                Images images = new Images(page);
                boolean scan = lettres < TEXTE_MIN || images.partMax > PART_SCAN;
                lignes.addAll(texte);
                if (!scan && !codesBarres) {
                    continue;
                }
                BufferedImage image = rendu.renderImageWithDPI(p, dpi(page, DPI), ImageType.RGB);
                if (scan) {
                    lignes.addAll(lecteurPage.lire(image, p + 1));
                }
                if (codesBarres) {
                    codes.addAll(lecteurCodes.lire(image, p + 1));
                    if (images.presentes) {
                        // les doublons sont retires par ExtracteurReferences
                        codes.addAll(lecteurCodes.lire(rendu.renderImageWithDPI(p, dpi(page, DPI_CODES), ImageType.RGB),
                                p + 1));
                    }
                }
            }
            return new ContenuDocument(total, false, lignes, codes, alertes);
        } catch (IOException e) {
            // inclut les PDF proteges par mot de passe
            throw new FichierNonLisibleException("PDF abime, protege ou illisible.", e);
        }
    }

    // une page geante (plan, affiche) est rendue moins finement, pour ne pas epuiser la memoire
    private static float dpi(PDPage page, float voulu) {
        double pouces = page.getCropBox().getWidth() / 72.0 * (page.getCropBox().getHeight() / 72.0);
        return (float) Math.min(voulu, Math.sqrt(PIXELS_MAX / Math.max(pouces, 0.01)));
    }

    private static List<LigneDocument> texte(PDDocument pdf, int page) throws IOException {
        PDFTextStripper lecteur = new TexteAvecColonnes();
        lecteur.setSortByPosition(true);
        lecteur.setStartPage(page);
        lecteur.setEndPage(page);
        return lecteur.getText(pdf).lines().filter(l -> !l.isBlank())
                .map(l -> new LigneDocument(l.strip(), SourceTexte.TEXTE, page)).toList();
    }

    /** Met une tabulation la ou le vide entre deux mots est celui d'une colonne, pas d'une espace. */
    private static final class TexteAvecColonnes extends PDFTextStripper {

        private static final double VIDE_COLONNE = 1.2;
        private TextPosition precedent;

        @Override
        protected void writeWordSeparator() {
            // la separation est ecrite avec le mot suivant, une fois le vide connu
        }

        @Override
        protected void writeLineSeparator() throws IOException {
            precedent = null;
            super.writeLineSeparator();
        }

        @Override
        protected void writeString(String mot, List<TextPosition> positions) throws IOException {
            if (precedent != null && !positions.isEmpty()) {
                double vide = positions.getFirst().getXDirAdj() - precedent.getXDirAdj() - precedent.getWidthDirAdj();
                super.writeString(vide > VIDE_COLONNE * precedent.getFontSizeInPt() ? "\t" : " ");
            }
            super.writeString(mot);
            if (!positions.isEmpty()) {
                precedent = positions.getLast();
            }
        }
    }

    /** Taille des images dessinees sur la page. */
    private static final class Images extends PDFStreamEngine {

        private final double surface;
        private double partMax;
        private boolean presentes;

        Images(PDPage page) throws IOException {
            surface = Math.max(1, page.getCropBox().getWidth() * page.getCropBox().getHeight());
            addOperator(new Concatenate(this));
            addOperator(new DrawObject(this));
            addOperator(new SetGraphicsStateParameters(this));
            addOperator(new Save(this));
            addOperator(new Restore(this));
            addOperator(new SetMatrix(this));
            processPage(page);
        }

        @Override
        protected void processOperator(Operator op, List<COSBase> operandes) throws IOException {
            if ("Do".equals(op.getName()) && !operandes.isEmpty() && operandes.getFirst() instanceof COSName nom) {
                PDXObject objet = getResources().getXObject(nom);
                if (objet instanceof PDImageXObject) {
                    Matrix m = getGraphicsState().getCurrentTransformationMatrix();
                    double aire = Math.abs(m.getScaleX() * m.getScaleY() - m.getShearX() * m.getShearY());
                    presentes = true;
                    partMax = Math.max(partMax, aire / surface);
                } else if (objet instanceof PDFormXObject form) {
                    showForm(form);
                }
            } else {
                super.processOperator(op, operandes);
            }
        }
    }
}
