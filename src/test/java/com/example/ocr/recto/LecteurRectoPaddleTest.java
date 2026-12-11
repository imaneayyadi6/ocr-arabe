package com.example.ocr.recto;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LecteurRectoPaddleTest {

    private static BlocTexte bloc(String t, int x1, int y1, int x2, int y2) {
        return new BlocTexte(t, 0.99, x1, y1, x2, y2);
    }

    private static BlocTexte arabe(int x1, int y1, int x2, int y2) {
        return new BlocTexte("", 0.0, x1, y1, x2, y2);
    }

    private static final List<BlocTexte> RECTO = List.of(
            arabe(497, 8, 746, 46),
            bloc("ROYAUME DU MAROC", 22, 14, 275, 38),
            arabe(501, 40, 745, 70),
            bloc("CARTE NATIONALE D'IDENTITE", 23, 46, 275, 66),
            arabe(714, 80, 763, 111),
            bloc("MOHAMED", 285, 107, 337, 132),
            new BlocTexte("XAYS", 0.93, 720, 127, 764, 155), // arabe mal lu, a droite
            bloc("EL IDRISSI", 286, 158, 352, 182),
            bloc("15.01.1990", 450, 185, 551, 209),
            bloc("Ne le", 284, 188, 324, 211),
            bloc("a RABAT", 287, 245, 512, 265),
            new BlocTexte("XY987654", 0.77, 736, 302, 762, 401), // numero vertical sur le bord droit
            bloc("10.10.2030", 442, 416, 757, 442),
            bloc("AB123456", 105, 417, 204, 445));

    @Test
    void retrouve_la_cin_le_prenom_et_le_nom() {
        LectureRecto r = LecteurRectoPaddle.extraire(RECTO);

        assertThat(r.cin()).isEqualTo("AB123456");
        assertThat(r.prenom()).isEqualTo("MOHAMED");
        assertThat(r.nom()).isEqualTo("EL IDRISSI");
    }

    @Test
    void rien_a_lire_donne_une_lecture_vide() {
        assertThat(LecteurRectoPaddle.extraire(List.of()).vide()).isTrue();
    }

    @Test
    void un_bloc_peu_sur_est_ignore() {
        List<BlocTexte> blocs = List.of(
                bloc("CARTE NATIONALE", 20, 10, 300, 40),
                new BlocTexte("MOHAMED", 0.2, 285, 107, 337, 132),
                bloc("15.01.1990", 450, 185, 551, 209),
                arabe(700, 182, 760, 213));

        assertThat(LecteurRectoPaddle.extraire(blocs).prenom()).isNull();
    }

    @Test
    void corrige_les_confusions_dans_la_cin() {
        assertThat(LecteurRectoPaddle.normaliserCin("AB12345G")).isNull();
        assertThat(LecteurRectoPaddle.normaliserCin("A8I23O56")).isEqualTo("AB123056");
        assertThat(LecteurRectoPaddle.normaliserCin("8K 123456")).isEqualTo("BK123456");
        assertThat(LecteurRectoPaddle.normaliserCin("J12345")).isEqualTo("J12345");
        assertThat(LecteurRectoPaddle.normaliserCin("ROYAUME")).isNull();
        assertThat(LecteurRectoPaddle.normaliserCin("10.10.2030")).isNull();
        assertThat(LecteurRectoPaddle.normaliserCin("1990")).isNull();
    }

    @Test
    void une_ligne_en_minuscules_n_est_pas_un_nom() {
        List<BlocTexte> blocs = List.of(
                bloc("ROYAUME DU MAROC", 22, 14, 275, 38),
                bloc("Ne le", 285, 100, 330, 120),
                bloc("MOHAMED", 285, 130, 337, 150),
                bloc("EL IDRISSI", 286, 160, 352, 180),
                bloc("15.01.1990", 450, 200, 551, 220),
                bloc("AB123456", 105, 417, 204, 445),
                arabe(700, 10, 760, 40));

        LectureRecto r = LecteurRectoPaddle.extraire(blocs);

        assertThat(r.prenom()).isEqualTo("MOHAMED");
        assertThat(r.nom()).isEqualTo("EL IDRISSI");
    }

    @Test
    void sans_en_tete_ni_date_on_ne_devine_pas_de_nom() {
        // photo trop floue : seuls des morceaux de texte en majuscules sont lus, sans
        // repere sur la carte
        List<BlocTexte> blocs = List.of(
                bloc("RQYAUMEDU", 80, 27, 282, 61),
                bloc("XKZRTPLMQWNBVCAAZZSE", 269, 698, 611, 725),
                bloc("AB", 348, 756, 473, 781));

        LectureRecto r = LecteurRectoPaddle.extraire(blocs);

        assertThat(r.prenom()).isNull();
        assertThat(r.nom()).isNull();
    }
}