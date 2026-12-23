package com.example.ocr.recto;

import java.awt.image.BufferedImage;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import com.example.ocr.engine.BudgetTemps;
import com.example.ocr.paddle.ModelesPaddle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Retrouve la CIN, le prenom et le nom parmi les blocs lus sur le recto.
 * Le prenom et le nom sont les lignes en majuscules entre l'en-tete et la date
 * de naissance ;
 * la CIN est le bloc au bon format le plus bas a gauche.
 */
@Component
public class LecteurRectoPaddle {

    private static final Logger log = LoggerFactory.getLogger(LecteurRectoPaddle.class);
    private static final Pattern ENTETE = Pattern.compile("ROYAUME|MAROC|CARTE|NATIONALE|IDENTIT");
    private static final Pattern DATE = Pattern.compile("\\d{2}[.,/]\\d{2}[.,/]\\d{4}");
    private static final Pattern CIN = Pattern.compile("^[A-Z]{1,2}\\d{3,6}$");
    private static final Pattern NOM_LATIN = Pattern.compile("^[A-Z][A-Z' -]+$");
    private static final Pattern CIN_EXACTE = Pattern.compile("^[A-Z]{1,2}\\d{3,8}$");
    private static final Pattern ENTETE_ARABE = Pattern.compile("المملكة|البطاقة|الوطنية|للتعريف");
    private static final Pattern NAISSANCE_ARABE = Pattern.compile("مزداد|بتاريخ");
    private static final Pattern NOM_ARABE = Pattern.compile("^[\\p{IsArabic} ]+$");
    private static final double SCORE_MIN = 0.5;
    private static final double NETTETE_MIN = 15;
    private static final double SCORE_MIN_NOM = 0.7;
    private static final double COLONNE_DROITE = 0.6;
    private static final double PART_ENTETE = 0.3;

    private final ModelesPaddle modeles;

    public LecteurRectoPaddle(ModelesPaddle modeles) {
        this.modeles = modeles;
    }

    public boolean disponible() {
        return modeles.disponible();
    }

    /**
     * La premiere lecture est toujours faite en entier ; les relectures (contraste, nettete) seulement
     * s'il reste du temps.
     */
    public LectureRecto lire(BufferedImage photo, BudgetTemps budget) {
        LectureRecto r = lire(photo, UnaryOperator.identity());
        // Photo trop floue : aucune retouche ne fera apparaitre les lettres, on repond tout de suite.
        if (!complet(r) && modeles.nettete(photo) < NETTETE_MIN) {
            return r;
        }
        // Champ manquant : on relit avec le contraste remonte, puis avec les lettres accentuees.
        // Chaque champ deja trouve est garde ; le nom et le prenom viennent toujours de la meme lecture.
        for (UnaryOperator<BufferedImage> retouche : List.of(ModelesPaddle.CONTRASTE, ModelesPaddle.CONTRASTE_ET_NETTETE)) {
            if (complet(r) || budget.epuise()) {
                break;
            }
            LectureRecto autre = lire(photo, retouche);
            boolean nomManquant = r.nom() == null || r.prenom() == null;
            boolean nomTrouve = autre.nom() != null && autre.prenom() != null;
            r = new LectureRecto(r.cin() != null ? r.cin() : autre.cin(),
                    nomManquant && nomTrouve ? autre.nom() : r.nom(),
                    nomManquant && nomTrouve ? autre.prenom() : r.prenom());
        }
        return r;
    }

    private LectureRecto lire(BufferedImage photo, UnaryOperator<BufferedImage> retouche) {
        List<BlocTexte> blocs = modeles.lireBlocs(photo, retouche);
        if (log.isDebugEnabled()) {
            for (BlocTexte b : blocs) {
                log.debug("[diag paddle] y={}-{} x={}-{} {} score={}", b.y1(), b.y2(), b.x1(), b.x2(),
                        genre(b.texte()), String.format("%.2f", b.score()));
            }
        }
        return extraire(blocs);
    }

