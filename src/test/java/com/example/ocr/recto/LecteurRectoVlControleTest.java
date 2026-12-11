package com.example.ocr.recto;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Choix des noms en arabe en les confrontant aux noms en francais de la carte.
 * Cas tires d'une vraie carte lue floue ou penchee (noms remplaces par ceux du specimen).
 */
class LecteurRectoVlControleTest {

    private static LecteurRectoVl.Ligne ligne(String vl, String secondAvis) {
        return new LecteurRectoVl.Ligne(new BlocTexte(vl, 1.0, 0, 0, 10, 10), secondAvis);
    }

    private static final Function<String, List<LecteurRectoVl.Lecture>> SANS_BANDE = latin -> List.of();

    /** Ce que donnent les regles de position (nom arabe = 2e ligne, prenom = 1re). */
    private static LectureRecto lue(String nomArabe, String prenomArabe) {
        return new LectureRecto("U1234567", "EL ALAMI", "ZAINEB", nomArabe, prenomArabe);
    }

    @Test
    void deux_modeles_d_accord_et_meme_prononciation_que_le_francais() {
        LectureRecto r = LecteurRectoVl.controler(lue("العلمي", "زينب"),
                List.of(ligne("زينب", "زينب"), ligne("العلمي", "العلمي")), SANS_BANDE);

        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.CONFIRME);
    }

    @Test
    void desaccord_departage_par_le_nom_en_francais() {
        // PaddleOCR-VL lit "نيثب", le modele arabe "زينب" ; la carte dit ZAINEB (Z-N-B)
        LectureRecto r = LecteurRectoVl.controler(lue("العلمي", "نيثب"),
                List.of(ligne("نيثب", "زينب"), ligne("العلمي", "العلمي")), SANS_BANDE);

        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.DEPARTAGE_PAR_LATIN);
    }

    @Test
    void debut_du_nom_coupe_les_deux_modeles_d_accord_mais_refuse() {
        // cas reel (carte penchee) : la boite coupe le debut du mot, a droite ; les deux modeles lisent
        // la meme chose tronquee. Ca ne se prononce pas comme le francais : refuse.
        LectureRecto r = LecteurRectoVl.controler(lue(null, "ينب"),
                List.of(ligne("ينب", "ينب")), SANS_BANDE);

        assertThat(r.prenomArabe()).isNull();
        assertThat(r.nomArabe()).isNull();
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.DESACCORD);
    }

    @Test
    void une_ligne_arabe_manquante_ne_decale_pas_le_nom_dans_le_prenom() {
        // cas reel (carte en gris) : seule la ligne du nom est detectee ; par position elle passe en prenom
        LectureRecto r = LecteurRectoVl.controler(lue(null, "العلمي"),
                List.of(ligne("العلمي", "العلمي")), SANS_BANDE);

        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.prenomArabe()).isNull();
    }

    @Test
    void ligne_arabe_non_detectee_relue_dans_la_bande_du_nom_francais() {
        // cas reel (carte floue) : aucun nom arabe detecte ; on relit la bande a cote de chaque nom francais
        List<String> bandesLues = new ArrayList<>();
        Function<String, List<LecteurRectoVl.Lecture>> bande = latin -> {
            bandesLues.add(latin);
            return latin.equals("ZAINEB") ? List.of(new LecteurRectoVl.Lecture("زينب", "زينب"))
                    : List.of(new LecteurRectoVl.Lecture("", "العلمي"));
        };

        LectureRecto r = LecteurRectoVl.controler(lue(null, null), List.of(ligne("مزداد بتاريخ", "مزداد بتاريخ")),
                bande);

        assertThat(bandesLues).containsExactlyInAnyOrder("ZAINEB", "EL ALAMI");
        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.DEPARTAGE_PAR_LATIN);
    }

    @Test
    void lettres_latines_et_mots_en_trop_lus_dans_le_decor_sont_ignores() {
        // cas reels dans la bande du nom : le modele arabe ajoute des lettres du decor
        LectureRecto r = LecteurRectoVl.controler(lue(null, null), List.of(), latin -> latin.equals("ZAINEB")
                ? List.of(new LecteurRectoVl.Lecture("زينب", "wolYc", true))
                : List.of(new LecteurRectoVl.Lecture("", "العلمي كر", true)));

        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(LecteurRectoVl.morceaux("رفيع كر ١٢", true)).containsExactly("رفيع كر", "رفيع", "كر");
        assertThat(LecteurRectoVl.morceaux("wolYc", true)).isEmpty();
    }

    @Test
    void un_mot_avec_une_lettre_latine_collee_est_mal_lu_et_refuse() {
        // cas reel (flou moyen) : "رفيع" lu "رفيR" ; sans le R, "رفي" se prononcerait encore RAFIA
        LectureRecto rafia = new LectureRecto("AB12345", "RAFIA", "ZAINEB", null, "زينب");

        LectureRecto r = LecteurRectoVl.controler(rafia, List.of(ligne("زينب", "زينب")),
                latin -> List.of(new LecteurRectoVl.Lecture("شليج", "رفيR", true)));

        assertThat(r.nomArabe()).isNull();
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.DESACCORD);
        assertThat(LecteurRectoVl.morceaux("رفيR", true)).isEmpty();
    }

    @Test
    void un_mot_d_une_autre_ligne_ne_passe_pas_pour_un_nom_court() {
        // "العام" (ligne du directeur) se prononce L-M comme ALAM : ailleurs que dans la bande, on ne decoupe pas
        LectureRecto avecNomCourt = new LectureRecto("U1234567", "ALAM", "ZAINEB", null, null);

        LectureRecto r = LecteurRectoVl.controler(avecNomCourt,
                List.of(ligne("المدير العام للأمن الوطني", "المدير العام للأمن الوطني")), SANS_BANDE);

        assertThat(r.nomArabe()).isNull();
    }

    @Test
    void la_bande_n_est_relue_que_si_besoin() {
        List<String> bandesLues = new ArrayList<>();
        LecteurRectoVl.controler(lue("العلمي", "زينب"),
                List.of(ligne("زينب", "زينب"), ligne("العلمي", "العلمي")), latin -> {
                    bandesLues.add(latin);
                    return List.of();
                });

        assertThat(bandesLues).isEmpty();
    }

    @Test
    void sans_nom_francais_le_nom_arabe_reste_a_relire() {
        LectureRecto sansLatin = new LectureRecto("U1234567", null, null, "العلمي", "زينب");

        LectureRecto r = LecteurRectoVl.controler(sansLatin, List.of(ligne("زينب", "زينب")), SANS_BANDE);

        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.controleArabe()).isEqualTo(ControleArabe.NON_CONTROLE);
    }

    @Test
    void les_differences_d_ecriture_ne_comptent_pas() {
        assertThat(LecteurRectoVl.memeNom("الإدريسي", "الادريسي")).isTrue();
        assertThat(LecteurRectoVl.memeNom("عبد الله", "عبدالله")).isTrue();
        assertThat(LecteurRectoVl.memeNom("محمّد", "محمد")).isTrue();
        assertThat(LecteurRectoVl.memeNom("زينب", "نيثب")).isFalse();
        assertThat(LecteurRectoVl.memeNom("", "")).isFalse();
    }
}
