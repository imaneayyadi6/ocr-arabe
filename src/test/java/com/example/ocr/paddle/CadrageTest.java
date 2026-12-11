package com.example.ocr.paddle;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CadrageTest {

    @Test
    void garde_seulement_la_carte_sur_une_page_a4() {
        BufferedImage page = new BufferedImage(2480, 3508, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = page.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 2480, 3508);
        g.drawImage(carte(856, 540), 300, 400, null);
        g.dispose();

        BufferedImage r = Cadrage.recadrer(page);

        assertThat(r.getWidth()).isBetween(856, 1100);
        assertThat(r.getHeight()).isBetween(540, 800);
    }

    @Test
    void ne_touche_pas_une_photo_qui_montre_deja_toute_la_carte() {
        BufferedImage c = carte(856, 540);
        assertThat(Cadrage.recadrer(c)).isSameAs(c);
    }

    @Test
    void ne_coupe_pas_une_bande_qui_n_a_pas_la_forme_d_une_carte() {
        BufferedImage photo = new BufferedImage(768, 955, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = photo.createGraphics();
        g.setColor(new Color(40, 40, 40));
        g.fillRect(0, 0, 768, 955);
        g.setColor(new Color(200, 200, 200));
        g.fillRect(100, 400, 600, 90);
        g.dispose();

        assertThat(Cadrage.recadrer(photo)).isSameAs(photo);
    }

    @Test
    void agrandit_une_petite_photo() {
        BufferedImage r = Cadrage.aLaTaille(carte(300, 190), 960);
        assertThat(r.getWidth()).isEqualTo(960);
        assertThat(r.getHeight()).isEqualTo(608);
    }

    @Test
    void une_photo_floue_est_moins_nette() {
        BufferedImage nette = carte(856, 540);
        BufferedImage floue = new BufferedImage(856, 540, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = floue.createGraphics();
        g.drawImage(nette.getScaledInstance(107, 68, Image.SCALE_SMOOTH), 0, 0, 856, 540, null);
        g.dispose();

        assertThat(Cadrage.nettete(floue)).isLessThan(Cadrage.nettete(nette) / 2);
    }

    @Test
    void remet_droite_une_carte_photographiee_de_travers() {
        BufferedImage fond = new BufferedImage(1400, 1100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = fond.createGraphics();
        g.setColor(new Color(90, 75, 60));
        g.fillRect(0, 0, 1400, 1100);
        g.rotate(Math.toRadians(8), 700, 550);
        g.drawImage(carte(856, 540), 272, 280, null);
        g.dispose();

        assertThat(Math.abs(Cadrage.inclinaison(fond))).isBetween(7.0, 9.0);
        assertThat(Math.abs(Cadrage.inclinaison(Cadrage.redresser(fond)))).isLessThan(1.0);
    }

    @Test
    void ne_tourne_pas_une_carte_deja_droite() {
        BufferedImage c = carte(856, 540);
        assertThat(Cadrage.redresser(c)).isSameAs(c);
    }

    @Test
    void remonte_le_contraste_d_une_photo_sombre() {
        BufferedImage sombre = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sombre.createGraphics();
        g.setColor(new Color(60, 60, 60));
        g.fillRect(0, 0, 200, 100);
        g.setColor(new Color(20, 20, 20));
        g.fillRect(50, 40, 100, 20);
        g.dispose();

        BufferedImage r = Cadrage.contraste(sombre);

        assertThat((long) (r.getRGB(5, 5) & 0xff)).isGreaterThan(200);
        assertThat((long) (r.getRGB(100, 50) & 0xff)).isLessThan(30);
    }

    private static BufferedImage carte(int w, int h) {
        BufferedImage c = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = c.createGraphics();
        g.setColor(new Color(200, 220, 235));
        g.fillRect(0, 0, w, h);
        g.setColor(Color.BLACK);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, h / 10));
        for (int i = 1; i < 6; i++) {
            g.drawString("ROYAUME DU MAROC " + i, w / 20, i * h / 6);
        }
        g.dispose();
        return c;
    }
}