    private static boolean complet(LectureRecto r) {
        return r.cin() != null && r.nom() != null && r.prenom() != null;
    }

    static LectureRecto extraire(List<BlocTexte> blocs) {
        return extraire(blocs, LecteurRectoPaddle::normaliserCin);
    }

    /**
     * @param lireCin transforme le texte d'un bloc (colonne de gauche) en numero de CIN, ou null
     */
    static LectureRecto extraire(List<BlocTexte> blocs, Function<String, String> lireCin) {
        if (blocs.isEmpty()) {
            return new LectureRecto(null, null, null);
        }
        int gauche = blocs.stream().mapToInt(BlocTexte::x1).min().orElse(0);
        int droite = blocs.stream().mapToInt(BlocTexte::x2).max().orElse(1);
        int haut = blocs.stream().mapToInt(BlocTexte::y1).min().orElse(0);
        int bas = blocs.stream().mapToInt(BlocTexte::y2).max().orElse(1);
        double limiteColonne = gauche + COLONNE_DROITE * (droite - gauche);
        // l'en-tete est en haut de la carte : un bloc "ROYAUME..." plus bas est une erreur de lecture
        double limiteEntete = haut + PART_ENTETE * (bas - haut);
        List<BlocTexte> entetes = blocs.stream().filter(b -> entete(b) && b.y2() < limiteEntete).toList();

        int basEntete = entetes.stream().mapToInt(BlocTexte::y2).max().orElse(haut - 1);
        int hautDate = blocs.stream()
                .filter(b -> DATE.matcher(b.texte()).find() && b.y1() > basEntete)
                .mapToInt(BlocTexte::y1).min().orElse(Integer.MAX_VALUE);

        // nouveau modele : la CIN est en bas a gauche ; ancien modele : sous la photo, a droite.
        // On cherche d'abord a gauche, puis sur le reste de la carte (sous l'en-tete).
        String cin = cinDans(blocs.stream().filter(b -> b.x1() < limiteColonne), lireCin);
        if (cin == null) {
            // a droite, au milieu du texte arabe lu en lettres latines : seulement un numero lu tel quel
            cin = cinDans(blocs.stream().filter(b -> b.x1() >= limiteColonne && b.y1() > basEntete),
                    LecteurRectoPaddle::cinExacte);
        }

        // Sans en-tete ni date de naissance, on ne sait pas ou sont les noms : mieux vaut rien qu'un faux nom.
        boolean repereTrouve = !entetes.isEmpty() && hautDate != Integer.MAX_VALUE;
        // le prenom et le nom commencent au meme bord gauche que "Ne(e) le" : un bout du decor lu
        // comme du texte (ex. "XIN" dans le motif de fond) est decale et ecarte
        BlocTexte neLe = blocs.stream().filter(b -> b.y1() > basEntete && NE_LE.matcher(LecteurRecto.latin(b.texte())
                .toUpperCase().strip()).find()).findFirst().orElse(null);
        List<String> noms = !repereTrouve ? List.of() : blocs.stream()
                .filter(b -> b.y1() > basEntete && b.y1() < hautDate && b.x1() < limiteColonne)
                .filter(b -> neLe == null || alignes(b, neLe))
                .filter(b -> b.score() >= SCORE_MIN_NOM && !entete(b))
                .filter(b -> ecritEnMajuscules(b.texte()))
                .map(b -> new BlocTexte(enLettres(b.texte()), b.score(), b.x1(), b.y1(), b.x2(), b.y2()))
                .filter(b -> NOM_LATIN.matcher(LecteurRecto.latin(b.texte())).matches())
                .sorted(Comparator.comparingInt(BlocTexte::y1).thenComparingInt(BlocTexte::x1))
                .map(b -> LecteurRecto.latinNom(b.texte()))
                .filter(t -> t.replace(" ", "").length() >= 2)
                .toList();

        List<String> arabes = nomsArabes(blocs, limiteColonne, entetes.isEmpty() ? -1 : basEntete,
                hautDate == Integer.MAX_VALUE ? -1 : hautDate);
        log.debug("[diag paddle] blocs={}, bas en-tete={}, ligne naissance={}, noms={}, noms arabes={}, "
                + "cin trouvee={}", blocs.size(), basEntete,
                hautDate == Integer.MAX_VALUE ? -1 : hautDate, noms.size(), arabes.size(), cin != null);
        String[] latin = nomEtPrenom(noms);
        String[] arabe = nomEtPrenom(arabes);
        return new LectureRecto(cin, latin[0], latin[1], arabe[0], arabe[1]);
    }

