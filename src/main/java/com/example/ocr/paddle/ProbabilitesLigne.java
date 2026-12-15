package com.example.ocr.paddle;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ce que le modele arabe a "vu" sur une ligne : pour chaque position de la ligne, la probabilite de
 * chaque lettre. La lecture ordinaire ne garde que la lettre la plus probable a chaque position ;
 * ici on peut demander ce que coute un nom donne ({@link #ecart}) : si le modele hesitait entre
 * {@code ا} et {@code إ}, le nom {@code إيمان} coute presque rien, meme si la lecture a donne
 * {@code ايمان}. Un nom que l'image ne montre pas coute cher.
 */
public final class ProbabilitesLigne {

    /**
     * Une lettre bien lue hors du nom : penalite, en log-probabilite. Plus forte que l'ecart accepte
     * pour un nom : une ligne qui montre une lettre de plus (الحدادي) n'est pas un nom plus court (الحداد).
     */
    static final double LETTRE_HORS_NOM = 5.0;
    private static final double PLANCHER = 1e-8;

    private final double[][] log;
    private final double[] meilleur;
    private final int[] choisi;
    private final Map<String, Integer> indices = new HashMap<>();
    private final int espace;

    /**
     * @param sortie       sortie du modele : {@code pas} positions de {@code classes} probabilites
     * @param dictionnaire classe -> caractere (0 = blank, voir {@link Reconnaissance#dictionnaire})
     */
    public static ProbabilitesLigne de(float[] sortie, int pas, int classes, List<String> dictionnaire) {
        return new ProbabilitesLigne(sortie, pas, classes, dictionnaire);
    }

    private ProbabilitesLigne(float[] sortie, int pas, int classes, List<String> dictionnaire) {
        log = new double[pas][classes];
        meilleur = new double[pas];
        choisi = new int[pas];
        for (int t = 0; t < pas; t++) {
            meilleur[t] = Double.NEGATIVE_INFINITY;
            for (int c = 0; c < classes; c++) {
                double v = Math.log(Math.max(PLANCHER, sortie[t * classes + c]));
                log[t][c] = v;
                if (v > meilleur[t]) {
                    meilleur[t] = v;
                    choisi[t] = c;
                }
            }
        }
        for (int c = 1; c < Math.min(classes, dictionnaire.size()); c++) {
            indices.putIfAbsent(dictionnaire.get(c), c);
        }
        espace = indices.getOrDefault(" ", -1);
    }

    /**
     * Ce que coute le nom {@code nom} (ecrit dans l'ordre de lecture, de droite a gauche) par rapport
     * a la lecture ordinaire de la ligne : 0 si la lecture ordinaire est exactement ce nom, de plus en
     * plus negatif quand l'image montre autre chose (en log-probabilite : -0,7 = deux fois moins
     * probable). Les espaces entre les mots du nom sont facultatifs.
     *
     * @param autresMots true : la ligne peut contenir d'autres mots avant ou apres le nom (bande
     *                   relue a cote du nom francais) ; ils ne coutent rien. false : chaque lettre lue
     *                   hors du nom coute {@link #LETTRE_HORS_NOM}.
     * @return {@link Double#NEGATIVE_INFINITY} si une lettre du nom n'existe pas dans le modele
     */
    public double ecart(String nom, boolean autresMots) {
        // le modele lit de gauche a droite : le nom est cherche a l'envers
        String affiche = new StringBuilder(nom.strip()).reverse().toString();
        double avecEspaces = ecart(cibles(affiche, true), autresMots);
        double sansEspaces = ecart(cibles(affiche, false), autresMots);
        return Math.max(avecEspaces, sansEspaces);
    }

    private int[] cibles(String affiche, boolean espaces) {
        String s = espaces ? affiche.replaceAll("\\s+", " ") : affiche.replaceAll("\\s+", "");
        int[] res = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            String c = String.valueOf(s.charAt(i));
            Integer k = c.equals(" ") ? (espace < 0 ? null : espace) : indices.get(c);
            if (k == null) {
                return null;
            }
            res[i] = k;
        }
        return res;
    }

    /**
     * Meilleur alignement CTC (Viterbi) de la suite {@code cible}, avec du "hors nom" avant et apres :
     * une position hors nom prend la lettre la plus probable (comme la lecture ordinaire). Le resultat
     * est rapporte a la lecture ordinaire (somme des meilleures probabilites), donc toujours <= 0.
     */
    private double ecart(int[] cible, boolean autresMots) {
        int pas = log.length;
        if (cible == null || cible.length == 0 || pas == 0) {
            return Double.NEGATIVE_INFINITY;
        }
        double[] horsNom = new double[pas];
        double base = 0;
        for (int t = 0; t < pas; t++) {
            base += meilleur[t];
            boolean nouvelleLettre = choisi[t] != 0 && (t == 0 || choisi[t] != choisi[t - 1]);
            horsNom[t] = meilleur[t] - (nouvelleLettre && !autresMots ? LETTRE_HORS_NOM : 0);
        }
        int n = cible.length, etats = 2 * n + 1;
        double inf = Double.NEGATIVE_INFINITY;
        double[] a = new double[etats];
        java.util.Arrays.fill(a, inf);
        double avant = 0; // tout hors nom jusqu'ici
        double apres = inf; // nom fini, hors nom depuis
        for (int t = 0; t < pas; t++) {
            double[] b = new double[etats];
            java.util.Arrays.fill(b, inf);
            for (int s = 0; s < etats; s++) {
                int classe = s % 2 == 0 ? 0 : cible[s / 2];
                double m = a[s];
                if (s >= 1) {
                    m = Math.max(m, a[s - 1]);
                }
                if (s >= 2 && s % 2 == 1 && cible[s / 2] != cible[s / 2 - 1]) {
                    m = Math.max(m, a[s - 2]);
                }
                if (s <= 1) {
                    m = Math.max(m, avant); // le nom commence ici
                }
                b[s] = m == inf ? inf : m + log[t][classe];
            }
            double fini = Math.max(a[etats - 1], a[etats - 2]);
            apres = Math.max(apres, fini) + horsNom[t];
            avant += horsNom[t];
            a = b;
        }
        double score = Math.max(apres, Math.max(a[etats - 1], a[etats - 2]));
        return score - base;
    }

    /** Nombre de positions de la ligne (pour les tests). */
    int pas() {
        return log.length;
    }
}
