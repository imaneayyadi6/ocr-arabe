package com.example.ocr.recto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Verifie qu'un nom ecrit en arabe et le meme nom ecrit en lettres latines sur la carte (a la
 * francaise, comme a l'etat civil marocain) sont bien le meme nom, lettre par lettre.
 *
 * <p>Chaque lettre arabe doit correspondre, dans l'ordre, a l'une de ses transcriptions francaises :
 * خ = KH (pas K), ش = CH ou SH, ك = K, C ou G, ي = I, Y ou E, و = OU, O ou U... Les voyelles
 * courtes, ecrites en francais mais pas en arabe, peuvent etre sautees. Le ع et la hamza peuvent
 * correspondre a une voyelle ou a rien ; la ta marbuta (ة) s'ecrit toujours (A, E ou T). L'article ال s'ecrit EL, E (devant une
 * lettre "solaire" : EZZAHRA) ou pas du tout (OUAZZANI = الوزاني). Les lettres doublees
 * (MOHAMMED, ALLAH) comptent une fois.
 *
 * <p>Sert a refuser une lecture arabe fausse : lettre confondue (كديجة pour KHADIJA), lettre en trop
 * ou manquante (ابوب pour AYOUB), mot coupe (يلي pour LAILA).
 */
final class Translitteration {

    private Translitteration() {
    }

    private static final Set<String> VOYELLES = Set.of("A", "E", "I", "O", "U");
    /** Ce que le francais peut ecrire sans lettre arabe en face : voyelles courtes, Y, OU. */
    private static final Set<String> SAUTABLES = Set.of("A", "E", "I", "O", "U", "Y", "OU");
    private static final Set<String> TOUTE_VOYELLE = Set.of("A", "E", "I", "O", "U", "Y");

    /** Lettre arabe -> transcriptions francaises possibles. */
    private static final Map<Character, Set<String>> LETTRES = Map.ofEntries(
            Map.entry('ب', Set.of("B", "P")), Map.entry('ت', Set.of("T")), Map.entry('ث', Set.of("T", "TH")),
            Map.entry('ج', Set.of("J", "G", "DJ")), Map.entry('ح', Set.of("H")), Map.entry('خ', Set.of("KH")),
            Map.entry('د', Set.of("D")), Map.entry('ذ', Set.of("D", "DH")), Map.entry('ر', Set.of("R")),
            Map.entry('ز', Set.of("Z")), Map.entry('س', Set.of("S", "C")), Map.entry('ش', Set.of("CH", "SH")),
            Map.entry('ص', Set.of("S", "C")), Map.entry('ض', Set.of("D", "DH")), Map.entry('ط', Set.of("T")),
            Map.entry('ظ', Set.of("D", "DH", "Z")), Map.entry('غ', Set.of("GH", "G")), Map.entry('ف', Set.of("F", "PH")),
            Map.entry('ق', Set.of("K", "Q", "G")), Map.entry('ك', Set.of("K", "C", "G")), Map.entry('ڭ', Set.of("G")),
            Map.entry('گ', Set.of("G")), Map.entry('ل', Set.of("L")), Map.entry('م', Set.of("M")),
            Map.entry('ن', Set.of("N")), Map.entry('ه', Set.of("H")), Map.entry('و', Set.of("OU", "O", "U", "W")),
            Map.entry('ي', Set.of("I", "Y", "E")),
            // أسامة = OUSSAMA, أميمة = OUMAIMA : l'alif (hamza) s'ecrit aussi OU
            Map.entry('ا', Set.of("A", "E", "I", "O", "U", "Y", "OU")),
            // ta marbuta : toujours ecrite en francais, A ou E (FATIMA), T (NAJAT, HAYAT). Jamais rien :
            // sinon NASSIM serait aussi نسيمة et HAKIMI حكيمة
            Map.entry('ة', Set.of("A", "E", "T")));
    /** Lettres qui peuvent ne pas s'ecrire en francais : ع, hamza, alif maqsura. */
    private static final Map<Character, Set<String>> FACULTATIVES = Map.of(
            'ع', TOUTE_VOYELLE, 'ء', TOUTE_VOYELLE, 'ئ', TOUTE_VOYELLE, 'ؤ', TOUTE_VOYELLE,
            'ى', Set.of("A", "I", "Y"));
    /** Lettres "solaires" : apres l'article ال le L ne s'entend pas (الزهراء = EZZAHRA). */
    private static final String SOLAIRES = "تثدذرزسشصضطظنل";
    private static final Pattern NON_SIGNIFICATIF = Pattern.compile("[\\u0640\\u064B-\\u065F\\u0670]");

    /** Une lettre arabe : ses transcriptions possibles ; facultative si elle peut ne pas s'ecrire. */
    private record Unite(char lettre, Set<String> sons, boolean facultative) {
    }

