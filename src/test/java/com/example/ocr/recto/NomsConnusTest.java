package com.example.ocr.recto;

import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Correction des noms arabes a une lettre pres avec la liste des noms connus. */
class NomsConnusTest {

    private static final NomsConnus LISTE = NomsConnus.charger();

    @Test
    void les_listes_livrees_sont_chargees() {
        assertThat(LISTE.taille()).isGreaterThan(500);
    }

    @Test
    void corrige_une_hamza_ou_un_point_mal_lus() {
        assertThat(LISTE.corriger("سناع", "SANAA")).isEqualTo("سناء");
        assertThat(LISTE.corriger("زكرياع", "ZAKARIA")).isEqualTo("زكرياء");
        assertThat(LISTE.corriger("هذي", "HOUDA")).isEqualTo("هدى");
        assertThat(LISTE.corriger("يحيي", "YAHYA")).isEqualTo("يحيى");
        assertThat(LISTE.corriger("اكرام", "IKRAM")).isEqualTo("إكرام");
        assertThat(LISTE.corriger("القادر ي", "KADIRI")).isEqualTo("القادري");
    }

    @Test
    void corrige_une_lettre_sautee() {
        assertThat(LISTE.corriger("يمان", "IMANE")).isEqualTo("إيمان");
        assertThat(LISTE.corriger("بلغتي", "BELGHITI")).isEqualTo("بلغيتي");
        assertThat(LISTE.corriger("المسكني", "MESKINI")).isEqualTo("المسكيني");
    }

    @Test
    void lettres_persanes_remplacees_par_les_arabes() {
        assertThat(LISTE.retoucher("کوثر", "KAWTAR")).isEqualTo("كوثر");
        assertThat(NomsConnus.propre("نسرین")).isEqualTo("نسرين");
    }

    @Test
    void un_nom_de_la_liste_n_est_pas_touche() {
        assertThat(LISTE.corriger("سعيد", "SAID")).isNull();
        assertThat(LISTE.retoucher("سعيد", "SAID")).isEqualTo("سعيد");
    }

    @Test
    void un_nom_rare_absent_de_la_liste_reste_tel_que_lu() {
        assertThat(LISTE.corriger("القرطبي", "EL KORTOBI")).isNull();
        assertThat(LISTE.retoucher("القرطبي", "EL KORTOBI")).isEqualTo("القرطبي");
    }

    @Test
    void une_lettre_lue_n_est_jamais_effacee() {
        // noms rares justes, a une lettre en trop d'un nom courant de la liste
        assertThat(LISTE.corriger("أمنية", "OUMNIA")).isNull();
        assertThat(LISTE.corriger("الخليفي", "LAKHLIFI")).isNull();
    }

    @Test
    void jamais_un_nom_qui_ne_se_prononce_pas_comme_le_francais() {
        assertThat(LISTE.corriger("سناع", "SALMA")).isNull();
    }

    @Test
    void deux_noms_aussi_proches_on_ne_choisit_pas() {
        NomsConnus deux = NomsConnus.de("أمين", "آمين");
        assertThat(deux.corriger("امين", "AMINE")).isNull();
    }

    @Test
    void trop_loin_de_la_lecture_pas_de_correction() {
        assertThat(LISTE.corriger("حدو", "OUHADDOU")).isNull();
    }

    @Test
    void ecarts() {
        assertThat(NomsConnus.distance("سناع", "سناء")).isEqualTo(0.5);
        assertThat(NomsConnus.distance("هذي", "هدى")).isEqualTo(0.75);
        assertThat(NomsConnus.distance("يمان", "إيمان")).isEqualTo(0.5);
        assertThat(NomsConnus.distance("سعيد", "سعيد")).isZero();
    }

    private static LecteurRectoVl.Ligne ligne(String vl, String secondAvis) {
        return new LecteurRectoVl.Ligne(new BlocTexte(vl, 1.0, 0, 0, 10, 10), secondAvis);
    }

    private static final Function<String, List<LecteurRectoVl.Lecture>> SANS_BANDE = latin -> List.of();

    @Test
    void controle_corrige_le_prenom_lu_avec_un_point_en_trop() {
        LectureRecto lue = new LectureRecto("U1234567", "TAHIRI", "HOUDA", "الطاهري", "هذي");
        LectureRecto r = LecteurRectoVl.controler(lue,
                List.of(ligne("هذي", "هذي"), ligne("الطاهري", "الطاهري")), SANS_BANDE, LISTE);
        assertThat(r.prenomArabe()).isEqualTo("هدى");
        assertThat(r.nomArabe()).isEqualTo("الطاهري");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.CORRIGE_PAR_LISTE);
    }

    @Test
    void controle_rattrape_une_lecture_qui_ne_se_prononcait_plus_comme_le_francais() {
        // "نييل" (ب lu ي) ne se prononce pas NABIL : sans liste le champ resterait vide
        LectureRecto lue = new LectureRecto("U1234567", "DRISSI", "NABIL", "الدريسي", "نييل");
        List<LecteurRectoVl.Ligne> lignes = List.of(ligne("نييل", null), ligne("الدريسي", "الدريسي"));
        assertThat(LecteurRectoVl.controler(lue, lignes, SANS_BANDE).prenomArabe()).isNull();
        LectureRecto r = LecteurRectoVl.controler(lue, lignes, SANS_BANDE, LISTE);
        assertThat(r.prenomArabe()).isEqualTo("نبيل");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.CORRIGE_PAR_LISTE);
    }

    @Test
    void controle_ne_touche_pas_un_nom_confirme_de_la_liste() {
        LectureRecto lue = new LectureRecto("U1234567", "EL ALAMI", "ZAINEB", "العلمي", "زينب");
        LectureRecto r = LecteurRectoVl.controler(lue,
                List.of(ligne("زينب", "زينب"), ligne("العلمي", "العلمي")), SANS_BANDE, LISTE);
        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.CONFIRME);
    }
}
