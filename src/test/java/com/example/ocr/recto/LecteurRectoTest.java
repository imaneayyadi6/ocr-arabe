package com.example.ocr.recto;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import com.example.ocr.config.OcrProperties;
import com.example.ocr.engine.Tess4jEngine;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LecteurRectoTest {

    @Test
    void nettoie_les_noms() {
        assertThat(LecteurRecto.latinNom(" Fatima-Zahra 3 ")).isEqualTo("FATIMA-ZAHRA");
        assertThat(LecteurRecto.latinNom("Né")).isEqualTo("NE");
    }

    @Test
    void lit_le_prenom_le_nom_et_la_cin_d_un_recto_fictif_avec_le_vrai_tesseract() {
        String tessdata = tessdataInstalle();
        assumeTrue(tessdata != null, "Tesseract non installe : test ignore");
        LecteurRecto lecteur = new LecteurRecto(new Tess4jEngine(new OcrProperties(tessdata, "eng", 6000)));

        LectureRecto r = lecteur.lire(rectoFictif());

        assertThat(r.cin()).isEqualTo("AB123456");
        assertThat(r.prenom()).isEqualTo("MOHAMED");
        assertThat(r.nom()).isEqualTo("EL IDRISSI");
    }

    private static BufferedImage rectoFictif() {
        BufferedImage img = new BufferedImage(1012, 638, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(222, 236, 228));
        g.fillRect(0, 0, 1012, 638);
        g.setColor(new Color(240, 205, 210));
        g.fillRect(0, 0, 1012, 78);
        g.setColor(new Color(170, 175, 190));
        g.fillRect(40, 125, 235, 295);
        g.setColor(new Color(30, 30, 30));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        g.drawString("ROYAUME DU MAROC", 22, 40);
        g.drawString("MOHAMED", 300, 135);
        g.drawString("EL IDRISSI", 300, 189);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 18));
        g.drawString("CARTE D'IDENTITE - SPECIMEN FICTIF", 22, 68);
        g.drawString("Ne le", 300, 240);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 24));
        g.drawString("15.01.1990", 560, 240);
        g.drawString("a RABAT", 300, 285);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 34));
        g.drawString("AB123456", 115, 600);
        g.dispose();
        return img;
    }

    private static String tessdataInstalle() {
        return Stream.of(System.getenv("OCR_TESSDATA"),
                "C:/Program Files/Tesseract-OCR/tessdata",
                "/usr/share/tesseract-ocr/5/tessdata")
                .filter(p -> p != null && Files.isRegularFile(Path.of(p, "eng.traineddata")))
                .findFirst()
                .orElse(null);
    }
}