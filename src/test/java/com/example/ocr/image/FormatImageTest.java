package com.example.ocr.image;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reconnaissance du format par la signature du fichier (jamais par
 * l'extension).
 */
class FormatImageTest {

    /** Signature suivie de zeros, pour atteindre la taille minimale lue. */
    private static byte[] fichier(int... debut) {
        byte[] b = new byte[32];
        for (int i = 0; i < debut.length; i++) {
            b[i] = (byte) debut[i];
        }
        return b;
    }

    private static byte[] fichier(String debut) {
        byte[] s = debut.getBytes(StandardCharsets.ISO_8859_1);
        return Arrays.copyOf(s, Math.max(32, s.length));
    }

    @Test
    void reconnait_les_formats_acceptes() {
        assertThat(FormatImage.detecter(fichier(0xFF, 0xD8, 0xFF, 0xE0))).isEqualTo(FormatImage.JPEG);
        assertThat(FormatImage.detecter(fichier(0x89, 'P', 'N', 'G', 0x0D, 0x0A))).isEqualTo(FormatImage.PNG);
        assertThat(FormatImage.detecter(fichier("%PDF-1.7"))).isEqualTo(FormatImage.PDF);
        assertThat(FormatImage.detecter(fichier("BM"))).isEqualTo(FormatImage.BMP);
        assertThat(FormatImage.detecter(fichier('I', 'I', 0x2A, 0x00))).isEqualTo(FormatImage.TIFF);
        assertThat(FormatImage.detecter(fichier('M', 'M', 0x00, 0x2A))).isEqualTo(FormatImage.TIFF);
        assertThat(FormatImage.detecter(fichier("RIFF\0\0\0\0WEBPVP8 "))).isEqualTo(FormatImage.WEBP);
    }

    @Test
    void reconnait_le_heic_et_le_refuse() {
        FormatImage f = FormatImage.detecter(fichier("\0\0\0\u0018ftypheic"));

        assertThat(f).isEqualTo(FormatImage.HEIC);
        assertThat(f.accepte()).isFalse();
    }

    @Test
    void un_fichier_inconnu_vide_ou_trop_court_est_refuse() {
        assertThat(FormatImage.detecter(fichier("Bonjour, ceci est un texte"))).isEqualTo(FormatImage.INCONNU);
        assertThat(FormatImage.detecter(new byte[0])).isEqualTo(FormatImage.INCONNU);
        assertThat(FormatImage.detecter(new byte[] { (byte) 0xFF, (byte) 0xD8 })).isEqualTo(FormatImage.INCONNU);
        assertThat(FormatImage.detecter(null)).isEqualTo(FormatImage.INCONNU);
        assertThat(FormatImage.INCONNU.accepte()).isFalse();
    }

    @Test
    void la_signature_compte_pas_le_nom_du_fichier() {
        // Un "faux PNG" : texte renomme en .png par l'utilisateur.
        assertThat(FormatImage.detecter(fichier("PNG mais en fait du texte"))).isEqualTo(FormatImage.INCONNU);
    }
}