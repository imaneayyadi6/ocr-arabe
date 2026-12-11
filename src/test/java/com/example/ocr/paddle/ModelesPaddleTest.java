package com.example.ocr.paddle;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import com.example.ocr.recto.BlocTexte;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Lecture reelle avec les modeles ONNX, si ils sont installes (sinon test ignore). Donnees fictives. */
class ModelesPaddleTest {

    @Test
    void lit_les_blocs_d_un_recto_fictif_avec_les_vrais_modeles() {
        String dossier = System.getenv().getOrDefault("OCR_PADDLE_DOSSIER", "models");
        assumeTrue(Files.isRegularFile(Path.of(dossier, ModelesPaddle.DETECTION)), "Modeles PaddleOCR absents : test ignore");
        ModelesPaddle modeles = new ModelesPaddle(new PaddleProperties(dossier, 1280));
        assertThat(modeles.disponible()).isTrue();

        List<BlocTexte> blocs = modeles.lireBlocs(rectoFictif());

        List<String> latins = blocs.stream().map(BlocTexte::texte).toList();
        assertThat(latins).contains("MOHAMED", "AB123456");
    }

    private static BufferedImage rectoFictif() {
        BufferedImage img = new BufferedImage(1012, 638, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(222, 236, 228));
        g.fillRect(0, 0, 1012, 638);
        g.setColor(new Color(30, 30, 30));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        g.drawString("ROYAUME DU MAROC", 22, 40);
        g.drawString("MOHAMED", 300, 150);
        g.drawString("EL IDRISSI", 300, 210);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 24));
        g.drawString("15.01.1990", 560, 270);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 34));
        g.drawString("AB123456", 115, 600);
        g.dispose();
        return img;
    }
}
