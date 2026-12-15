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

    /** Ancien modele (donnees fictives) : la CIN est sous la photo, a droite, pas en bas a gauche. */
    private static final List<BlocTexte> ANCIEN_MODELE = List.of(
            bloc("ROYAUME DU MAROC", 70, 85, 240, 103),
            bloc("المملكة المغربية", 400, 95, 520, 115),
            bloc("CARTE NATIONALE D'IDENTITE", 70, 105, 240, 120),
            bloc("البطاقة الوطنية للتعريف", 395, 115, 520, 132),
            bloc("BM", 545, 160, 565, 175),
            bloc("ZAINEB", 60, 165, 125, 185),
            bloc("زينب", 370, 165, 400, 185),
            bloc("EL ALAMI", 60, 212, 145, 230),
            bloc("العلمي", 365, 205, 400, 222),
            bloc("Née le", 60, 236, 105, 252),
            bloc("14.07.1990", 180, 233, 260, 252),
            bloc("مزدادة بتاريخ", 345, 232, 400, 250),
            bloc("à RABAT", 40, 282, 180, 300),
            bloc("Valable jusqu'au", 40, 302, 140, 320),
            bloc("30.09.2030", 200, 300, 280, 320),
            bloc("صالحة إلى غاية", 330, 305, 380, 320),
            bloc("AB54321", 432, 323, 515, 343),
            bloc("FA", 545, 323, 565, 338),
            bloc("المدير العام للأمن الوطني", 150, 323, 300, 345));

    @Test
    void ancien_modele_la_cin_sous_la_photo_a_droite() {
        LectureRecto r = LecteurRectoPaddle.extraire(ANCIEN_MODELE, LecteurRectoPaddle::cinExacte);

        assertThat(r.cin()).isEqualTo("AB54321");
        assertThat(r.prenom()).isEqualTo("ZAINEB");
        assertThat(r.nom()).isEqualTo("EL ALAMI");
        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
    }

    @Test
    void un_bout_du_decor_lu_comme_un_mot_ne_passe_pas_pour_le_prenom() {
        // cas reel (ancien modele scanne) : le motif de fond au-dessus du prenom est lu "XIN",
        // petit bloc decale par rapport au bord gauche des champs
        List<BlocTexte> blocs = new java.util.ArrayList<>(ANCIEN_MODELE);
        blocs.add(bloc("XIN", 100, 140, 115, 158));

        LectureRecto r = LecteurRectoPaddle.extraire(blocs, LecteurRectoPaddle::cinExacte);

        assertThat(r.prenom()).isEqualTo("ZAINEB");
        assertThat(r.nom()).isEqualTo("EL ALAMI");
    }

    @Test
    void la_cin_a_gauche_reste_prioritaire_sur_un_numero_a_droite() {
        List<BlocTexte> blocs = new java.util.ArrayList<>(ANCIEN_MODELE);
        blocs.add(bloc("U1234567", 60, 330, 140, 350));

        assertThat(LecteurRectoPaddle.extraire(blocs, LecteurRectoPaddle::cinExacte).cin()).isEqualTo("U1234567");
    }

    /** Carte du modele actuel (CAN, dates avec "/"), telle que lue ligne par ligne par PaddleOCR-VL. */
    private static final List<BlocTexte> SPECIMEN = List.of(
            bloc("ROYAUME DU MAROC", 60, 55, 480, 85),
            bloc("المملكة المغربية", 860, 40, 1250, 80),
            bloc("CARTE NATIONALE D'IDENTITE", 60, 105, 480, 130),
            bloc("البطاقة الوطنية للتعريف", 860, 90, 1250, 120),
            bloc("زينب", 1190, 145, 1255, 175),
            bloc("ZAINEB", 520, 200, 635, 225),
            bloc("العلمي", 1170, 232, 1255, 262),
            bloc("EL ALAMI", 520, 285, 670, 310),
            bloc("05/12/1983", 795, 312, 950, 338),
            bloc("مزدادة بتاريخ", 1110, 312, 1250, 340),
            bloc("Née le", 520, 325, 580, 345),
            bloc("ب ورزازات", 1105, 355, 1250, 390),
            bloc("à OUARZAZATE", 520, 410, 750, 437),
            bloc("CAN 123457", 1215, 510, 1250, 655),
            bloc("المدير العام للأمن الوطني", 530, 535, 795, 568),
            bloc("عبد اللطيف حموشي", 560, 655, 760, 690),
            bloc("Valable jusqu'au", 745, 705, 905, 730),
            bloc("22/07/2029", 915, 700, 1065, 730),
            bloc("صالحة إلى غاية", 1080, 700, 1245, 730),
            bloc("U1234567", 200, 740, 370, 780),
            bloc("N°", 110, 755, 140, 780),
            bloc("رقم", 410, 750, 455, 780));

    @Test
    void modele_actuel_le_prenom_est_au_dessus_du_nom_et_l_arabe_est_lu() {
        LectureRecto r = LecteurRectoPaddle.extraire(SPECIMEN, LecteurRectoPaddle::cinExacte);

        assertThat(r.cin()).isEqualTo("U1234567");
        assertThat(r.nom()).isEqualTo("EL ALAMI");
        assertThat(r.prenom()).isEqualTo("ZAINEB");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.prenomArabe()).isEqualTo("زينب");
    }

    @Test
    void un_en_tete_lu_en_bas_de_la_carte_ne_cache_pas_les_noms() {
        // texte invente par un modele VL sur la zone de la photo, qui contient "ROYAUME"
        List<BlocTexte> blocs = new java.util.ArrayList<>(SPECIMEN);
        blocs.add(bloc("ROYAUME DU MAROC", 30, 250, 250, 600));

        LectureRecto r = LecteurRectoPaddle.extraire(blocs, LecteurRectoPaddle::cinExacte);

        assertThat(r.nom()).isEqualTo("EL ALAMI");
        assertThat(r.prenom()).isEqualTo("ZAINEB");
    }

    @Test
    void cas_reel_prenom_compose_au_dessus_du_nom() {
        // disposition d'une vraie carte (noms fictifs) : prenom compose en haut, nom en dessous, CAN imprime
        List<BlocTexte> blocs = List.of(
                bloc("ROYAUME DU MAROC", 60, 5, 356, 32),
                bloc("CARTE NATIONALE D'IDENTITE", 60, 39, 356, 63),
                bloc("محمد علي", 843, 89, 957, 128),
                bloc("MOHAMED ALI", 370, 114, 545, 144),
                bloc("بناني", 900, 151, 954, 186),
                bloc("BENNANI", 369, 176, 462, 202),
                bloc("Né le", 361, 208, 416, 236),
                bloc("25.11.2002", 571, 211, 693, 238),
                bloc("مزداد بتاريخ", 850, 218, 956, 246),
                bloc("CAN 123456", 915, 359, 948, 471),
                bloc("AB12345", 160, 475, 300, 507));

        LectureRecto r = LecteurRectoPaddle.extraire(blocs, LecteurRectoPaddle::cinExacte);

        assertThat(r.prenom()).isEqualTo("MOHAMED ALI");
        assertThat(r.nom()).isEqualTo("BENNANI");
        assertThat(r.prenomArabe()).isEqualTo("محمد علي");
        assertThat(r.nomArabe()).isEqualTo("بناني");
    }

    @Test
    void en_tete_arabe_non_lu_l_en_tete_francais_suffit() {
        // cas reel (capture d'ecran) : l'en-tete arabe n'est pas detecte, le francais oui
        List<BlocTexte> blocs = SPECIMEN.stream().filter(b -> !b.texte().contains("المملكة")
                && !b.texte().contains("البطاقة")).toList();

        LectureRecto r = LecteurRectoPaddle.extraire(blocs, LecteurRectoPaddle::cinExacte);

        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.nom()).isEqualTo("EL ALAMI");
    }

    @Test
    void ligne_de_naissance_arabe_non_lue_la_date_suffit() {
        List<BlocTexte> blocs = SPECIMEN.stream().filter(b -> !b.texte().contains("مزدادة")).toList();

        LectureRecto r = LecteurRectoPaddle.extraire(blocs, LecteurRectoPaddle::cinExacte);

        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.prenomArabe()).isEqualTo("زينب");
    }

    @Test
    void sans_aucun_en_tete_pas_de_nom_arabe() {
        List<BlocTexte> blocs = SPECIMEN.stream().filter(b -> !b.texte().contains("المملكة")
                && !b.texte().contains("البطاقة") && !b.texte().contains("ROYAUME")
                && !b.texte().contains("CARTE")).toList();

        LectureRecto r = LecteurRectoPaddle.extraire(blocs, LecteurRectoPaddle::cinExacte);

        assertThat(r.nomArabe()).isNull();
        assertThat(r.prenomArabe()).isNull();
    }

    @Test
    void cin_exacte_accepte_sept_chiffres_et_ignore_le_can() {
        assertThat(LecteurRectoPaddle.cinExacte("U1234567")).isEqualTo("U1234567");
        assertThat(LecteurRectoPaddle.cinExacte("N° U1234567")).isEqualTo("U1234567");
        assertThat(LecteurRectoPaddle.cinExacte("N°U1234567")).isEqualTo("U1234567");
        assertThat(LecteurRectoPaddle.cinExacte("AB123456")).isEqualTo("AB123456");
        // 1 lettre et 8 chiffres, zero en tete (specimen recent)
        assertThat(LecteurRectoPaddle.cinExacte("N° K01234567 رقم")).isEqualTo("K01234567");
        assertThat(LecteurRectoPaddle.cinExacte("K012345678")).isNull();
        assertThat(LecteurRectoPaddle.cinExacte("CAN 123457")).isNull();
        assertThat(LecteurRectoPaddle.cinExacte("22/07/2029")).isNull();
        assertThat(LecteurRectoPaddle.cinExacte("ROYAUME DU MAROC")).isNull();
        // la lettre I lue comme le chiffre 1
        assertThat(LecteurRectoPaddle.cinExacte("1975411")).isEqualTo("I975411");
        assertThat(LecteurRectoPaddle.cinExacte("N° 1975411")).isEqualTo("I975411");
        assertThat(LecteurRectoPaddle.cinExacte("123457")).isNull(); // 6 chiffres : le CAN
        assertThat(LecteurRectoPaddle.cinExacte("CAN 1234567")).isNull();
        assertThat(LecteurRectoPaddle.cinExacte("1975")).isNull();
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