package com.example.ocr.mrz;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests de l'analyse MRZ. Toutes les donnees sont fictives :
 * les lignes sont construites avec des chiffres de controle calcules (norme
 * ICAO 9303).
 */
class MrzParserTest {

    // ------------------------------------------------------------- jeu de donnees
    // fictif

    /**
     * Construit les 3 lignes MRZ d'une CNIE fictive, avec des chiffres de controle
     * valides.
     */
    private static String mrz(String cin, String nom, String prenom) {
        String doc = "Z12345678";
        String naissance = "900115";
        String expiration = "320620";
        String l1 = completer("IDMAR" + doc + MrzParser.chiffreDeControle(doc) + cin);
        String debutL2 = naissance + MrzParser.chiffreDeControle(naissance) + "M"
                + expiration + MrzParser.chiffreDeControle(expiration) + "MAR" + "<".repeat(11);
        String composite = l1.substring(5, 30) + debutL2.substring(0, 7) + debutL2.substring(8, 15)
                + debutL2.substring(18, 29);
        String l2 = debutL2 + MrzParser.chiffreDeControle(composite);
        String l3 = completer(nom.replace(' ', '<') + "<<" + prenom.replace(' ', '<'));
        return l1 + "\n" + l2 + "\n" + l3;
    }

    private static String completer(String s) {
        return (s + "<".repeat(30)).substring(0, 30);
    }

    // ------------------------------------------------------------- lecture
    // nominale

    @Test
    void lit_la_cin_le_nom_et_le_prenom_dune_mrz_valide() {
        MrzResult r = MrzParser.parse(mrz("AB123456", "EL IDRISSI", "MOHAMED"));

        assertThat(r.mrzTrouvee()).isTrue();
        assertThat(r.cin()).isEqualTo("AB123456");
        assertThat(r.nom()).isEqualTo("EL IDRISSI");
        assertThat(r.prenom()).isEqualTo("MOHAMED");
        assertThat(r.controlesOk()).isTrue();
        assertThat(r.aVerifier()).isFalse();
        assertThat(r.alertes()).isEmpty();
    }

    @Test
    void lit_une_cin_a_une_seule_lettre() {
        MrzResult r = MrzParser.parse(mrz("K456789", "BENNANI", "SALMA"));

        assertThat(r.cin()).isEqualTo("K456789");
        assertThat(r.controlesOk()).isTrue();
    }

    @Test
    void lit_un_nom_et_un_prenom_composes() {
        MrzResult r = MrzParser.parse(mrz("G77812", "EL AMRANI", "FATIMA ZAHRA"));

        assertThat(r.nom()).isEqualTo("EL AMRANI");
        assertThat(r.prenom()).isEqualTo("FATIMA ZAHRA");
    }

    @Test
    void ignore_les_lignes_qui_precedent_la_mrz() {
        String texte = "ROYAUME DU MAROC\nADRESSE 12 RUE EXEMPLE\n" + mrz("AB123456", "EL IDRISSI", "MOHAMED");

        assertThat(MrzParser.parse(texte).cin()).isEqualTo("AB123456");
    }

    // ------------------------------------------------------------- corrections OCR

    @Test
    void corrige_un_prefixe_de_cin_lu_comme_un_chiffre() {
        String lu = mrz("AB123456", "EL IDRISSI", "MOHAMED").replaceFirst("AB123456", "A8123456");

        MrzResult r = MrzParser.parse(lu);

        assertThat(r.cin()).isEqualTo("AB123456");
        assertThat(r.controlesOk()).isTrue();
    }

    @Test
    void replace_le_controle_global_quand_des_chevrons_manquent() {
        String[] l = mrz("AB123456", "EL IDRISSI", "MOHAMED").split("\n");
        String l2Tronquee = l[1].substring(0, 21) + l[1].charAt(29);

        MrzResult r = MrzParser.parse(l[0] + "\n" + l2Tronquee + "\n" + l[2]);

        assertThat(r.controlesOk()).isTrue();
    }

    // ------------------------------------------------------------- anomalies

    @Test
    void signale_un_controle_global_incorrect() {
        String[] l = mrz("AB123456", "EL IDRISSI", "MOHAMED").split("\n");
        char faux = l[1].charAt(29) == '5' ? '6' : '5';
        String l2Faussee = l[1].substring(0, 29) + faux;

        MrzResult r = MrzParser.parse(l[0] + "\n" + l2Faussee + "\n" + l[2]);

        assertThat(r.controlesOk()).isFalse();
        assertThat(r.aVerifier()).isTrue();
        assertThat(r.alertes()).contains(AlerteMrz.CONTROLE_GLOBAL);
    }

    @Test
    void demande_une_verification_si_le_prenom_manque() {
        String[] l = mrz("AB123456", "EL IDRISSI", "MOHAMED").split("\n");

        MrzResult r = MrzParser.parse(l[0] + "\n" + l[1] + "\n" + completer("EL<IDRISSI"));

        assertThat(r.prenom()).isNull();
        assertThat(r.aVerifier()).isTrue();
        assertThat(r.alertes()).contains(AlerteMrz.PRENOM_NON_LU);
    }

    @Test
    void renvoie_introuvable_sans_mrz() {
        MrzResult r = MrzParser.parse("CARTE NATIONALE D'IDENTITE\nRECTO");

        assertThat(r.mrzTrouvee()).isFalse();
        assertThat(r.aVerifier()).isTrue();
        assertThat(r.alertes()).containsExactly(AlerteMrz.MRZ_INTROUVABLE);
    }

    @Test
    void renvoie_introuvable_pour_un_texte_null() {
        assertThat(MrzParser.parse(null).mrzTrouvee()).isFalse();
    }

    // ------------------------------------------------------------- chiffre de
    // controle ICAO

    @Test
    void calcule_les_chiffres_de_controle_de_lexemple_icao_9303() {
        // Exemple officiel du document ICAO 9303 (specimen "UTOPIA")
        assertThat(MrzParser.chiffreDeControle("L898902C3")).isEqualTo(6);
        assertThat(MrzParser.chiffreDeControle("740812")).isEqualTo(2);
        assertThat(MrzParser.chiffreDeControle("120415")).isEqualTo(9);
    }
}