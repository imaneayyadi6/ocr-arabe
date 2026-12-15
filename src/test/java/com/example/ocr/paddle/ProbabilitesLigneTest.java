package com.example.ocr.paddle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Cout d'un nom sur ce que le modele arabe a vu. Les lignes sont fabriquees : a chaque position, les
 * probabilites des lettres, dans l'ordre ou le modele les rend (de gauche a droite, donc a l'envers).
 */
class ProbabilitesLigneTest {

    private static final List<String> DICO = List.of("blank", "ا", "إ", "ي", "م", "ن", "ب", "س", "ع", " ");

    /** Une ligne : chaque position donne ses lettres probables ; le reste est partage en tres petit. */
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

    private static final Map<String, Double> VIDE = Map.of("blank", 0.98);

    /** إيمان lu ايمان : le modele hesitait entre ا et إ sur la premiere lettre (a droite, donc en dernier). */
    private static ProbabilitesLigne imaneHamzaHesitante() {
        return ligne(VIDE, sur("ن"), VIDE, sur("ا"), VIDE, sur("م"), VIDE, sur("ي"), VIDE,
                Map.of("ا", 0.52, "إ", 0.45), VIDE);
    }

    @Test
    void la_lecture_ordinaire_ne_coute_rien() {
        assertThat(imaneHamzaHesitante().ecart("ايمان", false)).isEqualTo(0, within(1e-6));
    }

    @Test
    void la_hamza_en_second_choix_coute_presque_rien() {
        double e = imaneHamzaHesitante().ecart("إيمان", false);

        assertThat(e).isEqualTo(Math.log(0.45 / 0.52), within(1e-3));
    }

    @Test
    void un_nom_que_l_image_ne_montre_pas_coute_cher() {
        assertThat(imaneHamzaHesitante().ecart("سناء", false)).isLessThan(-20);
        assertThat(imaneHamzaHesitante().ecart("إيماب", false)).isLessThan(-5);
    }

    @Test
    void une_lettre_absente_du_modele_rend_moins_l_infini() {
        assertThat(imaneHamzaHesitante().ecart("إيمانة", false)).isEqualTo(Double.NEGATIVE_INFINITY);
    }

    @Test
    void autres_mots_sur_la_ligne_gratuits_dans_la_bande_payants_sinon() {
        // "عبس ايمان" en lecture : le nom est seulement une partie de la ligne
        List<Map<String, Double>> p = new ArrayList<>(List.of(VIDE, sur("ن"), VIDE, sur("ا"), VIDE, sur("م"),
                VIDE, sur("ي"), VIDE, sur("ا"), VIDE, sur(" "), VIDE, sur("س"), VIDE, sur("ب"), VIDE, sur("ع"), VIDE));
        @SuppressWarnings("unchecked")
        ProbabilitesLigne l = ligne(p.toArray(new Map[0]));

        assertThat(l.ecart("ايمان", true)).isEqualTo(0, within(1e-6));
        // 4 lettres hors du nom (espace compris)
        assertThat(l.ecart("ايمان", false)).isEqualTo(-4 * ProbabilitesLigne.LETTRE_HORS_NOM, within(1e-3));
    }

    @Test
    void espace_entre_les_mots_facultatif() {
        ProbabilitesLigne l = ligne(VIDE, sur("ب"), VIDE, sur("ا"), VIDE, sur("ع"), VIDE);

        assertThat(l.ecart("ع اب", false)).isEqualTo(0, within(1e-6));
    }
}
