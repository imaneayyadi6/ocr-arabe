package com.example.ocr.recto;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LecteurRectoVlNettoyageTest {

    @Test
    void une_ligne_lue_est_gardee_sans_le_point_final() {
        assertThat(LecteurRectoVl.nettoyer("  EL ALAMI \n")).isEqualTo("EL ALAMI");
        assertThat(LecteurRectoVl.nettoyer("زينب.")).isEqualTo("زينب");
        assertThat(LecteurRectoVl.nettoyer("N° U1234567")).isEqualTo("N° U1234567");
    }

    @Test
    void plusieurs_lignes_pour_une_seule_ligne_envoyee_sont_du_texte_invente() {
        assertThat(LecteurRectoVl.nettoyer("ROYAUME DU MAROC\nCARTE NATIONALE D'IDENTITE")).isEmpty();
        assertThat(LecteurRectoVl.nettoyer(null)).isEmpty();
    }
}
