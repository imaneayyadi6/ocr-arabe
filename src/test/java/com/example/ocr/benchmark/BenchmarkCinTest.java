package com.example.ocr.benchmark;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import com.example.ocr.benchmark.CartesFictives.Personne;
import com.example.ocr.config.OcrProperties;
import com.example.ocr.dto.response.CinRectoResponse;
import com.example.ocr.engine.Tess4jEngine;
import com.example.ocr.paddle.ModelesPaddle;
import com.example.ocr.paddle.PaddleProperties;
import com.example.ocr.recto.LecteurNomsArabes;
import com.example.ocr.recto.LecteurRecto;
import com.example.ocr.recto.LecteurRectoPaddle;
import com.example.ocr.service.CinOcrServiceImpl;
import com.example.ocr.service.CinRectoServiceImpl;
import com.example.ocr.service.LectureCin;
import com.example.ocr.service.StatutLecture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mesure la precision et le temps de lecture sur des cartes fictives (nettes, grises et floues, photographiees
 * de travers), avec les vrais moteurs. Ignore pendant un build normal ; pour le lancer :
 *
 * <pre>mvn test -Dtest=BenchmarkCinTest -Dbenchmark=true</pre>
 *
 * Une seule partie : ajouter {@code -Dbenchmark.partie=recto} (ou {@code secours}, {@code verso}).
 * Resultats dans {@code target/benchmark} : {@code rapport.md} et {@code lectures.csv}.
 */
@EnabledIfSystemProperty(named = "benchmark", matches = "true")
class BenchmarkCinTest {

    private static final long BUDGET_MS = 6000;
    private static final Path SORTIE = Path.of("target", "benchmark");

    private final StringBuilder rapport = new StringBuilder();
    private final StringBuilder csv = new StringBuilder("moteur;face;version;champ;attendu;lu;resultat;ms\n");
    private final Set<String> liste = nomsConnus();

    /** Resultats d'un champ : exact, bon a un espace pres, vide, faux. */
    private static final class Compte {
        int exact, espace, vide, faux;

        void ajouter(String resultat) {
            switch (resultat) {
                case "exact" -> exact++;
                case "espace" -> espace++;
                case "vide" -> vide++;
                default -> faux++;
            }
        }

        String ligne(String nom) {
            int total = exact + espace + vide + faux;
            return "| %s | %d/%d | %d | %d | %d |%n".formatted(nom, exact, total, espace, vide, faux);
        }
    }

    private static final class Mesure {
        final Map<String, Compte> champs = new LinkedHashMap<>();
        final List<Long> durees = new ArrayList<>();
        final List<String> erreurs = new ArrayList<>();
    }

    @Test
    void mesurer() throws IOException {
        String tessdata = System.getenv().getOrDefault("OCR_TESSDATA", "C:/Program Files/Tesseract-OCR/tessdata");
        String modeles = System.getenv().getOrDefault("OCR_PADDLE_DOSSIER", "./models");
        OcrProperties proprietes = new OcrProperties(tessdata, "eng", BUDGET_MS);
        Tess4jEngine tesseract = new Tess4jEngine(proprietes);
        ModelesPaddle paddle = new ModelesPaddle(new PaddleProperties(modeles, 960));
        assertThat(paddle.disponible() && paddle.arabeDisponible()).as("modeles ONNX dans " + modeles).isTrue();

        CinRectoServiceImpl recto = recto(paddle, tesseract, proprietes);
        long t = System.nanoTime();
        recto.lire(png(CartesFictives.recto(CartesFictives.PERSONNES.get(0), 0)));
        long premiere = ms(t);

        rapport.append("# Benchmark CIN%n%nCartes fictives : %d personnes, 3 versions chacune. Processeurs : %d. Budget : %d ms.%n"
                .formatted(CartesFictives.PERSONNES.size(), Runtime.getRuntime().availableProcessors(), BUDGET_MS));
        rapport.append("Premiere lecture apres le demarrage (non comptee ensuite) : %d ms.%n%n".formatted(premiere));

        if (demandee("recto")) {
            ecrire("Recto, ONNX", mesurerRecto(recto, "onnx", true));
        }

        if (demandee("secours")) {
            // Tesseract en secours : dossier de modeles vide, comme si les modeles manquaient
            ModelesPaddle absents = new ModelesPaddle(new PaddleProperties(SORTIE.resolve("aucun-modele").toString(), 960));
            ecrire("Recto, secours Tesseract (sans arabe)", mesurerRecto(recto(absents, tesseract, proprietes), "tesseract", false));
        }

        if (demandee("verso")) {
            ecrire("Verso, MRZ avec Tesseract", mesurerVerso(new CinOcrServiceImpl(tesseract, proprietes)));
        }

        Files.createDirectories(SORTIE);
        Files.writeString(SORTIE.resolve("rapport.md"), rapport);
        // BOM : Excel affiche alors correctement l'arabe
        Files.writeString(SORTIE.resolve("lectures.csv"), "\uFEFF" + csv);
        System.out.println(rapport);
        assertThat(csv.toString().lines().count()).as("lectures faites").isGreaterThan(1);
    }

    private static boolean demandee(String partie) {
        String p = System.getProperty("benchmark.partie", "");
        return p.isEmpty() || p.equals(partie);
    }

    private static CinRectoServiceImpl recto(ModelesPaddle modeles, Tess4jEngine tesseract, OcrProperties proprietes) {
        return new CinRectoServiceImpl(new LecteurRecto(tesseract), new LecteurRectoPaddle(modeles),
                new LecteurNomsArabes(modeles), proprietes);
    }

