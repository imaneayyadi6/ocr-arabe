package com.example.ocr.recto;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;

/**
 * Listes de prenoms et de noms marocains courants ({@code noms-connus/*.txt}), pour corriger une
 * lecture arabe a une lettre pres : le modele arabe lit les lettres une par une et se trompe sur un
 * point ou une hamza ({@code سناع} pour {@code سناء}, {@code هذي} pour {@code هدى}, {@code يمان} pour
 * {@code إيمان}). Le nom en francais seul ne peut pas trancher (S = س ou ص, D = د ou ذ).
 * <p>
 * Regles, pour ne jamais inventer un nom :
 * <ul>
 *   <li>on part toujours de ce qui a ete lu sur l'image : sans lecture, pas de correction ;</li>
 *   <li>un nom lu qui est dans la liste n'est pas touche ;</li>
 *   <li>on ne remplace que par un nom de la liste tres proche de la lecture (une lettre pres, voir
 *       {@link #distance}), qui se prononce comme le nom en francais de la carte, et s'il est le
 *       seul aussi proche ;</li>
 *   <li>un nom rare absent de la liste reste tel que lu.</li>
 * </ul>
 */
@Slf4j
public final class NomsConnus {

    /** Aucune liste : rien n'est corrige. */
    public static final NomsConnus AUCUN = new NomsConnus(Set.of());

    /** Ecart maximal accepte entre la lecture et le nom de la liste (voir {@link #distance}). */
    static final double SEUIL = 1.0;

    private static final Pattern SIGNES = Pattern.compile("[\\u0640\\u064B-\\u065F\\u0670]");

    /** Memes lettres a la hamza, l'alif maqsura ou la ta marbuta pres : cout 0,25. */
    private static final List<String> ECRITURE = List.of("اأإآ", "يىئ", "هة", "وؤ", "ءأئؤ");
    /** Lettres qui ne different que par leurs points (ou que l'OCR confond) : cout 0,5. */
    private static final List<String> POINTS = List.of("بتثني", "جحخ", "دذ", "رز", "سش", "صض", "طظ", "عغ", "فق", "ءع");
    /** Lettres souvent sautees ou ajoutees par la lecture, et leur cout (sinon 1). */
    private static final Map<Character, Double> AJOUT = Map.of(' ', 0.25, 'ا', 0.5, 'أ', 0.5, 'إ', 0.5, 'ء', 0.5,
            'و', 0.75, 'ي', 0.75);

    private final Set<String> noms;

    NomsConnus(Set<String> noms) {
        this.noms = noms;
    }

