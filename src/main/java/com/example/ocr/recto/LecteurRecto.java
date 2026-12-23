package com.example.ocr.recto;

import java.awt.image.BufferedImage;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.engine.MoteurTexte;
import org.springframework.stereotype.Component;

/**
 * Lecteur de secours du RECTO avec Tesseract (utilise seulement si les modeles
 * PaddleOCR sont absents) :
 * prenom, nom et numero de CIN.
 *
 * <p>
 * La carte est isolee et redressee, puis les champs sont reperes par des ancres
 * de la mise en page
 * (en-tete, ligne de naissance, numero en bas a gauche) et chaque ligne est lue
 * seule, avec un vote.
 *
 * <p>
 * Diagnostic (niveau DEBUG) : positions et nombres uniquement, jamais de texte
 * lu.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LecteurRecto {

    static final String LATIN = "eng";
    private static final int W = ImagesRecto.LARGEUR;
    private static final int H = ImagesRecto.HAUTEUR;
    private static final Pattern FORMAT_CIN = Pattern.compile("^[A-Z]{1,2}[0-9]{1,6}$");
    private static final Pattern DATE = Pattern.compile("^\\d{2}[.,]\\d{2}[.,]\\d{4}$");
    /** "Ne le" / "Nee le" : meme bord gauche que le prenom et le nom. */
    private static final Pattern NE = Pattern.compile("^NEE?$");
    private static final List<String> ENTETE = List.of("ROYAUME", "MAROC", "CARTE", "DU");

    private final MoteurTexte moteur;

    public LectureRecto lire(BufferedImage photo) {
        BufferedImage carte = ImagesRecto.carte(photo);

        // 1. Mots disperses de toute la carte (agrandie x2) : ancres et numero de CIN
        List<MotLu> mots = moteur.lireMots(ImagesRecto.agrandir(carte, 2), LATIN).stream()
                .map(m -> new MotLu(m.texte(), m.x() / 2, m.y() / 2, m.largeur() / 2, m.hauteur() / 2))
                .toList();
        List<MotLu> motsEntete = mots.stream().filter(m -> ENTETE.contains(latin(m.texte()))).toList();
        List<MotLu> motsDate = mots.stream().filter(m -> DATE.matcher(m.texte()).matches()).toList();
        double basEntete = motsEntete.stream().mapToDouble(m -> m.y() + m.hauteur()).max().orElse(0.13 * H);
        double ligneNaissance = motsDate.stream().filter(m -> m.y() < 0.6 * H).mapToDouble(MotLu::y).min()
                .orElse(0.33 * H);
        String cin = mots.stream()
                .filter(m -> m.y() > 0.7 * H && m.x() < 0.6 * W)
                .sorted((a, b) -> Integer.compare(b.y(), a.y()))
                .map(m -> latin(m.texte()))
                .filter(t -> FORMAT_CIN.matcher(t).matches())
                .findFirst().orElse(null);
        log.debug("[diag recto] mots lus={}, ancres en-tete={}, dates={}, naissance y={}, cin trouvee={}",
                mots.size(), motsEntete.size(), motsDate.size(), (int) ligneNaissance, cin != null);

        // 2. Prenom puis nom : colonne a droite de la photo, entre l'en-tete et la
        // ligne de naissance
        int y0 = (int) basEntete + 4, y1 = (int) ligneNaissance - 2;
        if (y1 - y0 < 20) {
            return new LectureRecto(cin, null, null);
        }
        // bord gauche de "Ne(e) le" s'il est lu : la photo, plus ou moins large, reste hors de la zone
        double x0 = mots.stream().filter(m -> NE.matcher(latin(m.texte())).matches() && m.x() > 0.2 * W
                && Math.abs(m.y() - ligneNaissance) < 0.05 * H).mapToDouble(m -> m.x() - 0.01 * W).findFirst()
                .orElse(0.27 * W);
        BufferedImage zone = ImagesRecto.zone(carte, x0, y0, 0.72 * W, y1);
        List<String> lignes = new ArrayList<>();
        for (int[] l : ImagesRecto.lignes(zone)) {
            String t = voter(zone, l);
            if (t != null)
                lignes.add(t);
        }
        log.debug("[diag recto] zone noms y={}..{} : lignes lues={}", y0, y1, lignes.size());
        // une seule ligne : prenom, nom ou bout du decor, on ne peut pas savoir. Mieux vaut rien qu'un faux nom.
        if (lignes.size() < 2) {
            return new LectureRecto(cin, null, null);
        }
        return new LectureRecto(cin, lignes.get(1), lignes.get(0));
    }

    /** Lit une ligne a plusieurs echelles et garde la lecture la plus frequente. */
    private String voter(BufferedImage zone, int[] rangee) {
        int a = Math.max(0, rangee[0] - 6), b = Math.min(zone.getHeight(), rangee[1] + 6);
        BufferedImage ligne = ImagesRecto.etirer(zone.getSubimage(0, a, zone.getWidth(), b - a));
        Map<String, Integer> votes = new LinkedHashMap<>();
        for (double e : new double[] { 1, 1.25, 1.5 }) {
            String t = latinNom(moteur.lireLigne(ImagesRecto.agrandir(ligne, e), LATIN));
            if (t.replace(" ", "").length() >= 2) {
                votes.merge(t, 1, Integer::sum);
            }
        }
        return votes.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    static String latin(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "").toUpperCase().trim();
    }

    static String latinNom(String s) {
        return latin(s).replaceAll("[^A-Z' -]", " ").replaceAll("\\s+", " ").replaceAll("^[ '-]+|[ '-]+$", "");
    }
}