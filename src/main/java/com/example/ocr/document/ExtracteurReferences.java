package com.example.ocr.document;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Trouve des references precises dans les lignes d'un document : telephone, e-mail, IBAN, RIB, ICE,
 * CIN, date, montant, ou la valeur ecrite a cote d'une etiquette donnee.
 */
public final class ExtracteurReferences {

    private static final Pattern MAROC = Pattern.compile("(?<![\\p{L}\\d+])(?:\\(?(?:\\+|00) ?212\\)?[ .-]?(?:\\(0\\)[ .-]?)?0?|0)"
            + "([5-8](?:[ .\\-/]?\\d){8})(?!\\d)");
    private static final Pattern ETRANGER = Pattern.compile("(?<![\\p{L}\\d])\\+(?!212)[1-9](?:[ .\\-()]{0,2}\\d){7,14}(?!\\d)");
    /** Excel enregistre souvent 0612345678 comme le nombre 612345678. */
    private static final Pattern SANS_ZERO = Pattern.compile("(?:^|(?<=\\t)) *([5-8]\\d{8}) *(?=\\t|$)");
    private static final Pattern EMAIL = Pattern.compile("(?<!\\w)\\w[\\w.+-]{0,63}@[\\p{L}\\d-]{1,63}(?:\\.[\\p{L}\\d-]{1,63}){0,4}\\.\\p{L}{2,18}(?![\\p{L}\\d])");
    private static final Pattern DEBUT_IBAN = Pattern.compile("(?<![\\p{L}\\d])[A-Z]{2}\\d{2}");
    private static final Pattern RIB = Pattern.compile("(?<!\\d)\\d(?: ?\\d){23}(?!\\d)");
    private static final Pattern ICE = Pattern.compile("(?<!\\d)\\d{15}(?!\\d)");
    private static final Pattern CIN = Pattern.compile("(?<![\\p{L}\\d])[A-Z]{1,2} ?\\d{5,6}(?![\\p{L}\\d])");
    private static final Pattern DATE = Pattern.compile("(?<![\\d/.-])(\\d{1,2})([/.-])(\\d{1,2})\\2(\\d{4})(?![\\d/-])");
    private static final Pattern DATE_ISO = Pattern.compile("(?<![\\d/.-])(\\d{4})-(\\d{2})-(\\d{2})(?![\\d/-])");
    private static final Pattern DATE_LETTRES = Pattern.compile("(?<!\\d)(\\d{1,2})(?:er)? (janvier|fevrier|mars|avril|mai|juin"
            + "|juillet|aout|septembre|octobre|novembre|decembre) (\\d{4})(?!\\d)");
    private static final List<String> MOIS = List.of("janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet",
            "aout", "septembre", "octobre", "novembre", "decembre");
    private static final Pattern MONTANT = Pattern.compile("(?<![\\p{L}\\d.,])(\\d{1,3}(?:[ .,]\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)"
            + " ?(DHS?|MAD|EUR|USD|€|\\$|dirhams?|euros?)(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE);

    /** Longueur de l'IBAN par pays : evite d'avaler le mot qui suit. */
    private static final Map<String, Integer> IBAN = Map.ofEntries(Map.entry("MA", 28), Map.entry("FR", 27),
            Map.entry("ES", 24), Map.entry("BE", 16), Map.entry("DE", 22), Map.entry("IT", 27), Map.entry("NL", 18),
            Map.entry("PT", 25), Map.entry("GB", 22), Map.entry("CH", 21), Map.entry("LU", 20), Map.entry("TN", 24),
            Map.entry("MR", 27), Map.entry("SN", 28), Map.entry("CI", 28), Map.entry("SA", 24), Map.entry("AE", 23));

    private static final Set<String> MOTS_CODE = Set.of("n", "no", "num", "numero", "ref", "reference", "code",
            "identifiant", "id", "matricule", "ice", "rc", "if", "cin", "cnie", "rib");
    private static final Set<String> NUMERO = Set.of("n", "no", "num", "numero");
    private static final Pattern PREMIER_CODE = Pattern.compile("^[\\p{L}\\d][\\p{L}\\d/_.\\-]*(?: \\d[\\d/.\\-]*)*");
    private static final Pattern SEPARATEUR = Pattern.compile("^[\\s:=.\\-–°º]*");
    /** Debut d'une autre etiquette sur la meme ligne : "123 Date : ...". */
    private static final Pattern ETIQUETTE_SUIVANTE = Pattern.compile("\\s+(?=[\\p{L}°.]{2,20} ?:(?!//))");

    private ExtracteurReferences() {
    }

    public static List<ReferenceTrouvee> extraire(ContenuDocument doc, Collection<TypeReference> types, Collection<String> champs) {
        List<ReferenceTrouvee> res = new ArrayList<>();
        List<LigneDocument> lignes = doc.lignes().stream()
                .map(l -> new LigneDocument(propre(l.texte()), l.source(), l.page())).toList();
        for (int i = 0; i < lignes.size(); i++) {
            extraireLigne(lignes.get(i), i == 0 ? "" : lignes.get(i - 1).texte(), doc.tableur(), types, res);
        }
        if (types.contains(TypeReference.CODE_BARRES)) {
            res.addAll(doc.codes());
        }
        for (String champ : champs) {
            res.addAll(champ(lignes, champ));
        }
        return sansDoublon(res);
    }

    private static void extraireLigne(LigneDocument l, String avant, boolean tableur, Collection<TypeReference> types,
            List<ReferenceTrouvee> res) {
        // les longs numeros d'abord, puis masques : un morceau de RIB ne doit pas devenir un telephone
        StringBuilder t = new StringBuilder(l.texte());
        iban(l, t, types, res);
        for (Matcher m = RIB.matcher(l.texte()); m.find();) {
            if (t.charAt(m.start()) == '\0') {
                continue;
            }
            String rib = m.group().replace(" ", "");
            boolean juste = modulo97(rib) == 0;
            if (juste || sansAccent(avant + " " + l.texte()).matches("(?s).*\\brib\\b.*")) {
                ajouter(res, types, TypeReference.RIB, rib, m.group(), l,
                        juste ? Fiabilite.VERIFIE : Fiabilite.CLE_INVALIDE);
            }
            masquer(t, m.start(), m.end());
        }
        String contexte = sansAccent(avant + " " + l.texte());
        for (Matcher m = ICE.matcher(t); m.find();) {
            if (m.group().startsWith("00") || contexte.matches("(?s).*\\bi\\.?c\\.?e\\b.*")) {
                ajouter(res, types, TypeReference.ICE, m.group(), m.group(), l, Fiabilite.A_CONFIRMER);
            }
        }
        for (Matcher m = MAROC.matcher(t); m.find();) {
            ajouter(res, types, TypeReference.TELEPHONE, "+212" + chiffres(m.group(1)), m.group(), l,
                    Fiabilite.A_CONFIRMER);
            if (m.end() == t.length() || t.charAt(m.end()) != '@') {
                // l'OCR colle parfois le telephone a l'e-mail qui suit ; 0612345678@exemple.ma reste entier
                masquer(t, m.start(), m.end());
            }
        }
        for (Matcher m = ETRANGER.matcher(t); m.find();) {
            ajouter(res, types, TypeReference.TELEPHONE, "+" + chiffres(m.group()), m.group(), l, Fiabilite.A_CONFIRMER);
        }
        if (tableur) {
            for (Matcher m = SANS_ZERO.matcher(t); m.find();) {
                ajouter(res, types, TypeReference.TELEPHONE, "+212" + m.group(1), m.group(1), l, Fiabilite.A_CONFIRMER);
            }
        }
        for (Matcher m = EMAIL.matcher(t); m.find();) {
            ajouter(res, types, TypeReference.EMAIL, m.group().toLowerCase(Locale.ROOT), m.group(), l,
                    Fiabilite.A_CONFIRMER);
        }
        // sans le mot CIN a cote, "AB123456" peut etre n'importe quelle reference
        if (contexte.matches("(?s).*\\b(cin|cnie|c\\.i\\.n|carte (d'identite|nationale))\\b.*")) {
            for (Matcher m = CIN.matcher(t); m.find();) {
                ajouter(res, types, TypeReference.CIN, m.group().replace(" ", ""), m.group(), l, Fiabilite.A_CONFIRMER);
            }
        }
        dates(l, t.toString(), types, res);
        for (Matcher m = MONTANT.matcher(t); m.find();) {
            ajouter(res, types, TypeReference.MONTANT, nombre(m.group(1)) + " " + devise(m.group(2)), m.group(), l,
                    Fiabilite.A_CONFIRMER);
        }
    }

    private static void iban(LigneDocument l, StringBuilder t, Collection<TypeReference> types,
            List<ReferenceTrouvee> res) {
        String s = l.texte();
        for (Matcher m = DEBUT_IBAN.matcher(s); m.find();) {
            int longueur = IBAN.getOrDefault(m.group().substring(0, 2), 0), fin = m.start();
            StringBuilder v = new StringBuilder();
            while (fin < s.length() && v.length() < longueur) {
                char c = s.charAt(fin);
                if (c >= '0' && c <= '9' || c >= 'A' && c <= 'Z') {
                    v.append(c);
                } else if (c != ' ' || s.charAt(fin - 1) == ' ') {
                    break;
                }
                fin++;
            }
            if (longueur == 0 || v.length() < longueur || fin < s.length() && Character.isLetterOrDigit(s.charAt(fin))) {
                continue;
            }
            StringBuilder nombre = new StringBuilder();
            (v.substring(4) + v.substring(0, 4)).chars().forEach(c -> nombre.append(Character.getNumericValue(c)));
            boolean juste = modulo97(nombre.toString()) == 1;
            if (juste || v.substring(4).chars().allMatch(Character::isDigit)) {
                ajouter(res, types, TypeReference.IBAN, v.toString(), s.substring(m.start(), fin), l,
                        juste ? Fiabilite.VERIFIE : Fiabilite.CLE_INVALIDE);
                masquer(t, m.start(), fin);
            }
        }
    }

    private static void dates(LigneDocument l, String t, Collection<TypeReference> types, List<ReferenceTrouvee> res) {
        for (Matcher m = DATE.matcher(t); m.find();) {
            date(res, types, l, m.group(), m.group(4), m.group(3), m.group(1));
        }
        for (Matcher m = DATE_ISO.matcher(t); m.find();) {
            date(res, types, l, m.group(), m.group(1), m.group(2), m.group(3));
        }
        for (Matcher m = DATE_LETTRES.matcher(sansAccent(t)); m.find();) {
            date(res, types, l, t.substring(m.start(), m.end()), m.group(3),
                    String.valueOf(MOIS.indexOf(m.group(2)) + 1), m.group(1));
        }
    }

    private static void date(List<ReferenceTrouvee> res, Collection<TypeReference> types, LigneDocument l, String lu,
            String annee, String mois, String jour) {
        try {
            LocalDate d = LocalDate.of(Integer.parseInt(annee), Integer.parseInt(mois), Integer.parseInt(jour));
            ajouter(res, types, TypeReference.DATE, d.toString(), lu, l, Fiabilite.A_CONFIRMER);
        } catch (DateTimeException e) {
            // 45/13/2026 : pas une date
        }
    }

    // ---- valeur a cote d'une etiquette

    private record Valeur(String texte, boolean sure, LigneDocument ligne) {
    }

    /** "N° facture : FA-12", "N° facture | FA-12" (tableau), ou la valeur sous l'etiquette. */
    private static List<ReferenceTrouvee> champ(List<LigneDocument> lignes, String champ) {
        List<String> mots = mots(champ);
        if (mots.isEmpty()) {
            return List.of();
        }
        Pattern etiquette = etiquette(mots);
        boolean code = mots.stream().anyMatch(MOTS_CODE::contains);
        List<Valeur> valeurs = new ArrayList<>();
        for (int i = 0; i < lignes.size(); i++) {
            LigneDocument l = lignes.get(i);
            String[] cellules = l.texte().split("\t");
            LigneDocument suivante = i + 1 < lignes.size() && Objects.equals(l.page(), lignes.get(i + 1).page())
                    && l.source() == lignes.get(i + 1).source() ? lignes.get(i + 1) : null;
            for (int c = 0; c < cellules.length; c++) {
                Matcher m = etiquette.matcher(sansAccent(cellules[c]));
                while (m.find()) {
                    Valeur v = valeur(l, cellules, c, m.end(), suivante, code);
                    if (v != null) {
                        valeurs.add(v);
                    }
                }
            }
        }
        // une etiquette suivie de ":" ou d'une case vaut mieux que le meme mot dans une phrase
        boolean sures = valeurs.stream().anyMatch(Valeur::sure);
        return valeurs.stream().filter(v -> v.sure() || !sures)
                .map(v -> new ReferenceTrouvee(TypeReference.CHAMP, champ.strip(), v.texte(), v.texte(),
                        v.ligne().page(), v.ligne().source(), Fiabilite.A_CONFIRMER))
                .toList();
    }

    private static Valeur valeur(LigneDocument l, String[] cellules, int c, int fin, LigneDocument suivante,
            boolean code) {
        String reste = cellules[c].substring(fin);
        Matcher sep = SEPARATEUR.matcher(reste);
        String separateur = sep.find() ? sep.group() : "";
        String apres = reste.substring(separateur.length()).strip();
        if (!apres.isEmpty()) {
            boolean deuxPoints = separateur.contains(":") || separateur.contains("=");
            String v = nettoyer(apres, code);
            return v == null ? null : new Valeur(v, deuxPoints || Character.isDigit(v.charAt(0)) || code, l);
        }
        String droite = c + 1 < cellules.length ? cellules[c + 1].strip() : "";
        String[] dessous = suivante == null ? new String[0] : suivante.texte().split("\t");
        // meme nombre de cases : tableau dont la 1re ligne porte les titres
        String bas = dessous.length == cellules.length ? dessous[c].strip()
                : c == cellules.length - 1 && dessous.length > 0 ? dessous[Math.min(c, dessous.length - 1)].strip() : "";
        boolean titres = dessous.length == cellules.length && cellules.length > 1 && !separateur.contains(":")
                && !chiffre(droite) && chiffre(bas);
        boolean prendreDroite = !droite.isEmpty() && !titres;
        String v = nettoyer(prendreDroite ? droite : bas, code);
        return v == null ? null : new Valeur(v, true, prendreDroite ? l : suivante);
    }

    /** Un numero s'arrete au premier mot sans chiffre ; un texte s'arrete a l'etiquette suivante. */
    private static String nettoyer(String v, boolean code) {
        if (code) {
            Matcher m = PREMIER_CODE.matcher(v);
            if (!m.find() || !chiffre(m.group())) {
                return null;
            }
            return m.group().replaceAll("[./\\-]+$", "");
        }
        Matcher m = ETIQUETTE_SUIVANTE.matcher(v);
        String r = (m.find() && m.start() > 0 ? v.substring(0, m.start()) : v).strip();
        return r.isEmpty() ? null : r;
    }

    private static List<String> mots(String champ) {
        List<String> mots = new ArrayList<>();
        for (Matcher m = Pattern.compile("[\\p{L}\\d]+").matcher(sansAccent(champ.replaceAll("[°º]", "o "))); m.find();) {
            mots.add(m.group());
        }
        return mots;
    }

    /** "N° facture" trouve aussi "Facture N°". */
    private static Pattern etiquette(List<String> mots) {
        String r = motif(mots);
        if (mots.size() > 1 && NUMERO.contains(mots.getFirst())) {
            List<String> inverse = new ArrayList<>(mots.subList(1, mots.size()));
            inverse.add(mots.getFirst());
            r = motif(inverse) + "|" + r;
        }
        return Pattern.compile(r);
    }

    // l'OCR colle parfois les mots (TotalTTC) : seule la fin de l'etiquette doit etre une fin de mot
    private static String motif(List<String> mots) {
        StringBuilder r = new StringBuilder("(?<![\\p{L}\\d])");
        for (int i = 0; i < mots.size(); i++) {
            String m = mots.get(i);
            r.append(i == 0 ? "" : "[\\s.:'’_\\-]*(?:(?:de|du|d|la|le|l)[\\s'’]+)?");
            boolean fin = i == mots.size() - 1;
            r.append(NUMERO.contains(m) ? fin ? "(?:numero\\b|num\\b|n ?[°º]|no\\b|n\\b)" : "(?:numero|num|n ?[°º]|no|n)"
                    : Pattern.quote(m) + (fin ? "(?![\\p{L}\\d])" : ""));
        }
        return r.toString();
    }

    // ---- outils

    private static void ajouter(List<ReferenceTrouvee> res, Collection<TypeReference> types, TypeReference type,
            String valeur, String lu, LigneDocument l, Fiabilite f) {
        if (types.contains(type)) {
            res.add(new ReferenceTrouvee(type, null, valeur, lu.strip(), l.page(), l.source(), f));
        }
    }

    // meme valeur sur la meme page : une seule fois, celle du texte du fichier plutot que celle de l'OCR
    private static List<ReferenceTrouvee> sansDoublon(List<ReferenceTrouvee> res) {
        Map<String, ReferenceTrouvee> uniques = new LinkedHashMap<>();
        for (ReferenceTrouvee r : res) {
            uniques.merge(r.type() + "|" + r.libelle() + "|" + r.valeur() + "|" + r.page(), r,
                    (a, b) -> a.source() == SourceTexte.TEXTE ? a : b);
        }
        return List.copyOf(uniques.values());
    }

    private static void masquer(StringBuilder t, int debut, int fin) {
        for (int i = debut; i < fin; i++) {
            t.setCharAt(i, '\0');
        }
    }

    /** Espaces insecables et signes invisibles ramenes a l'ordinaire ; les tabulations restent. */
    static String propre(String s) {
        return s.replaceAll("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF\\u00AD]", "")
                .replaceAll("[\\u2010-\\u2012\\u2212]", "-").replaceAll("[\\p{Zs}]+", " ")
                .replaceAll(" *\\t[ \\t]*", "\t").strip();
    }

    /** Minuscules sans accents, de meme longueur que l'original (les positions restent valables). */
    static String sansAccent(String s) {
        StringBuilder r = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            r.append(Character.toLowerCase(Normalizer.normalize(s.substring(i, i + 1), Normalizer.Form.NFD).charAt(0)));
        }
        return r.toString();
    }

    private static boolean chiffre(String s) {
        return s.chars().anyMatch(Character::isDigit);
    }

    private static String chiffres(String s) {
        return s.replaceAll("\\D", "");
    }

    private static int modulo97(String chiffres) {
        return new BigInteger(chiffres).mod(BigInteger.valueOf(97)).intValue();
    }

    /** 1 234,56 / 1.234,56 / 1,234.56 -> 1234.56 ; un seul signe suivi de 3 chiffres separe les milliers. */
    static String nombre(String s) {
        String n = s.replace(" ", "");
        int dernier = Math.max(n.lastIndexOf(','), n.lastIndexOf('.'));
        boolean decimales = dernier >= 0 && n.length() - dernier - 1 <= 2;
        String entier = (decimales ? n.substring(0, dernier) : n).replaceAll("[.,]", "");
        return new BigDecimal(decimales ? entier + "." + n.substring(dernier + 1) : entier).toPlainString();
    }

    private static String devise(String d) {
        return switch (d.toLowerCase(Locale.ROOT)) {
            case "€", "eur", "euro", "euros" -> "EUR";
            case "$", "usd" -> "USD";
            default -> "MAD";
        };
    }
}