    /** Les listes livrees avec le service. */
    public static NomsConnus charger() {
        Set<String> noms = new LinkedHashSet<>();
        for (String fichier : List.of("noms-connus/prenoms.txt", "noms-connus/noms.txt")) {
            try (InputStream in = NomsConnus.class.getClassLoader().getResourceAsStream(fichier)) {
                if (in == null) {
                    log.warn("Liste {} absente : ses noms ne servent plus a corriger les noms en arabe", fichier);
                    continue;
                }
                for (String ligne : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                    String n = propre(ligne);
                    if (!n.isEmpty() && !n.startsWith("#")) {
                        noms.add(n);
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Liste " + fichier + " illisible", e);
            }
        }
        return new NomsConnus(Set.copyOf(noms));
    }

    int taille() {
        return noms.size();
    }

    /**
     * Lettres persanes qui ressemblent aux arabes (ک ی) remplacees, signes et espaces en trop retires.
     */
    static String propre(String s) {
        return SIGNES.matcher(s == null ? "" : s).replaceAll("").replace('ک', 'ك').replace('ی', 'ي')
                .strip().replaceAll("\\s+", " ");
    }

    /**
     * Le nom de la liste que {@code lu} voulait dire, s'il est sur ; sinon null (et aussi si {@code lu}
     * est deja dans la liste : rien a corriger).
     */
    String corriger(String lu, String latin) {
        String l = propre(lu);
        if (l.isEmpty() || noms.contains(l)) {
            return null;
        }
        String meilleur = null;
        double dMeilleur = Double.MAX_VALUE;
        boolean egalite = false;
        for (String n : noms) {
            if (Math.abs(n.length() - l.length()) > 2) {
                continue;
            }
            double d = distance(l, n);
            if (d > SEUIL || d > dMeilleur || !Translitteration.correspond(n, latin)) {
                continue;
            }
            egalite = d == dMeilleur;
            if (d < dMeilleur) {
                meilleur = n;
                dMeilleur = d;
            }
        }
        return egalite ? null : meilleur;
    }

    /** Vrai si {@code nom} est dans la liste. */
    boolean contient(String nom) {
        return noms.contains(propre(nom));
    }

    /** Les noms de la liste qui se prononcent comme {@code latin} (IMANE : إيمان, ايمان...). */
    List<String> candidats(String latin) {
        List<String> res = new ArrayList<>();
        if (latin == null || latin.isBlank()) {
            return res;
        }
        for (String n : noms) {
            if (Translitteration.correspond(n, latin)) {
                res.add(n);
            }
        }
        return res;
    }

    /** Ce qui a ete lu, ou le nom de la liste qu'il voulait dire. */
    String retoucher(String lu, String latin) {
        String c = corriger(lu, latin);
        return c != null ? c : propre(lu);
    }

    /**
     * Ecart entre deux ecritures (Levenshtein pondere) : 0,25 pour une hamza, une alif maqsura ou une
     * ta marbuta ; 0,5 pour des lettres qui ne different que par leurs points ; 0,25 a 0,75 pour une
     * lettre souvent sautee (espace, alif, hamza, waw, ya) ; 1 pour tout le reste.
     */
    static double distance(String lu, String nom) {
        double[][] d = new double[lu.length() + 1][nom.length() + 1];
        for (int i = 1; i <= lu.length(); i++) {
            d[i][0] = d[i - 1][0] + retrait(lu.charAt(i - 1));
        }
        for (int j = 1; j <= nom.length(); j++) {
            d[0][j] = d[0][j - 1] + ajout(nom.charAt(j - 1));
        }
        for (int i = 1; i <= lu.length(); i++) {
            for (int j = 1; j <= nom.length(); j++) {
                d[i][j] = Math.min(d[i - 1][j - 1] + remplacement(lu.charAt(i - 1), nom.charAt(j - 1)),
                        Math.min(d[i - 1][j] + retrait(lu.charAt(i - 1)), d[i][j - 1] + ajout(nom.charAt(j - 1))));
            }
        }
        return d[lu.length()][nom.length()];
    }

    /** Lettre de la liste absente de la lecture (sautee par le modele). */
    private static double ajout(char c) {
        return AJOUT.getOrDefault(c, 1.0);
    }

    /**
     * Lettre lue qu'il faudrait enlever : jamais (sauf un espace). Une lettre bien visible n'est pas
     * effacee : sinon un nom rare juste ({@code أمنية}, {@code الخليفي}) deviendrait un nom courant
     * plus court ({@code منية}, {@code الخلفي}).
     */
    private static double retrait(char c) {
        return c == ' ' ? 0.25 : Double.POSITIVE_INFINITY;
    }

    private static double remplacement(char a, char b) {
        if (a == b) {
            return 0;
        }
        if (memeGroupe(ECRITURE, a, b)) {
            return 0.25;
        }
        return memeGroupe(POINTS, a, b) ? 0.5 : 1;
    }

    private static boolean memeGroupe(List<String> groupes, char a, char b) {
        for (String g : groupes) {
            if (g.indexOf(a) >= 0 && g.indexOf(b) >= 0) {
                return true;
            }
        }
        return false;
    }

    /** Pour les tests. */
    static NomsConnus de(String... noms) {
        List<String> l = new ArrayList<>();
        for (String n : noms) {
            l.add(propre(n));
        }
        return new NomsConnus(Set.copyOf(l));
    }
}