    /** Vrai si le nom arabe se transcrit en le nom latin. */
    static boolean correspond(String arabe, String latin) {
        if (arabe == null || latin == null) {
            return false;
        }
        List<String> sons = sonsLatins(latin);
        if (sons.isEmpty()) {
            return false;
        }
        for (List<Unite> lecture : lectures(arabe)) {
            if (!lecture.isEmpty() && aligne(lecture, sons)) {
                return true;
            }
        }
        return false;
    }

    /** Alignement lettre a lettre (programmation dynamique). */
    private static boolean aligne(List<Unite> ar, List<String> la) {
        int n = ar.size(), m = la.size();
        boolean[][] ok = new boolean[n + 1][m + 1];
        ok[n][m] = true;
        for (int i = n; i >= 0; i--) {
            for (int j = m; j >= 0; j--) {
                if (i == n && j == m) {
                    continue;
                }
                boolean r = j < m && SAUTABLES.contains(la.get(j)) && ok[i][j + 1];
                if (!r && i < n) {
                    Unite u = ar.get(i);
                    r = (u.facultative() && ok[i + 1][j]) || (j < m && u.sons().contains(la.get(j)) && ok[i + 1][j + 1]);
                }
                ok[i][j] = r;
            }
        }
        return ok[0][0];
    }

    /** Les lectures possibles du nom arabe : l'article ال de chaque mot ecrit EL, E ou pas du tout. */
    private static List<List<Unite>> lectures(String arabe) {
        String a = NON_SIGNIFICATIF.matcher(arabe).replaceAll("")
                .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ک', 'ك').replace('ی', 'ي');
        List<List<Unite>> res = new ArrayList<>();
        res.add(new ArrayList<>());
        for (String mot : a.strip().split("\\s+")) {
            List<String> variantes = new ArrayList<>();
            variantes.add(mot);
            if (mot.length() > 2 && mot.startsWith("ال")) {
                variantes.add("ا" + mot.substring(2)); // EZZAHRA : le L s'efface devant une solaire
                variantes.add(mot.substring(2)); // OUAZZANI, FILALI : article non ecrit en francais
                if (SOLAIRES.indexOf(mot.charAt(2)) < 0) {
                    variantes.remove(1); // devant une lettre lunaire, le L s'entend toujours
                }
                variantes.add("ل" + mot.substring(2)); // LAMRANI, LAAROUSSI, LYOUSSI : article ecrit L seul
            }
            List<List<Unite>> suite = new ArrayList<>();
            for (List<Unite> debut : res) {
                for (String v : variantes) {
                    List<Unite> l = new ArrayList<>(debut);
                    l.addAll(unites(v));
                    suite.add(l);
                }
            }
            res = suite;
        }
        return res;
    }

    private static List<Unite> unites(String mot) {
        List<Unite> res = new ArrayList<>();
        for (int i = 0; i < mot.length(); i++) {
            char c = mot.charAt(i);
            Unite u;
            if (FACULTATIVES.containsKey(c)) {
                u = new Unite(c, FACULTATIVES.get(c), true);
            } else if (c == 'ا' && i == 0 && mot.length() > 1) {
                // إيمان = IMANE, أوحدو = OUHADDOU : une seule voyelle pour "إي" / "أو" ;
                // إدريس = DRISS, إبراهيم = BRAHIM : la voyelle du debut ne s'ecrit pas toujours
                u = new Unite(c, LETTRES.get('ا'), true);
            } else if (c == 'ي' && i == mot.length() - 1) {
                // en fin de mot, ي et ى se confondent souvent (سلمي pour سلمى)
                u = new Unite(c, Set.of("I", "Y", "E", "A"), false);
            } else if (LETTRES.containsKey(c)) {
                u = new Unite(c, LETTRES.get(c), false);
            } else {
                continue;
            }
            // lettre doublee (chadda non ecrite, ou الله) : une seule fois, comme en francais
            if (!res.isEmpty() && res.getLast().lettre() == c && !VOYELLE_ARABE.contains(c)) {
                continue;
            }
            res.add(u);
        }
        return res;
    }

    private static final Set<Character> VOYELLE_ARABE = Set.of('ا', 'و', 'ي');

    /** Le nom latin en sons : KH, GH, CH, SH, TH, DH, DJ, OU et PH (MUSTAPHA) comptent pour un ; lettres doublees une fois. */
    static List<String> sonsLatins(String latin) {
        String l = LecteurRecto.latin(latin).toUpperCase().replaceAll("[^A-Z]", "");
        List<String> res = new ArrayList<>();
        for (int i = 0; i < l.length();) {
            String deux = i + 2 <= l.length() ? l.substring(i, i + 2) : "";
            String son = switch (deux) {
                case "KH", "GH", "CH", "SH", "TH", "DH", "DJ", "OU", "PH" -> deux;
                default -> l.substring(i, i + 1);
            };
            i += son.length();
            if (!res.isEmpty() && res.getLast().equals(son) && !VOYELLES.contains(son)) {
                continue;
            }
            res.add(son);
        }
        return res;
    }
}