    /** "Ne le", "Nee le", "Né le" (accents deja retires par {@link LecteurRecto#latin}). */
    private static final Pattern NE_LE = Pattern.compile("^NEE?\\s*LE\\b");

    /** Meme bord gauche, a une hauteur et demie de ligne pres. */
    static boolean alignes(BlocTexte b, BlocTexte repere) {
        int hauteur = Math.max(repere.y2() - repere.y1(), 1);
        return Math.abs(b.x1() - repere.x1()) <= 1.5 * hauteur;
    }

    /** Le bloc au format CIN le plus bas parmi {@code blocs}, ou null. */
    private static String cinDans(java.util.stream.Stream<BlocTexte> blocs, Function<String, String> lireCin) {
        return blocs.filter(b -> b.score() >= SCORE_MIN)
                .sorted(Comparator.comparingInt(BlocTexte::y1).reversed())
                .map(b -> lireCin.apply(b.texte()))
                .filter(t -> t != null)
                .findFirst().orElse(null);
    }

    /**
     * {nom, prenom} : sur toutes les CIN, ancien et nouveau modele, le PRENOM est la premiere ligne
     * et le NOM la ligne en dessous (en francais comme en arabe).
     */
    private static String[] nomEtPrenom(List<String> lignes) {
        String prenom = lignes.size() > 0 ? lignes.get(0) : null;
        String nom = lignes.size() > 1 ? lignes.get(1) : null;
        return new String[] { nom, prenom };
    }

    /**
     * Nom et prenom en arabe (colonne de droite), entre l'en-tete et la ligne de naissance.
     * L'en-tete arabe ("المملكة المغربية") ou francais ("ROYAUME DU MAROC") suffit : sur une capture
     * d'ecran ou une photo recadree, l'un des deux manque souvent. De meme pour la ligne de
     * naissance : arabe ("مزدادة بتاريخ") ou, a defaut, la date de naissance.
     * Il faut des blocs lus par le modele arabe : lus en lettres latines, la liste est vide.
     *
     * @param basEnteteLatin bas de l'en-tete francais, -1 s'il n'a pas ete lu
     * @param hautDateLatin  haut de la ligne de la date de naissance, -1 si elle n'a pas ete lue
     */
    static List<String> nomsArabes(List<BlocTexte> blocs, double limiteColonne, int basEnteteLatin,
            int hautDateLatin) {
        int basEntete = Math.max(basEnteteLatin, blocs.stream().filter(b -> ENTETE_ARABE.matcher(b.texte()).find())
                .mapToInt(BlocTexte::y2).max().orElse(-1));
        int hautNaissance = blocs.stream()
                .filter(b -> NAISSANCE_ARABE.matcher(b.texte()).find() && b.y1() > basEntete)
                .mapToInt(BlocTexte::y1).min().orElse(hautDateLatin > basEntete ? hautDateLatin : -1);
        if (basEntete < 0 || hautNaissance < 0) {
            return List.of();
        }
        return blocs.stream()
                .filter(b -> b.y1() > basEntete && b.y1() < hautNaissance && b.x2() > limiteColonne)
                .map(b -> b.texte().strip().replaceAll("\\s+", " "))
                .filter(t -> NOM_ARABE.matcher(t).matches() && t.replace(" ", "").length() >= 2)
                .toList();
    }

