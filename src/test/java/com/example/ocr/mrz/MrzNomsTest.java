package com.example.ocr.mrz;

import org.junit.jupiter.api.Test;

import static com.example.ocr.mrz.MrzFictive.mrz;
import static org.assertj.core.api.Assertions.assertThat;

class MrzNomsTest {

    private static String avecLigne3(String ligne3) {
        String[] l = mrz("AB123456", "BENNANI", "SALMA").split("\n");
        return l[0] + "\n" + l[1] + "\n" + ligne3;
    }

    @Test
    void retire_le_remplissage_lu_comme_des_K() {
        MrzResult r = MrzParser.parse(avecLigne3("BENNANI<<SALMA<K<KKKKKKKKKKKKK"));

        assertThat(r.prenom()).isEqualTo("SALMA");
        assertThat(r.nom()).isEqualTo("BENNANI");
        assertThat(r.controlesOk()).isTrue();
    }

    @Test
    void garde_le_K_final_d_un_prenom() {
        MrzResult r = MrzParser.parse(avecLigne3("BENNANI<<MALIK<<<<KKKKKKKKKKKK"));

        assertThat(r.prenom()).isEqualTo("MALIK");
    }

    @Test
    void ne_touche_pas_un_prenom_bien_lu() {
        assertThat(MrzParser.nettoyerNom("MALIK<<<<<<<<<<")).isEqualTo("MALIK");
        assertThat(MrzParser.nettoyerNom("FATIMA<ZAHRA<<<<<<")).isEqualTo("FATIMA ZAHRA");
        assertThat(MrzParser.nettoyerNom("FATIMA<ZAHRA<KKKKK")).isEqualTo("FATIMA ZAHRA");
    }
        @Test
    void ignore_le_remplissage_lu_comme_des_lettres_isolees() {
        String ligne = MrzParser.retirerJetonsDeRemplissage("BENNANI<K<SALMA<K<SSSK<<<<<<<<");
        String[] parties = ligne.split("<<", 2);
        assertThat(MrzParser.nettoyerNom(parties[0])).isEqualTo("BENNANI");
        assertThat(MrzParser.nettoyerNom(parties[1])).isEqualTo("SALMA");
    }
}