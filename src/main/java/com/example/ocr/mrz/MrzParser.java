package com.example.ocr.mrz;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Analyse le texte OCR de la MRZ d'une CNIE marocaine (format TD1 : 3 lignes de
 * 30 caracteres).
 *
 * <pre>
 * Ligne 1 : IDMAR + numero de document (9) + controle (1) + donnees optionnelles (15, contient la CIN)
 * Ligne 2 : naissance AAMMJJ + controle, sexe, expiration AAMMJJ + controle, nationalite,
 *           donnees optionnelles, controle global (position 30)
 * Ligne 3 : NOM&lt;&lt;PRENOM
 * </pre>
 *
 * Les chiffres de controle suivent la norme ICAO 9303 (ponderation 7-3-1,
 * modulo 10).
 * Classe sans etat : aucune donnee n'est conservee ni journalisee.
 */
public final class MrzParser {

    static final int LONGUEUR_LIGNE = 30;
    private static final int LONGUEUR_MIN_CANDIDATE = 15;
    private static final Pattern FORMAT_CIN = Pattern.compile("^[A-Z]{1,2}[0-9]{1,6}$");
    private static final int[] POIDS = { 7, 3, 1 };
    private static final Pattern JETON_REMPLISSAGE = Pattern.compile("(?<=<)[KSC]+(?=<|$)");

    /**
     * Confusions OCR frequentes dans le prefixe alphabetique de la CIN (chiffre lu
     * -> lettre).
     */
    private static final char[][] CHIFFRE_VERS_LETTRE = {
            { '6', 'G' }, { '8', 'B' }, { '5', 'S' }, { '0', 'O' }, { '0', 'D' },
            { '1', 'I' }, { '2', 'Z' }, { '4', 'A' }, { '7', 'T' }
    };

    private MrzParser() {
    }

    public static MrzResult parse(String texteOcr) {
        List<String> lignes = extraireLignes(texteOcr == null ? "" : texteOcr);
        if (lignes.size() < 3) {
            return MrzResult.introuvable();
        }
        String l1 = lignes.get(0);
        String l2 = lignes.get(1);
        String l3 = lignes.get(2);

        boolean documentOk = controle(l1.substring(5, 14), l1.charAt(14));
        boolean naissanceOk = controle(enChiffres(l2.substring(0, 6)), l2.charAt(6));
        boolean expirationOk = controle(enChiffres(l2.substring(8, 14)), l2.charAt(14));

        String cin = null;
        boolean globalOk = false;
        for (String variante : variantesLigne1(l1)) {
            String candidate = extraireCin(variante.substring(15, 30));
            if (controleGlobal(variante, l2) && candidate != null) {
                cin = candidate;
                globalOk = true;
                break;
            }
            if (cin == null) {
                cin = candidate;
            }
        }

        String[] parties = retirerJetonsDeRemplissage(l3).split("<<", 2);
        String nom = nettoyerNom(parties[0]);
        String prenom = parties.length > 1 ? nettoyerNom(parties[1]) : null;

        List<AlerteMrz> alertes = new ArrayList<>();
        if (!documentOk)
            alertes.add(AlerteMrz.CONTROLE_DOCUMENT);
        if (!naissanceOk)
            alertes.add(AlerteMrz.CONTROLE_NAISSANCE);
        if (!expirationOk)
            alertes.add(AlerteMrz.CONTROLE_EXPIRATION);
        if (!globalOk)
            alertes.add(AlerteMrz.CONTROLE_GLOBAL);
        if (cin == null)
            alertes.add(AlerteMrz.CIN_NON_LUE);
        if (nom == null)
            alertes.add(AlerteMrz.NOM_NON_LU);
        if (prenom == null)
            alertes.add(AlerteMrz.PRENOM_NON_LU);

        boolean controlesOk = documentOk && naissanceOk && expirationOk && globalOk;
        return new MrzResult(cin, nom, prenom, true, controlesOk, alertes);
    }

    /**
     * Garde les 3 dernieres lignes qui ressemblent a de la MRZ, normalisees sur 30
     * caracteres.
     */
    static List<String> extraireLignes(String texte) {
        List<String> candidates = new ArrayList<>();
        for (String brute : texte.split("\\R")) {
            String l = brute.toUpperCase()
                    .replace(" ", "")
                    .replace("\u00AB", "<<").replace("\u2039", "<")
                    .replace("(", "<").replace("[", "<")
                    .replaceAll("[^A-Z0-9<]", "");
            if (l.length() >= LONGUEUR_MIN_CANDIDATE && l.contains("<")) {
                candidates.add(l);
            }
        }
        List<String> lignes = new ArrayList<>();
        int debut = Math.max(0, candidates.size() - 3);
        for (int i = debut; i < candidates.size(); i++) {
            String l = candidates.get(i);
            if (l.length() > LONGUEUR_LIGNE) {
                l = l.substring(0, LONGUEUR_LIGNE);
            }
            boolean ligne2 = i - debut == 1;
            if (ligne2 && l.length() < LONGUEUR_LIGNE && Character.isDigit(l.charAt(l.length() - 1))) {
                // Le controle global a ete lu mais des "<" manquent avant lui : on le replace
                // en position 30.
                char controle = l.charAt(l.length() - 1);
                l = completer(l.substring(0, l.length() - 1), LONGUEUR_LIGNE - 1) + controle;
            }
            lignes.add(completer(l, LONGUEUR_LIGNE));
        }
        if (lignes.size() == 3 && lignes.get(0).startsWith("1")) {
            lignes.set(0, "I" + lignes.get(0).substring(1));
        }
        return lignes;
    }

