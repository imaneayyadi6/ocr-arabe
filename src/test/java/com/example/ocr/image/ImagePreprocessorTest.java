package com.example.ocr.image;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pretraitement des images. Les images sont dessinees par le test : aucune
 * vraie carte.
 */
class ImagePreprocessorTest {

    private static BufferedImage gris(int largeur, int hauteur, int fond) {
        BufferedImage img = new BufferedImage(largeur, hauteur, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(fond, fond, fond));
        g.fillRect(0, 0, largeur, hauteur);
        g.dispose();
        return img;
    }

    /**
     * Page A4 blanche (150 dpi) avec une carte grise dans le coin haut gauche,
     * comme un scan.
     */
    private static BufferedImage scanA4() {
        BufferedImage page = gris(1240, 1754, 252);
        Graphics2D g = page.createGraphics();
        g.setColor(new Color(200, 205, 210));
        g.fillRect(120, 140, 506, 320);
        g.setColor(Color.BLACK);
        for (int i = 0; i < 3; i++) {
            g.fillRect(145, 360 + i * 30, 350, 18);
        }
        g.dispose();
        return page;
    }

    @Test
    void recadre_sur_la_carte_quand_elle_est_scannee_sur_une_page_a4() {
        BufferedImage carte = ImagePreprocessor.recadrerCarte(scanA4());

        assertThat(carte).isNotNull();
        // La carte fait 506 x 320 px ; on accepte la petite marge ajoutee autour.
        assertThat(carte.getWidth()).isBetween(506, 560);
        assertThat(carte.getHeight()).isBetween(320, 360);
    }

    @Test
    void ne_recadre_pas_une_photo_deja_cadree_sur_la_carte() {
        BufferedImage photo = gris(1000, 630, 190);

        assertThat(ImagePreprocessor.recadrerCarte(photo)).isNull();
    }

    @Test
    void ne_recadre_pas_une_page_entierement_blanche() {
        assertThat(ImagePreprocessor.recadrerCarte(gris(800, 1100, 255))).isNull();
    }

    @Test
    void produit_toujours_des_variantes_assez_grandes_pour_la_lecture() {
        List<BufferedImage> variantes = ImagePreprocessor.variantes(scanA4());

        assertThat(variantes).isNotEmpty();
        for (BufferedImage v : variantes) {
            assertThat(v.getWidth()).isGreaterThanOrEqualTo(ImagePreprocessor.LARGEUR_TRAVAIL);
            assertThat(v.getType()).isEqualTo(BufferedImage.TYPE_BYTE_GRAY);
        }
    }

    @Test
    void la_premiere_variante_dun_scan_a4_est_la_carte_agrandie() {
        BufferedImage premiere = ImagePreprocessor.variantes(scanA4()).get(0);

        // Carte (~530 px de large) agrandie a la largeur de travail : proportions d'une
        // carte, pas d'une page.
        assertThat(premiere.getWidth()).isEqualTo(ImagePreprocessor.LARGEUR_TRAVAIL);
        assertThat(premiere.getHeight()).isLessThan(premiere.getWidth());
    }

    @Test
    void la_binarisation_ne_garde_que_du_noir_et_du_blanc() {
        BufferedImage bin = ImagePreprocessor.binariser(scanA4());

        var r = bin.getRaster();
        for (int y = 0; y < bin.getHeight(); y += 7) {
            for (int x = 0; x < bin.getWidth(); x += 7) {
                int v = r.getSample(x, y, 0);
                assertThat(v == 0 || v == 255).isTrue();
            }
        }
    }

    @Test
    void lagrandissement_ne_reduit_jamais_une_image() {
        BufferedImage grande = gris(3000, 1900, 128);
        BufferedImage petite = gris(600, 380, 128);

        assertThat(ImagePreprocessor.agrandir(grande, 1800)).isSameAs(grande);
        assertThat(ImagePreprocessor.agrandir(petite, 1800).getWidth()).isEqualTo(1800);
        assertThat(ImagePreprocessor.agrandir(petite, 1800).getHeight()).isEqualTo(1140);
    }

    @Test
    void letirement_du_contraste_eclaircit_le_fond_dune_photo_terne() {
        BufferedImage terne = gris(400, 250, 140);
        Graphics2D g = terne.createGraphics();
        g.setColor(new Color(90, 90, 90));
        g.fillRect(50, 150, 300, 40);
        g.dispose();

        BufferedImage etiree = ImagePreprocessor.etirerContraste(terne);

        assertThat(etiree.getRaster().getSample(10, 10, 0)).isEqualTo(255);
        assertThat(etiree.getRaster().getSample(100, 170, 0)).isEqualTo(0);
    }
}