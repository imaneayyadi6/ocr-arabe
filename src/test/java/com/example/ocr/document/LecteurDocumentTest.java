package com.example.ocr.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ocr.image.FichierNonLisibleException;
import com.example.ocr.paddle.ModelesPaddle;
import com.example.ocr.recto.BlocTexte;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.util.Units;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

/** De vrais petits fichiers, fabriques ici, dans chaque format. */
class LecteurDocumentTest {

    private static final String TEL = "+212612345678";

    private final ModelesPaddle modeles = mock(ModelesPaddle.class);
    private final LecteurPage page = new LecteurPage(modeles);
    private final LecteurCodesBarres codes = new LecteurCodesBarres();
    private final LecteurDocument lecteur = new LecteurDocument(new LecteurBureautique(), new LecteurPdf(page, codes),
            page, codes);

    private List<ReferenceTrouvee> chercher(byte[] contenu, String nom, TypeReference type) {
        return ExtracteurReferences.extraire(lecteur.lire(contenu, nom, type == TypeReference.CODE_BARRES),
                EnumSet.of(type), List.of());
    }

    private void verifierTelephone(byte[] contenu, String nom) {
        assertThat(chercher(contenu, nom, TypeReference.TELEPHONE)).as(nom).singleElement()
                .extracting(ReferenceTrouvee::valeur).isEqualTo(TEL);
    }

    static BufferedImage code(String valeur, BarcodeFormat format, int l, int h) throws Exception {
        BitMatrix m = new MultiFormatWriter().encode(valeur, format, l, h);
        BufferedImage i = new BufferedImage(m.getWidth(), m.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < i.getHeight(); y++) {
            for (int x = 0; x < i.getWidth(); x++) {
                i.setRGB(x, y, m.get(x, y) ? 0 : 0xFFFFFF);
            }
        }
        return i;
    }

