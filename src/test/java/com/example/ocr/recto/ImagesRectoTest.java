package com.example.ocr.recto;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Detection de la carte et decoupage en lignes (images dessinees par le test).
 */
class ImagesRectoTest {

    @Test
    void isole_une_carte_penchee_sur_un_fond_sombre_et_la_met_a_la_taille_normalisee() {
        BufferedImage photo = new BufferedImage(1400, 1000, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = photo.createGraphics();
        g.setColor(new Color(60, 55, 50));
        g.fillRect(0, 0, 1400, 1000);
        g.rotate(Math.toRadians(4), 700, 500);
        g.setColor(new Color(225, 235, 230));
        g.fillRect(300, 250, 800, 505);
        g.dispose();

        BufferedImage carte = ImagesRecto.carte(photo);

        assertThat(carte.getWidth()).isEqualTo(ImagesRecto.LARGEUR);
        assertThat(carte.getHeight()).isEqualTo(ImagesRecto.HAUTEUR);
        // Le centre et les coins interieurs sont la carte (clairs), pas le fond sombre
        assertThat(carte.getRaster().getSample(506, 319, 0)).isGreaterThan(150);
        assertThat(carte.getRaster().getSample(60, 60, 0)).isGreaterThan(150);
    }

    @Test
    void une_carte_droite_qui_remplit_l_image_n_est_pas_penchee() {
        // scan : la forme la plus visible est un element du decor, en biais
        BufferedImage scan = new BufferedImage(1012, 638, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scan.createGraphics();
        g.setColor(new Color(236, 243, 236));
        g.fillRect(0, 0, 1012, 638);
        g.setColor(new Color(60, 60, 60));
        g.fillPolygon(new int[] { 60, 660, 660, 60 }, new int[] { 150, 250, 350, 250 }, 4);
        g.fillRect(60, 560, 800, 12);
        g.dispose();

        BufferedImage carte = ImagesRecto.carte(scan);

        // la ligne du bas est restee horizontale
        assertThat(carte.getRaster().getSample(80, 566, 0)).isLessThan(120);
        assertThat(carte.getRaster().getSample(840, 566, 0)).isLessThan(120);
    }

    @Test
    void trouve_les_lignes_de_texte_d_une_zone() {
        BufferedImage zone = new BufferedImage(400, 200, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = zone.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 400, 200);
        g.setColor(Color.BLACK);
        g.fillRect(20, 30, 300, 25);
        g.fillRect(20, 110, 200, 25);
        g.dispose();

        assertThat(ImagesRecto.lignes(zone)).hasSize(2);
    }
}