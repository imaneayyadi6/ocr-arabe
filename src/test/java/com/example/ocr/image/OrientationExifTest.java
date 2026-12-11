package com.example.ocr.image;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class OrientationExifTest {

    private static final int ROUGE = 0xFFFF0000;

    @Test
    void lit_l_orientation_d_une_photo_de_telephone() {
        assertThat(OrientationExif.lire(jpegAvecOrientation(6, true))).isEqualTo(6);
        assertThat(OrientationExif.lire(jpegAvecOrientation(8, false))).isEqualTo(8);
    }

    @Test
    void sans_exif_l_orientation_est_normale() {
        assertThat(OrientationExif.lire(new byte[] {(byte) 0x89, 'P', 'N', 'G'})).isEqualTo(1);
        assertThat(OrientationExif.lire(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9})).isEqualTo(1);
        assertThat(OrientationExif.lire(null)).isEqualTo(1);
    }

    @Test
    void un_exif_abime_ne_bloque_pas_la_lecture() {
        byte[] complet = jpegAvecOrientation(6, true);
        byte[] coupe = java.util.Arrays.copyOf(complet, 20);
        assertThat(OrientationExif.lire(coupe)).isEqualTo(1);
    }

    @Test
    void orientation_6_tourne_la_photo_d_un_quart_de_tour() {
        BufferedImage r = OrientationExif.redresser(imageAvecCoinRouge(), 6);

        assertThat(r.getWidth()).isEqualTo(2);
        assertThat(r.getHeight()).isEqualTo(3);
        assertThat(r.getRGB(1, 0)).isEqualTo(ROUGE);
    }

    @Test
    void orientation_8_et_3_remettent_la_photo_droite() {
        assertThat(OrientationExif.redresser(imageAvecCoinRouge(), 8).getRGB(0, 2)).isEqualTo(ROUGE);
        assertThat(OrientationExif.redresser(imageAvecCoinRouge(), 3).getRGB(2, 1)).isEqualTo(ROUGE);
    }

    @Test
    void une_photo_deja_droite_n_est_pas_copiee() {
        BufferedImage image = imageAvecCoinRouge();
        assertThat(OrientationExif.redresser(image, 1)).isSameAs(image);
    }

    private static BufferedImage imageAvecCoinRouge() {
        BufferedImage image = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, ROUGE);
        return image;
    }

    private static byte[] jpegAvecOrientation(int orientation, boolean grosBoutiste) {
        byte[] tiff = grosBoutiste
                ? new byte[] {'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0, 0, 0, 0, 0}
                : new byte[] {'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, (byte) orientation, 0, 0, 0, 0, 0, 0, 0};
        byte[] entete = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);
        int longueur = entete.length + tiff.length + 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF);
        out.write(0xD8);
        out.write(0xFF);
        out.write(0xE1);
        out.write(longueur >> 8);
        out.write(longueur & 0xFF);
        out.writeBytes(entete);
        out.writeBytes(tiff);
        out.write(0xFF);
        out.write(0xD9);
        return out.toByteArray();
    }
}