    private static byte[] zip(Map<String, String> fichiers, String type) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(o)) {
            byte[] t = type.getBytes(StandardCharsets.US_ASCII);
            ZipEntry e = new ZipEntry("mimetype");
            e.setMethod(ZipEntry.STORED);
            e.setSize(t.length);
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            crc.update(t);
            e.setCrc(crc.getValue());
            z.putNextEntry(e);
            z.write(t);
            for (var f : fichiers.entrySet()) {
                z.putNextEntry(new ZipEntry(f.getKey()));
                z.write(f.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return o.toByteArray();
    }

    private static byte[] pdf(String[] lignes, BufferedImage image, float largeur, float hauteur) throws IOException {
        try (PDDocument d = new PDDocument()) {
            PDPage p = new PDPage(PDRectangle.A4);
            d.addPage(p);
            try (PDPageContentStream c = new PDPageContentStream(d, p)) {
                float y = 780;
                for (String l : lignes) {
                    float x = 50;
                    for (String cellule : l.split("\t")) {
                        c.beginText();
                        c.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                        c.newLineAtOffset(x, y);
                        c.showText(cellule);
                        c.endText();
                        x += 180;
                    }
                    y -= 20;
                }
                if (image != null) {
                    c.drawImage(LosslessFactory.createFromImage(d, image), 50, 20, largeur, hauteur);
                }
            }
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            d.save(o);
            return o.toByteArray();
        }
    }

    @Test
    void word_avec_tableau_et_code_barres() throws Exception {
        ByteArrayOutputStream png = new ByteArrayOutputStream(), o = new ByteArrayOutputStream();
        ImageIO.write(code("CMD-2026-77", BarcodeFormat.CODE_128, 400, 100), "png", png);
        try (XWPFDocument d = new XWPFDocument()) {
            d.createParagraph().createRun().setText("Bon de livraison de la société fictive Alpha");
            var ligne = d.createTable(1, 2).getRow(0);
            ligne.getCell(0).setText("Téléphone");
            ligne.getCell(1).setText("06 12 34 56 78");
            d.createParagraph().createRun().addPicture(new ByteArrayInputStream(png.toByteArray()),
                    Document.PICTURE_TYPE_PNG, "code.png", Units.toEMU(200), Units.toEMU(50));
            d.write(o);
        }
        verifierTelephone(o.toByteArray(), "bon.docx");
        assertThat(chercher(o.toByteArray(), "bon.docx", TypeReference.CODE_BARRES)).singleElement()
                .extracting(ReferenceTrouvee::valeur).isEqualTo("CMD-2026-77");
        assertThat(ExtracteurReferences.extraire(lecteur.lire(o.toByteArray(), "bon.docx", false),
                EnumSet.noneOf(TypeReference.class), List.of("Téléphone"))).singleElement()
                .extracting(ReferenceTrouvee::valeur).isEqualTo("06 12 34 56 78");
    }

    @Test
    void excel_ancien_et_nouveau() throws Exception {
        for (Workbook w : List.of(new HSSFWorkbook(), new XSSFWorkbook())) {
            var ligne = w.createSheet("Clients").createRow(0);
            ligne.createCell(0).setCellValue("Alpha");
            ligne.createCell(1).setCellValue(612345678);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            w.write(o);
            w.close();
            verifierTelephone(o.toByteArray(), "clients");
        }
    }

    @Test
    void powerpoint() throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (XMLSlideShow p = new XMLSlideShow()) {
            var t = p.createSlide().createTextBox();
            t.setAnchor(new java.awt.Rectangle(50, 50, 400, 100));
            t.setText("Contact : 06 12 34 56 78");
            p.write(o);
        }
        verifierTelephone(o.toByteArray(), "p.pptx");
    }

    @Test
    void epub() throws Exception {
        verifierTelephone(zip(Map.of(
                "META-INF/container.xml", "<?xml version='1.0'?><container version='1.0' xmlns='urn:oasis:names:tc:opendocument:xmlns:container'>"
                        + "<rootfiles><rootfile full-path='c.opf' media-type='application/oebps-package+xml'/></rootfiles></container>",
                "c.opf", "<?xml version='1.0'?><package xmlns='http://www.idpf.org/2007/opf' version='3.0' unique-identifier='i'>"
                        + "<metadata xmlns:dc='http://purl.org/dc/elements/1.1/'><dc:identifier id='i'>x</dc:identifier><dc:title>T</dc:title></metadata>"
                        + "<manifest><item id='a' href='a.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='a'/></spine></package>",
                "a.xhtml", "<html xmlns='http://www.w3.org/1999/xhtml'><head><title>T</title></head><body><p>Éditeur, tél. 06 12 34 56 78</p></body></html>"),
                "application/epub+zip"), "livre.epub");
    }

    @Test
    void openoffice() throws Exception {
        verifierTelephone(zip(Map.of("content.xml", "<?xml version='1.0'?><office:document-content "
                + "xmlns:office='urn:oasis:names:tc:opendocument:xmlns:office:1.0' xmlns:text='urn:oasis:names:tc:opendocument:xmlns:text:1.0'>"
                + "<office:body><office:text><text:p>Tel 06 12 34 56 78</text:p></office:text></office:body></office:document-content>"),
                "application/vnd.oasis.opendocument.text"), "lettre.odt");
    }

    @Test
    void rtf_html_csv_texte() {
        verifierTelephone("{\\rtf1\\ansi Tel 06 12 34 56 78\\par}".getBytes(StandardCharsets.US_ASCII), "a.rtf");
        verifierTelephone("<!DOCTYPE html><html><body><p>Tel <b>06 12</b> 34 56 78</p></body></html>"
                .getBytes(StandardCharsets.UTF_8), "a.html");
        verifierTelephone("nom,tel\nAlpha,0612345678\nBeta,\n".getBytes(StandardCharsets.UTF_8), "a.csv");
        // commence comme une image BMP ("BM") : c'est pourtant du texte
        verifierTelephone("BMXX, service client : 06 12 34 56 78".getBytes(StandardCharsets.UTF_8), "a.txt");
    }

    @Test
    void pdf_texte_sans_ocr() throws Exception {
        byte[] f = pdf(new String[] { "N facture\tDate\tContact", "FA-2026-9\t12/03/2026\t06 12 34 56 78",
                "Une ligne ordinaire du document" }, code("6111234567895", BarcodeFormat.EAN_13, 300, 100), 150, 50);
        verifierTelephone(f, "f.pdf");
        assertThat(ExtracteurReferences.extraire(lecteur.lire(f, "f.pdf", false), EnumSet.noneOf(TypeReference.class),
                List.of("N facture"))).singleElement().extracting(ReferenceTrouvee::valeur).isEqualTo("FA-2026-9");
        assertThat(chercher(f, "f.pdf", TypeReference.CODE_BARRES)).singleElement()
                .extracting(ReferenceTrouvee::valeur).isEqualTo("6111234567895");
        verify(modeles, never()).lirePage(any());
    }

    @Test
    void pdf_scanne_lu_par_ocr() throws Exception {
        when(modeles.lirePage(any())).thenReturn(List.of(new BlocTexte("06 12 34 56 78", 0.9, 300, 101, 500, 131),
                new BlocTexte("Tel :", 0.9, 100, 100, 160, 130)));
        BufferedImage scan = new BufferedImage(500, 700, BufferedImage.TYPE_INT_RGB);
        assertThat(chercher(pdf(new String[0], scan, 500, 700), "s.pdf", TypeReference.TELEPHONE)).singleElement()
                .satisfies(r -> {
                    assertThat(r.valeur()).isEqualTo(TEL);
                    assertThat(r.source()).isEqualTo(SourceTexte.OCR);
                    assertThat(r.page()).isEqualTo(1);
                });
    }

    @Test
    void code_barres_vertical_et_qr() throws Exception {
        BufferedImage c = code("ABC-123", BarcodeFormat.CODE_128, 300, 80);
        BufferedImage v = new BufferedImage(200, 400, BufferedImage.TYPE_INT_RGB);
        var g = v.createGraphics();
        g.fillRect(0, 0, 200, 400);
        g.translate(140, 50);
        g.rotate(Math.PI / 2);
        g.drawImage(c, 0, 0, null);
        g.dispose();
        assertThat(codes.lire(v, 1)).singleElement().extracting(ReferenceTrouvee::valeur).isEqualTo("ABC-123");
        assertThat(codes.lire(code("https://exemple.ma/42", BarcodeFormat.QR_CODE, 200, 200), 1)).singleElement()
                .extracting(ReferenceTrouvee::valeur).isEqualTo("https://exemple.ma/42");
    }

    @Test
    void fichiers_refuses() {
        assertThatThrownBy(() -> lecteur.lire(new byte[] { 'M', 'Z', 0, 1, 2, 3, 0, 0, 0, 0, 0, 0, 0 }, "a.docx", true))
                .isInstanceOf(FichierNonLisibleException.class);
        assertThatThrownBy(() -> lecteur.lire("%PDF-1.7 abime".getBytes(StandardCharsets.US_ASCII), "a.pdf", true))
                .isInstanceOf(FichierNonLisibleException.class);
    }
}
