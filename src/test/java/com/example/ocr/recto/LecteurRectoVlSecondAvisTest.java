package com.example.ocr.recto;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Second avis du modele latin sur le nom et le prenom en francais lus par PaddleOCR-VL. */
class LecteurRectoVlSecondAvisTest {

    @Test
    void memes_lettres_pas_de_second_avis() {
        assertThat(LecteurRectoVl.secondAvis("EL OUAFI", "EL OUAFI")).isNull();
        // espaces, ponctuation, accents et casse ne comptent pas
        assertThat(LecteurRectoVl.secondAvis("EL OUAFI", "el-ouafi.")).isNull();
        assertThat(LecteurRectoVl.secondAvis("MOHAMED ALI", "MOHAMEDALI")).isNull();
    }

    @Test
    void une_lettre_differente_donne_le_second_avis() {
        assertThat(LecteurRectoVl.secondAvis("OUDGHIRE", "OUDGHIRI")).isEqualTo("OUDGHIRI");
        assertThat(LecteurRectoVl.secondAvis("EL OUAF", "EL OUAFI")).isEqualTo("EL OUAFI");
    }

    @Test
    void seconde_lecture_vide_ignoree() {
        assertThat(LecteurRectoVl.secondAvis("KAMAL", "")).isNull();
        assertThat(LecteurRectoVl.secondAvis("KAMAL", null)).isNull();
        assertThat(LecteurRectoVl.secondAvis("KAMAL", " .- ")).isNull();
    }
}
