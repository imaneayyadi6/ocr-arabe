package com.example.ocr.engine;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import com.example.ocr.config.OcrProperties;
import com.example.ocr.mrz.MrzParser;
import com.example.ocr.mrz.MrzResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static com.example.ocr.mrz.MrzFictive.mrz;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Moteur Tesseract. Le test de lecture reelle ne tourne que si Tesseract est
 * installe
 * (variable OCR_TESSDATA, ou emplacement habituel Windows / Linux) ; sinon il
 * est ignore.
 */
class Tess4jEngineTest {

    @Test
    void refuse_de_demarrer_sans_le_modele_de_langue(@TempDir Path vide) {
        OcrProperties proprietes = new OcrProperties(vide.toString(), "eng", 6000);

        assertThatThrownBy(() -> new Tess4jEngine(proprietes))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("eng.traineddata");
    }

    @Test
    void lit_une_mrz_fictive_avec_le_vrai_tesseract() {
        String tessdata = tessdataInstalle();
        assumeTrue(tessdata != null, "Tesseract non installe : test ignore");
        String texte = mrz("AB123456", "EL IDRISSI", "MOHAMED");

        String lu = new Tess4jEngine(new OcrProperties(tessdata, "eng", 6000)).lire(image(texte));
        MrzResult r = MrzParser.parse(lu);

        // Seule la CIN est garantie (chiffres de controle) : on ne verifie pas les noms
        // ici.
        assertThat(r.controlesOk()).isTrue();
        assertThat(r.cin()).isEqualTo("AB123456");
    }

    private static String tessdataInstalle() {
        return Stream.of(System.getenv("OCR_TESSDATA"),
                "C:/Program Files/Tesseract-OCR/tessdata",
                "/usr/share/tesseract-ocr/5/tessdata",
                "/usr/share/tesseract-ocr/4.00/tessdata")
                .filter(p -> p != null && Files.isRegularFile(Path.of(p, "eng.traineddata")))
                .findFirst()
                .orElse(null);
    }

    /**
     * Dessine les 3 lignes MRZ en noir sur fond blanc, comme le bas d'une carte
     * bien photographiee.
     */
    private static BufferedImage image(String texte) {
        BufferedImage img = new BufferedImage(1800, 330, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.setColor(Color.BLACK);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 56));
        String[] lignes = texte.split("\n");
        for (int i = 0; i < lignes.length; i++) {
            g.drawString(lignes[i], 60, 90 + i * 90);
        }
        g.dispose();
        return img;
    }
}