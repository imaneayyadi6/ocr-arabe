package com.example.ocr.mrz;

/**
 * Fabrique de MRZ fictives pour les tests : chiffres de controle calcules selon
 * ICAO 9303.
 * Aucune vraie CIN n'est utilisee dans les tests.
 */
public final class MrzFictive {

    private MrzFictive() {
    }

    /**
     * Les 3 lignes MRZ (separees par un retour a la ligne) d'une CNIE fictive
     * valide.
     */
    public static String mrz(String cin, String nom, String prenom) {
        String doc = "Z12345678";
        String naissance = "900115";
        String expiration = "320620";
        String l1 = completer("IDMAR" + doc + MrzParser.chiffreDeControle(doc) + cin);
        String debutL2 = naissance + MrzParser.chiffreDeControle(naissance) + "M"
                + expiration + MrzParser.chiffreDeControle(expiration) + "MAR" + "<".repeat(11);
        String composite = l1.substring(5, 30) + debutL2.substring(0, 7) + debutL2.substring(8, 15)
                + debutL2.substring(18, 29);
        String l2 = debutL2 + MrzParser.chiffreDeControle(composite);
        String l3 = completer(nom.replace(' ', '<') + "<<" + prenom.replace(' ', '<'));
        return l1 + "\n" + l2 + "\n" + l3;
    }

    private static String completer(String s) {
        return (s + "<".repeat(30)).substring(0, 30);
    }
}