    /**
     * CIN lue telle quelle, sans corriger les confusions de lettres : 1 ou 2 lettres puis 3 a 8
     * chiffres (ex. U1234567, K01234567 sur les specimens).
     */
    static String cinExacte(String texte) {
        return cinExacte(texte, true);
    }

    /** @param iLuUn accepter "1975411" pour "I975411" (texte fiable seulement : sinon un nombre du decor passe) */
    private static String cinExacte(String texte, boolean iLuUn) {
        String t = LecteurRecto.latin(texte).replaceFirst("^N\\s*[°ºO.]\\s*", " ");
        String[] mots = java.util.Arrays.stream(t.split("[^A-Z0-9]+")).filter(m -> !m.isEmpty()).toArray(String[]::new);
        for (String mot : mots) {
            if (CIN_EXACTE.matcher(mot).matches()) {
                return mot;
            }
        }
        // la lettre I (une simple barre) est lue 1 : I975411 devient 1975411. Une CIN commence
        // toujours par une lettre ; 7 ou 8 chiffres (pas le CAN, 6 chiffres), seuls sur la ligne
        if (iLuUn && mots.length == 1 && I_LU_UN.matcher(mots[0]).matches()) {
            return "I" + mots[0].substring(1);
        }
        return null;
    }

    private static final Pattern I_LU_UN = Pattern.compile("^1\\d{6,7}$");

    // Une CIN lue telle quelle (jusqu'a 8 chiffres) est gardee ; sinon le modele a pu confondre
    // 0/O, 1/I, 8/B et 5/S : des lettres au debut, des chiffres apres.
    static String normaliserCin(String texte) {
        String exacte = cinExacte(texte, false);
        if (exacte != null) {
            return exacte;
        }
        String t = LecteurRecto.latin(texte).replaceAll("[^A-Z0-9]", "");
        // sans vraie lettre au debut, c'est une date ou un nombre
        if (t.length() < 2 || t.length() > 8 || !Character.isLetter(t.charAt(0)) && !Character.isLetter(t.charAt(1))) {
            return null;
        }
        int lettres = t.length() == 8 || !Character.isDigit(t.charAt(1)) ? 2 : 1;
        String cin = enLettres(t.substring(0, lettres)) + enChiffres(t.substring(lettres));
        return CIN.matcher(cin).matches() ? cin : null;
    }

    private static String enLettres(String s) {
        return s.replace('0', 'O').replace('1', 'I').replace('8', 'B').replace('5', 'S');
    }

    private static String enChiffres(String s) {
        return s.replace('O', '0').replace('D', '0').replace('I', '1').replace('L', '1')
                .replace('B', '8').replace('S', '5').replace('Z', '2');
    }

    // Les noms sont imprimes en majuscules ; une ligne en minuscules est un
    // libelle.
    private static boolean ecritEnMajuscules(String texte) {
        String lettres = texte.replaceAll("[^\\p{L}]", "");
        return lettres.length() >= 2 && lettres.equals(lettres.toUpperCase());
    }

    private static boolean entete(BlocTexte b) {
        return ENTETE.matcher(LecteurRecto.latin(b.texte())).find();
    }

    // Pour les logs : le type du bloc, jamais son contenu.
    private static String genre(String t) {
        if (t == null || t.isBlank())
            return "VIDE";
        if (ENTETE.matcher(LecteurRecto.latin(t)).find())
            return "ENTETE";
        if (DATE.matcher(t).find())
            return "DATE";
        if (normaliserCin(t) != null)
            return "CIN";
        if (NOM_LATIN.matcher(LecteurRecto.latin(t)).matches())
            return "MAJUSCULES" + t.length();
        return "AUTRE" + t.length();
    }
    
}