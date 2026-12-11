package com.example.ocr.paddle;

import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ReconnaissanceTest {

    private static final List<String> DICO = Reconnaissance.dictionnaire(List.of("A", "B"));

    @Test
    void le_dictionnaire_commence_par_blank_et_finit_par_l_espace() {
        assertThat(DICO).containsExactly("blank", "A", "B", " ");
    }

    @Test
    void decode_en_retirant_repetitions_et_blancs() {
        // A A (vide) A B (espace) B
        int[] suite = { 1, 1, 0, 1, 2, 3, 2 };
        float[] sortie = new float[suite.length * 4];
        for (int t = 0; t < suite.length; t++)
            sortie[t * 4 + suite[t]] = 0.9f;

        Reconnaissance.TexteLu lu = Reconnaissance.decoder(sortie, suite.length, 4, DICO);

        assertThat(lu.texte()).isEqualTo("AAB B");
        assertThat(lu.score()).isEqualTo(0.9, within(1e-6));
    }

    @Test
    void prepare_un_bloc_a_48_pixels_de_haut_et_au_moins_320_de_large() {
        Reconnaissance.Entree e = Reconnaissance.preparer(new BufferedImage(100, 20, BufferedImage.TYPE_INT_RGB));

        assertThat(e.largeur()).isEqualTo(320);
        assertThat(e.donnees()).hasSize(3 * 48 * 320);
    }
}