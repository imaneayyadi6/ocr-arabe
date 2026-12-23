package com.example.ocr.recto;

import java.util.List;
import java.util.Map;
import com.example.ocr.paddle.ProbabilitesLigne;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Choix parmi les noms de la liste d'apres ce que le modele a vu ({@link LecteurNomsArabes#parScore}).
 * Lignes fabriquees : a chaque position, les lettres probables, de gauche a droite (a l'envers).
 */
class LecteurNomsArabesScoreTest {

    private static final List<String> DICO = List.of("blank", "ا", "إ", "أ", "ي", "م", "ن", "ب", "س", "ش", " ");
    private static final Map<String, Double> VIDE = Map.of("blank", 0.98);

    @SafeVarargs
    private static ProbabilitesLigne ligne(Map<String, Double>... positions) {
        int classes = DICO.size();
        float[] sortie = new float[positions.length * classes];
        for (int t = 0; t < positions.length; t++) {
            for (int c = 0; c < classes; c++) {
                sortie[t * classes + c] = 0.0001f;
            }
            for (var e : positions[t].entrySet()) {
                sortie[t * classes + DICO.indexOf(e.getKey())] = e.getValue().floatValue();
            }
        }
        return ProbabilitesLigne.de(sortie, positions.length, classes, DICO);
    }

    private static Map<String, Double> sur(String lettre) {
        return Map.of(lettre, 0.98);
    }

    private static LecteurNomsArabes.Lecture lecture(String texte, ProbabilitesLigne p) {
        return new LecteurNomsArabes.Lecture(texte, false, p);
    }

    @Test
    void imane_lu_sans_hamza_et_point_mal_lu_retrouve_par_score() {
        // lu "ايماب" : hamza perdue et ن lu ب, mais le modele voyait ن et إ en second choix
        ProbabilitesLigne p = ligne(VIDE, Map.of("ب", 0.55, "ن", 0.40), VIDE, sur("ا"), VIDE, sur("م"), VIDE,
                sur("ي"), VIDE, Map.of("ا", 0.52, "إ", 0.45), VIDE);
        NomsConnus liste = NomsConnus.de("إيمان", "أيمن", "سناء");

        LecteurNomsArabes.Choix c = LecteurNomsArabes.parScore("IMANE", List.of(lecture("ايماب", p)), null,
                liste.candidats("IMANE"), liste);

        assertThat(c.texte()).isEqualTo("إيمان");
        assertThat(c.verdict()).isEqualTo(ControleArabe.CORRIGE_PAR_LISTE);
    }

    @Test
    void aucun_nom_de_la_liste_vu_sur_l_image_rien_n_est_invente() {
        // la ligne montre "سبس" : rien a voir avec IMANE
        ProbabilitesLigne p = ligne(VIDE, sur("س"), VIDE, sur("ب"), VIDE, sur("س"), VIDE);
        NomsConnus liste = NomsConnus.de("إيمان");

        assertThat(LecteurNomsArabes.parScore("IMANE", List.of(lecture("سبس", p)), null, liste.candidats("IMANE"),
                liste)).isNull();
    }

    @Test
    void nom_rare_bien_lu_absent_de_la_liste_garde() {
        // أمنية est lu net ; منية (dans la liste) ne garde pas le أ : le nom lu reste
        List<String> dico = DICO;
        assertThat(dico).contains("أ");
        ProbabilitesLigne p = ligne(VIDE, sur("ي"), VIDE, sur("ن"), VIDE, sur("م"), VIDE, sur("أ"), VIDE);
        NomsConnus liste = NomsConnus.de("مني");
        LecteurNomsArabes.Choix lu = new LecteurNomsArabes.Choix("أمني", ControleArabe.CONFIRME);

        LecteurNomsArabes.Choix c = LecteurNomsArabes.parScore("OUMNI", List.of(lecture("أمني", p)), lu,
                liste.candidats("OUMNI"), liste);

        assertThat(c).isEqualTo(lu);
    }

    @Test
    void une_lettre_bien_lue_n_est_jamais_effacee() {
        // lu "سباني" (ي final net) ; "سبان" est dans la liste mais il faudrait effacer le ي
        ProbabilitesLigne p = ligne(VIDE, Map.of("ي", 0.5, "blank", 0.49), VIDE, sur("ن"), VIDE, sur("ا"), VIDE,
                sur("ب"), VIDE, sur("س"), VIDE);
        NomsConnus liste = NomsConnus.de("سبان");
        LecteurNomsArabes.Choix lu = new LecteurNomsArabes.Choix("سباني", ControleArabe.CONFIRME);

        assertThat(LecteurNomsArabes.parScore("SEBBANI", List.of(lecture("سباني", p)), lu, liste.candidats("SEBBANI"),
                liste)).isEqualTo(lu);
    }

    @Test
    void correction_par_la_liste_refusee_si_l_image_montre_nettement_la_lecture() {
        // "سنيم" lu net (س sur), la liste propose "شنيم" (point en plus) : l'image ne le montre pas
        ProbabilitesLigne p = ligne(VIDE, sur("م"), VIDE, sur("ي"), VIDE, sur("ن"), VIDE, sur("س"), VIDE);
        LecteurNomsArabes.Choix corrige = new LecteurNomsArabes.Choix("شنيم", ControleArabe.CORRIGE_PAR_LISTE, "سنيم");

        LecteurNomsArabes.Choix c = LecteurNomsArabes.parScore("SNIM", List.of(lecture("سنيم", p)), corrige,
                List.of(), NomsConnus.AUCUN);

        assertThat(c.texte()).isEqualTo("سنيم");
        assertThat(c.verdict()).isEqualTo(ControleArabe.CONFIRME);
    }

    @Test
    void correction_par_la_liste_gardee_si_le_modele_hesitait() {
        // le modele hesitait entre س et ش : la correction de la liste reste
        ProbabilitesLigne p = ligne(VIDE, sur("م"), VIDE, sur("ي"), VIDE, sur("ن"), VIDE,
                Map.of("س", 0.55, "ش", 0.40), VIDE);
        LecteurNomsArabes.Choix corrige = new LecteurNomsArabes.Choix("شنيم", ControleArabe.CORRIGE_PAR_LISTE, "سنيم");

        assertThat(LecteurNomsArabes.parScore("SNIM", List.of(lecture("سنيم", p)), corrige, List.of(),
                NomsConnus.AUCUN)).isEqualTo(corrige);
    }

    @Test
    void nom_connu_deja_lu_n_est_pas_remis_en_cause() {
        NomsConnus liste = NomsConnus.de("إيمان", "ايمان");
        LecteurNomsArabes.Choix lu = new LecteurNomsArabes.Choix("ايمان", ControleArabe.CONFIRME);

        assertThat(LecteurNomsArabes.parScore("IMANE", List.of(), lu, liste.candidats("IMANE"), liste)).isEqualTo(lu);
    }
}
