package com.example.ocr.recto;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Choix des noms en arabe (lus par le modele arabe de PaddleOCR) en les confrontant aux noms en
 * francais de la carte. Cas tires de cartes lues floues ou penchees (noms remplaces par ceux du specimen).
 */
class LecteurNomsArabesTest {

    private static final Function<String, List<LecteurNomsArabes.Lecture>> SANS_BANDE = latin -> List.of();

    /** Ce que donnent les regles de position (nom arabe = 2e ligne, prenom = 1re). */
    private static LectureRecto lue(String nomArabe, String prenomArabe) {
        return new LectureRecto("U1234567", "EL ALAMI", "ZAINEB", nomArabe, prenomArabe);
    }

    private static LecteurNomsArabes.Lecture bande(String texte) {
        return new LecteurNomsArabes.Lecture(texte, true);
    }

    @Test
    void meme_prononciation_que_le_francais_confirme() {
        LectureRecto r = LecteurNomsArabes.controler(lue("العلمي", "زينب"), List.of("زينب", "العلمي"), SANS_BANDE);

        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.CONFIRME);
    }

    @Test
    void une_lecture_qui_ne_se_prononce_pas_comme_le_francais_est_refusee() {
        // "نيثب" ne se prononce pas ZAINEB (Z-N-B) : champ vide plutot qu'un faux nom
        LectureRecto r = LecteurNomsArabes.controler(lue("العلمي", "نيثب"), List.of("نيثب", "العلمي"), SANS_BANDE);

        assertThat(r.prenomArabe()).isNull();
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.DESACCORD);
    }

    @Test
    void debut_du_nom_coupe_refuse() {
        // carte penchee : la boite coupe le debut du mot, a droite. Ca ne se prononce pas comme le francais.
        LectureRecto r = LecteurNomsArabes.controler(lue(null, "ينب"), List.of("ينب"), SANS_BANDE);

        assertThat(r.prenomArabe()).isNull();
        assertThat(r.nomArabe()).isNull();
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.DESACCORD);
    }

    @Test
    void une_ligne_arabe_manquante_ne_decale_pas_le_nom_dans_le_prenom() {
        // seule la ligne du nom est detectee ; par position elle passerait en prenom
        LectureRecto r = LecteurNomsArabes.controler(lue(null, "العلمي"), List.of("العلمي"), SANS_BANDE);

        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.prenomArabe()).isNull();
    }

    @Test
    void ligne_arabe_non_detectee_relue_dans_la_bande_du_nom_francais() {
        List<String> bandesLues = new ArrayList<>();
        Function<String, List<LecteurNomsArabes.Lecture>> parBande = latin -> {
            bandesLues.add(latin);
            return List.of(bande(latin.equals("ZAINEB") ? "زينب" : "العلمي"));
        };

        LectureRecto r = LecteurNomsArabes.controler(lue(null, null), List.of("مزداد بتاريخ"), parBande);

        assertThat(bandesLues).containsExactlyInAnyOrder("ZAINEB", "EL ALAMI");
        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.CONFIRME);
    }

    @Test
    void lettres_latines_et_mots_en_trop_lus_dans_le_decor_sont_ignores() {
        LectureRecto r = LecteurNomsArabes.controler(lue(null, null), List.of(), latin -> latin.equals("ZAINEB")
                ? List.of(bande("wolYc زينب")) : List.of(bande("العلمي كر")));

        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(LecteurNomsArabes.morceaux("رفيع كر ١٢", true)).containsExactly("رفيع كر", "رفيع", "كر");
        assertThat(LecteurNomsArabes.morceaux("wolYc", true)).isEmpty();
    }

    @Test
    void un_mot_avec_une_lettre_latine_collee_est_mal_lu_et_refuse() {
        // "رفيع" lu "رفيR" ; sans le R, "رفي" se prononcerait encore RAFIA
        LectureRecto rafia = new LectureRecto("AB12345", "RAFIA", "ZAINEB", null, "زينب");

        LectureRecto r = LecteurNomsArabes.controler(rafia, List.of("زينب"), latin -> List.of(bande("رفيR")));

        assertThat(r.nomArabe()).isNull();
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.DESACCORD);
        assertThat(LecteurNomsArabes.morceaux("رفيR", true)).isEmpty();
    }

    @Test
    void un_mot_d_une_autre_ligne_ne_passe_pas_pour_un_nom_court() {
        // "العام" (ligne du directeur) se prononce L-M comme ALAM : ailleurs que dans la bande, on ne decoupe pas
        LectureRecto avecNomCourt = new LectureRecto("U1234567", "ALAM", "ZAINEB", null, null);

        LectureRecto r = LecteurNomsArabes.controler(avecNomCourt, List.of("المدير العام للأمن الوطني"), SANS_BANDE);

        assertThat(r.nomArabe()).isNull();
    }

    @Test
    void la_bande_n_est_relue_que_si_besoin() {
        List<String> bandesLues = new ArrayList<>();
        LecteurNomsArabes.controler(lue("العلمي", "زينب"), List.of("زينب", "العلمي"), latin -> {
            bandesLues.add(latin);
            return List.of();
        });

        assertThat(bandesLues).isEmpty();
    }

    @Test
    void sans_nom_francais_le_nom_arabe_reste_a_relire() {
        LectureRecto sansLatin = new LectureRecto("U1234567", null, null, "العلمي", "زينب");

        LectureRecto r = LecteurNomsArabes.controler(sansLatin, List.of("زينب"), SANS_BANDE);

        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.NON_CONTROLE);
    }
}
