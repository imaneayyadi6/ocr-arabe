package com.example.ocr.document;

import com.example.ocr.image.FichierNonLisibleException;
import com.example.ocr.image.ImageLoader;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.apache.tika.mime.MediaType;
import org.springframework.stereotype.Component;

/** Lit n'importe quel document pris en charge, selon son contenu reel (jamais selon sa seule extension). */
@Component
@RequiredArgsConstructor
public class LecteurDocument {

    /** En dessous, un document bureautique est considere comme un scan colle dans la page. */
    private static final int TEXTE_MIN = 30;

    private final LecteurBureautique bureautique;
    private final LecteurPdf pdf;
    private final LecteurPage page;
    private final LecteurCodesBarres codesBarres;

    public ContenuDocument lire(byte[] contenu, String nom, boolean avecCodes) {
        MediaType type = bureautique.type(contenu, nom);
        if (type.getSubtype().equals("pdf")) {
            return pdf.lire(contenu, avecCodes);
        }
        if (type.getType().equals("image")) {
            BufferedImage image = ImageLoader.charger(contenu);
            return new ContenuDocument(1, false, page.lire(image, 1),
                    avecCodes ? codesBarres.lire(image, 1) : List.of(), List.of());
        }
        if (!LecteurBureautique.accepte(type)) {
            throw new FichierNonLisibleException("Format non pris en charge : envoyez un PDF, un document Word, Excel, "
                    + "PowerPoint, OpenOffice, EPUB, RTF, HTML, un fichier texte ou une image.");
        }
        return bureautique(contenu, nom, type, avecCodes);
    }

    private ContenuDocument bureautique(byte[] contenu, String nom, MediaType type, boolean avecCodes) {
        LecteurBureautique.Resultat r = bureautique.lire(contenu, nom);
        List<LigneDocument> lignes = new ArrayList<>(r.lignes());
        List<ReferenceTrouvee> codes = new ArrayList<>();
        List<String> alertes = new ArrayList<>();
        if (r.tronque()) {
            alertes.add("Document tres long : seul le debut est lu");
        }
        if (r.imagesIgnorees()) {
            alertes.add("Certaines images du document ne sont pas lues (trop nombreuses ou trop lourdes)");
        }
        boolean scan = lignes.stream().mapToLong(l -> l.texte().chars().filter(Character::isLetterOrDigit).count())
                .sum() < TEXTE_MIN;
        for (byte[] octets : avecCodes || scan ? r.images() : List.<byte[]>of()) {
            BufferedImage image;
            try {
                image = ImageLoader.charger(octets);
            } catch (FichierNonLisibleException e) {
                continue; // une image abimee n'empeche pas de lire le document
            }
            if (scan) {
                lignes.addAll(page.lire(image, null));
            }
            if (avecCodes) {
                codes.addAll(codesBarres.lire(image, null));
            }
        }
        return new ContenuDocument(null, LecteurBureautique.tableur(type), lignes, codes, alertes);
    }
}
