package com.example.ocr.recto;

import java.awt.image.BufferedImage;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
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
    private static final double SCORE_MIN = 0.5;
    private static final double NETTETE_MIN = 15;
    private static final double SCORE_MIN_NOM = 0.7;
    private static final double COLONNE_DROITE = 0.6;

    private final ModelesPaddle modeles;

    public LecteurRectoPaddle(ModelesPaddle modeles) {
        this.modeles = modeles;
    }

    public boolean disponible() {
        return modeles.disponible();
    }

    public LectureRecto lire(BufferedImage photo) {
        LectureRecto r = lire(photo, UnaryOperator.identity());
        // Photo trop floue : aucune retouche ne fera apparaitre les lettres, on repond tout de suite.
        if (!complet(r) && modeles.nettete(photo) < NETTETE_MIN) {
            return r;
        }
        // Champ manquant : on relit avec le contraste remonte, puis avec les lettres accentuees.
        // Chaque champ deja trouve est garde ; le nom et le prenom viennent toujours de la meme lecture.
        for (UnaryOperator<BufferedImage> retouche : List.of(ModelesPaddle.CONTRASTE, ModelesPaddle.CONTRASTE_ET_NETTETE)) {
            if (complet(r)) {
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
        if (blocs.isEmpty()) {
            return new LectureRecto(null, null, null);
        }
        int gauche = blocs.stream().mapToInt(BlocTexte::x1).min().orElse(0);
        int droite = blocs.stream().mapToInt(BlocTexte::x2).max().orElse(1);
        int haut = blocs.stream().mapToInt(BlocTexte::y1).min().orElse(0);
        double limiteColonne = gauche + COLONNE_DROITE * (droite - gauche);

        int basEntete = blocs.stream().filter(LecteurRectoPaddle::entete).mapToInt(BlocTexte::y2).max()
                .orElse(haut - 1);
        int hautDate = blocs.stream()
                .filter(b -> DATE.matcher(b.texte()).find() && b.y1() > basEntete)
                .mapToInt(BlocTexte::y1).min().orElse(Integer.MAX_VALUE);

        String cin = blocs.stream()
                .filter(b -> b.x1() < limiteColonne && b.score() >= SCORE_MIN)
                .sorted(Comparator.comparingInt(BlocTexte::y1).reversed())
                .map(b -> normaliserCin(b.texte()))
                .filter(t -> t != null)
                .findFirst().orElse(null);

        // Sans en-tete ni date de naissance, on ne sait pas ou sont les noms : mieux vaut rien qu'un faux nom.
        boolean repereTrouve = blocs.stream().anyMatch(LecteurRectoPaddle::entete) && hautDate != Integer.MAX_VALUE;
        List<String> noms = !repereTrouve ? List.of() : blocs.stream()
                .filter(b -> b.y1() > basEntete && b.y1() < hautDate && b.x1() < limiteColonne)
                .filter(b -> b.score() >= SCORE_MIN_NOM && !entete(b))
                .filter(b -> ecritEnMajuscules(b.texte()))
                .map(b -> new BlocTexte(enLettres(b.texte()), b.score(), b.x1(), b.y1(), b.x2(), b.y2()))
                .filter(b -> NOM_LATIN.matcher(LecteurRecto.latin(b.texte())).matches())
                .sorted(Comparator.comparingInt(BlocTexte::y1).thenComparingInt(BlocTexte::x1))
                .map(b -> LecteurRecto.latinNom(b.texte()))
                .filter(t -> t.replace(" ", "").length() >= 2)
                .toList();

        log.debug("[diag paddle] blocs={}, bas en-tete={}, ligne naissance={}, noms={}, cin trouvee={}",
                blocs.size(), basEntete, hautDate == Integer.MAX_VALUE ? -1 : hautDate, noms.size(), cin != null);
        return new LectureRecto(cin, noms.size() > 1 ? noms.get(1) : null, noms.size() > 0 ? noms.get(0) : null);
    }

    // Le modele confond parfois 0/O, 1/I, 8/B et 5/S : des lettres au debut, des
    // chiffres apres.
    static String normaliserCin(String texte) {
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