    /**
     * Variantes de la ligne 1 ou les 2 premiers caracteres de la CIN (prefixe
     * alphabetique),
     * lus comme des chiffres, sont remplaces par les lettres probables.
     * Le controle global permet ensuite de retenir la bonne variante.
     */
    static List<String> variantesLigne1(String l1) {
        List<String> premiers = remplacements(l1.charAt(15));
        List<String> seconds = remplacements(l1.charAt(16));
        List<String> variantes = new ArrayList<>();
        for (String p : premiers) {
            for (String s : seconds) {
                variantes.add(l1.substring(0, 15) + p + s + l1.substring(17));
            }
        }
        return variantes;
    }

    /**
     * Le caractere lu, suivi des lettres qu'il peut representer s'il s'agit d'un
     * chiffre ambigu.
     */
    private static List<String> remplacements(char lu) {
        List<String> options = new ArrayList<>();
        options.add(String.valueOf(lu));
        for (char[] m : CHIFFRE_VERS_LETTRE) {
            if (m[0] == lu) {
                options.add(String.valueOf(m[1]));
            }
        }
        return options;
    }

    static boolean controleGlobal(String l1, String l2) {
        String composite = l1.substring(5, 30) + l2.substring(0, 7) + l2.substring(8, 15) + l2.substring(18, 29);
        return controle(composite, l2.charAt(29));
    }

    /**
     * Premier segment de la zone optionnelle au format CIN (1 ou 2 lettres puis 1 a
     * 6 chiffres).
     */
    static String extraireCin(String zone) {
        for (String segment : zone.split("<+")) {
            if (segment.isEmpty())
                continue;
            String reparee = reparerPartieNumerique(segment);
            if (FORMAT_CIN.matcher(reparee).matches()) {
                return reparee;
            }
        }
        return null;
    }

    /**
     * Conserve le prefixe alphabetique (2 lettres max) et corrige les lettres lues
     * a la place de chiffres.
     */
    static String reparerPartieNumerique(String segment) {
        int i = 0;
        while (i < segment.length() && i < 2 && Character.isLetter(segment.charAt(i))) {
            i++;
        }
        return segment.substring(0, i) + enChiffres(segment.substring(i));
    }

    static String enChiffres(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            b.append(switch (c) {
                case 'O', 'Q', 'D' -> '0';
                case 'I', 'L' -> '1';
                case 'Z' -> '2';
                case 'S' -> '5';
                case 'G' -> '6';
                case 'B' -> '8';
                default -> c;
            });
        }
        return b.toString();
    }

    /**
     * Le remplissage "<" est parfois lu comme une lettre isolee (K, S, C) entre
     * deux "<".
     * Un morceau fait seulement de ces lettres, entre deux "<", n'est pas un nom :
     * on le remet en "<".
     */
    static String retirerJetonsDeRemplissage(String ligne) {
        StringBuilder b = new StringBuilder(ligne);
        Matcher m = JETON_REMPLISSAGE.matcher(ligne);
        while (m.find()) {
            for (int i = m.start(); i < m.end(); i++) {
                b.setCharAt(i, '<');
            }
        }
        return b.toString();
    }

    static String nettoyerNom(String brut) {
        String nom = retirerRemplissageLuK(brut.replaceAll("[0-9]", ""))
                .replaceAll("<+", " ").trim();
        return nom.isEmpty() ? null : nom;
    }

    /**
     * En fin de ligne 3, le remplissage "<<<<" est souvent lu "KKKK" par l'OCR.
     * On retire la fin de ligne faite uniquement de "<" et de "K" quand elle
     * contient
     * au moins deux "K". Un "K" colle au mot qui precede (MALIK, TARIK) est
     * conserve.
     */
    static String retirerRemplissageLuK(String s) {
        int debut = s.length();
        while (debut > 0 && (s.charAt(debut - 1) == '<' || s.charAt(debut - 1) == 'K')) {
            debut--;
        }
        String queue = s.substring(debut);
        if (queue.chars().filter(c -> c == 'K').count() < 2) {
            return s;
        }
        boolean kFinalDuMot = debut > 0 && queue.startsWith("K");
        return s.substring(0, kFinalDuMot ? debut + 1 : debut);
    }

    static int chiffreDeControle(String donnees) {
        int total = 0;
        for (int i = 0; i < donnees.length(); i++) {
            char c = donnees.charAt(i);
            int valeur = Character.isDigit(c) ? c - '0' : Character.isLetter(c) ? c - 'A' + 10 : 0;
            total += valeur * POIDS[i % 3];
        }
        return total % 10;
    }

    static boolean controle(String donnees, char attendu) {
        char c = enChiffres(String.valueOf(attendu)).charAt(0);
        if (c == '<')
            c = '0';
        return Character.isDigit(c) && chiffreDeControle(donnees) == c - '0';
    }

    private static String completer(String s, int longueur) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < longueur) {
            b.append('<');
        }
        return b.toString();
    }
}