    private Mesure mesurerRecto(CinRectoServiceImpl service, String moteur, boolean arabe) throws IOException {
        Mesure m = new Mesure();
        for (int i = 0; i < CartesFictives.PERSONNES.size(); i++) {
            Personne p = CartesFictives.PERSONNES.get(i);
            for (Map.Entry<String, BufferedImage> v : versions(CartesFictives.recto(p, i), i).entrySet()) {
                byte[] image = png(v.getValue());
                long t = System.nanoTime();
                CinRectoResponse r = service.lire(image);
                long duree = ms(t);
                m.durees.add(duree);
                String ou = moteur + ";recto;" + v.getKey();
                noter(m, ou, "CIN", p.cin(), r.cin(), duree);
                noter(m, ou, "Prénom", p.prenom(), r.prenom(), duree);
                noter(m, ou, "Nom", p.nom(), r.nom(), duree);
                if (arabe) {
                    noter(m, ou, "Prénom arabe" + groupe(p.prenomArabe()), p.prenomArabe(), r.prenomArabe(), duree);
                    noter(m, ou, "Nom arabe" + groupe(p.nomArabe()), p.nomArabe(), r.nomArabe(), duree);
                }
            }
        }
        return m;
    }

    private Mesure mesurerVerso(CinOcrServiceImpl service) throws IOException {
        Mesure m = new Mesure();
        int confirmees = 0, confirmeesFausses = 0;
        for (int i = 0; i < CartesFictives.PERSONNES.size(); i++) {
            Personne p = CartesFictives.PERSONNES.get(i);
            for (Map.Entry<String, BufferedImage> v : versions(CartesFictives.verso(p), i).entrySet()) {
                byte[] image = png(v.getValue());
                long t = System.nanoTime();
                LectureCin r = service.lire(image);
                long duree = ms(t);
                m.durees.add(duree);
                String ou = "tesseract;verso;" + v.getKey();
                noter(m, ou, "CIN", p.cin(), r.cin(), duree);
                noter(m, ou, "Prénom", p.prenom(), r.prenom(), duree);
                noter(m, ou, "Nom", p.nom(), r.nom(), duree);
                if (r.statut() == StatutLecture.CIN_CONFIRMEE) {
                    confirmees++;
                    if (!p.cin().equals(r.cin())) {
                        confirmeesFausses++;
                        m.erreurs.add("CIN confirmee a tort (%s) : attendu `%s`, lu `%s`".formatted(v.getKey(), p.cin(), r.cin()));
                    }
                }
            }
        }
        m.erreurs.add(0, "statut CIN_CONFIRMEE : %d/%d, dont CIN fausse : %d".formatted(confirmees, m.durees.size(),
                confirmeesFausses));
        return m;
    }

    private static Map<String, BufferedImage> versions(BufferedImage nette, int graine) {
        Map<String, BufferedImage> v = new LinkedHashMap<>();
        v.put("nette", nette);
        v.put("grise-floue", CartesFictives.griseFloue(nette));
        v.put("penchee", CartesFictives.penchee(nette, graine));
        return v;
    }

    private void noter(Mesure m, String ou, String champ, String attendu, String lu, long duree) {
        Function<String, String> serre = s -> s.replace(" ", "");
        String resultat = lu == null || lu.isBlank() ? "vide" : lu.equals(attendu) ? "exact"
                : serre.apply(lu).equals(serre.apply(attendu)) ? "espace" : "faux";
        m.champs.computeIfAbsent(champ, c -> new Compte()).ajouter(resultat);
        if (resultat.equals("faux")) {
            m.erreurs.add("%s, %s : attendu `%s`, lu `%s`".formatted(champ, ou.substring(ou.lastIndexOf(';') + 1),
                    attendu, lu));
        }
        csv.append(String.join(";", ou, champ, attendu, lu == null ? "" : lu, resultat, String.valueOf(duree))).append('\n');
    }

    private void ecrire(String titre, Mesure m) {
        rapport.append("## ").append(titre).append("%n%n| Champ | Exact | Espace en trop ou en moins | Vide | Faux |%n|---|---|---|---|---|%n".formatted());
        m.champs.forEach((nom, c) -> rapport.append(c.ligne(nom)));
        List<Long> d = m.durees.stream().sorted().toList();
        rapport.append("%nTemps par carte : moyenne %d ms, mediane %d ms, 95 %% sous %d ms, maximum %d ms.%n%n".formatted(
                (long) d.stream().mapToLong(Long::longValue).average().orElse(0), d.get(d.size() / 2),
                d.get((int) Math.ceil(d.size() * 0.95) - 1), d.get(d.size() - 1)));
        m.erreurs.forEach(e -> rapport.append("- ").append(e).append('\n'));
        rapport.append('\n');
    }

    private String groupe(String arabe) {
        return liste.contains(arabe) ? " (dans la liste)" : " (hors liste)";
    }

    private static Set<String> nomsConnus() {
        Set<String> noms = new HashSet<>();
        for (String f : List.of("prenoms.txt", "noms.txt")) {
            try (InputStream in = BenchmarkCinTest.class.getResourceAsStream("/noms-connus/" + f)) {
                Stream.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")).map(String::strip)
                        .forEach(noms::add);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        return noms;
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static long ms(long debut) {
        return (System.nanoTime() - debut) / 1_000_000L;
    }
}
