package com.example.ocr.paddle;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Post-traitement de la detection, sur des cartes de probabilites dessinees par le test. */
class DetectionTest {

    @Test
    void trouve_un_bloc_droit_et_le_ramene_a_la_taille_de_l_image() {
        int w = 200, h = 100;
        float[] proba = new float[w * h];
        for (int y = 40; y < 60; y++) for (int x = 40; x < 160; x++) proba[y * w + x] = 0.9f;

        List<Boite> boites = Detection.boites(proba, h, w, 400, 200);

        assertThat(boites).hasSize(1);
        Boite b = boites.get(0);
        // Le bloc (40..159 x 40..59) est agrandi de ~8 px de chaque cote (unclip), puis multiplie par 2
        assertThat(b.x1()).isBetween(50, 80);
        assertThat(b.x2()).isBetween(320, 350);
        assertThat(b.y1()).isBetween(50, 80);
        assertThat(b.y2()).isBetween(120, 150);
    }

    @Test
    void ignore_le_bruit_et_separe_deux_lignes() {
        int w = 300, h = 120;
        float[] proba = new float[w * h];
        for (int y = 20; y < 35; y++) for (int x = 20; x < 200; x++) proba[y * w + x] = 0.95f;
        for (int y = 70; y < 85; y++) for (int x = 30; x < 150; x++) proba[y * w + x] = 0.95f;
        proba[100 * w + 250] = 0.9f; // un pixel isole

        List<Boite> boites = Detection.boites(proba, h, w, w, h);

        assertThat(boites).hasSize(2);
        assertThat(boites.get(0).y1()).isLessThan(boites.get(1).y1());
    }

    @Test
    void retrouve_l_inclinaison_d_un_bloc_penche() {
        BufferedImage img = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.rotate(Math.toRadians(10), 150, 100);
        g.setColor(Color.WHITE);
        g.fillRect(60, 90, 180, 20);
        g.dispose();
        float[] proba = new float[300 * 200];
        for (int y = 0; y < 200; y++) for (int x = 0; x < 300; x++) proba[y * 300 + x] = (img.getRGB(x, y) & 0xff) / 255f;

        List<Boite> boites = Detection.boites(proba, 200, 300, 300, 200);

        assertThat(boites).hasSize(1);
        Boite b = boites.get(0);
        double angle = Math.toDegrees(Math.atan2(b.ys()[1] - b.ys()[0], b.xs()[1] - b.xs()[0]));
        assertThat(angle).isBetween(8.0, 12.0);
    }

    @Test
    void un_bloc_vertical_est_tourne_pour_etre_lu() {
        BufferedImage src = new BufferedImage(100, 300, BufferedImage.TYPE_INT_RGB);
        Boite verticale = new Boite(new double[]{40, 60, 60, 40}, new double[]{20, 20, 280, 280}, 1);

        BufferedImage bloc = Detection.decouper(src, verticale);

        assertThat(bloc.getWidth()).isGreaterThan(bloc.getHeight());
    }

    @Test
    void prepare_une_image_aux_cotes_multiples_de_32() {
        BufferedImage img = new BufferedImage(770, 460, BufferedImage.TYPE_INT_RGB);

        Detection.Entree e = Detection.preparer(img, 1280);

        assertThat(e.largeur() % 32).isZero();
        assertThat(e.hauteur() % 32).isZero();
        assertThat(e.donnees()).hasSize(3 * e.largeur() * e.hauteur());
    }
}
