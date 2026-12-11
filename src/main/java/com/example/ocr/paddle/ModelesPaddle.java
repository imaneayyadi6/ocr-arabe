package com.example.ocr.paddle;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import com.example.ocr.engine.MoteurOcrException;
import com.example.ocr.recto.BlocTexte;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

@Component
public class ModelesPaddle implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ModelesPaddle.class);
    public static final UnaryOperator<BufferedImage> CONTRASTE = Cadrage::contraste;
    public static final UnaryOperator<BufferedImage> CONTRASTE_ET_NETTETE = img -> Cadrage
            .renforcer(Cadrage.contraste(img));
    static final String DETECTION = "det.onnx";
    static final String LATIN = "rec_latin.onnx";
    private static final double COLONNE_ARABE = 0.6;
    private static final int HAUTEUR_MIN = 8;

    private final int coteMax;
    private final OrtEnvironment env;
    private final OrtSession detection;
    private final Lecteur latin;

    private record Lecteur(OrtSession session, List<String> dictionnaire) {
    }

    public ModelesPaddle(PaddleProperties proprietes) {
        this.coteMax = proprietes.coteMax();
        Path dossier = Path.of(proprietes.dossier());
        OrtEnvironment e = null;
        OrtSession d = null;
        Lecteur l = null;
        if (Files.isRegularFile(dossier.resolve(DETECTION)) && Files.isRegularFile(dossier.resolve(LATIN))) {
            try {
                e = OrtEnvironment.getEnvironment();
                d = session(e, dossier.resolve(DETECTION));
                l = lecteur(e, dossier.resolve(LATIN));
                log.info("Moteur PaddleOCR pret : {}", dossier);
            } catch (OrtException | IOException | RuntimeException ex) {
                log.warn("Modeles PaddleOCR illisibles dans {} : lecture du recto par Tesseract ({})", dossier,
                        ex.getMessage());
                d = null;
                l = null;
            }
        } else {
            log.warn("Modeles PaddleOCR absents de {} (det.onnx, rec_latin.onnx) : lecture du recto par Tesseract",
                    dossier);
        }
        this.env = e;
        this.detection = d;
        this.latin = l;
    }

    /** Nettete de la carte, une fois recadree et mise a la taille de lecture. */
    public double nettete(BufferedImage image) {
        return Cadrage.nettete(Cadrage.aLaTaille(Cadrage.redresser(Cadrage.recadrer(enRgb(image))), coteMax));
    }

    public boolean disponible() {
        return detection != null;
    }

    /** Tous les blocs de texte de l'image, du haut vers le bas. */
    public List<BlocTexte> lireBlocs(BufferedImage image) {
        return lireBlocs(image, UnaryOperator.identity());
    }

    /**
     * Pareil, avec une retouche appliquee a la carte avant la lecture (contraste,
     * nettete...).
     */
    public List<BlocTexte> lireBlocs(BufferedImage image, UnaryOperator<BufferedImage> retouche) {
        if (!disponible()) {
            throw new MoteurOcrException("Moteur PaddleOCR indisponible", null);
        }
        BufferedImage rgb = enRgb(image);
        // on garde la carte seule, remise droite, a une taille fixe : les petites
        // photos sont agrandies
        BufferedImage carte = retouche.apply(Cadrage.aLaTaille(Cadrage.redresser(Cadrage.recadrer(rgb)), coteMax));
        if (log.isDebugEnabled()) {
            log.debug("[diag paddle] image {}x{} -> carte {}x{}, nettete={}", rgb.getWidth(), rgb.getHeight(),
                    carte.getWidth(), carte.getHeight(), Math.round(Cadrage.nettete(carte)));
        }
        try {
            Detection.Entree e = Detection.preparer(carte, coteMax);
            float[] proba = executer(detection, e.donnees(), new long[] { 1, 3, e.hauteur(), e.largeur() });
            List<Boite> boites = Detection.boites(proba, e.hauteur(), e.largeur(), carte.getWidth(), carte.getHeight());
            int gauche = boites.stream().mapToInt(Boite::x1).min().orElse(0);
            int droite = boites.stream().mapToInt(Boite::x2).max().orElse(0);
            double limiteColonne = gauche + COLONNE_ARABE * (droite - gauche);
            List<BlocTexte> blocs = new ArrayList<>(boites.size());
            for (Boite b : boites) {
                // la colonne arabe et les tout petits blocs ne servent pas : on ne les lit pas
                if (b.x1() > limiteColonne || b.y2() - b.y1() < HAUTEUR_MIN) {
                    blocs.add(new BlocTexte("", 0, b.x1(), b.y1(), b.x2(), b.y2()));
                    continue;
                }
                Reconnaissance.TexteLu t = lire(Detection.decouper(carte, b));
                blocs.add(new BlocTexte(t.texte(), t.score(), b.x1(), b.y1(), b.x2(), b.y2()));
            }
            return blocs;
        } catch (OrtException ex) {
            throw new MoteurOcrException("Le moteur PaddleOCR n'a pas pu lire l'image", ex);
        }
    }

    private Reconnaissance.TexteLu lire(BufferedImage bloc) throws OrtException {
        Reconnaissance.Entree e = Reconnaissance.preparer(bloc);
        long[] forme = new long[3];
        float[] sortie = executer(latin.session(), e.donnees(),
                new long[] { 1, 3, Reconnaissance.HAUTEUR, e.largeur() }, forme);
        return Reconnaissance.decoder(sortie, (int) forme[1], (int) forme[2], latin.dictionnaire());
    }

    private float[] executer(OrtSession session, float[] donnees, long[] forme) throws OrtException {
        return executer(session, donnees, forme, null);
    }

    // formeSortie, si on le donne, recoit la forme de la sortie : [1, positions,
    // caracteres]
    private float[] executer(OrtSession session, float[] donnees, long[] forme, long[] formeSortie)
            throws OrtException {
        String entree = session.getInputNames().iterator().next();
        try (OnnxTensor t = OnnxTensor.createTensor(env, FloatBuffer.wrap(donnees), forme);
                OrtSession.Result r = session.run(Map.of(entree, t))) {
            OnnxTensor sortie = (OnnxTensor) r.get(0);
            if (formeSortie != null) {
                long[] s = ((TensorInfo) sortie.getInfo()).getShape();
                System.arraycopy(s, s.length - 3, formeSortie, 0, 3);
            }
            FloatBuffer fb = sortie.getFloatBuffer();
            float[] res = new float[fb.remaining()];
            fb.get(res);
            return res;
        }
    }

    private static OrtSession session(OrtEnvironment env, Path modele) throws OrtException {
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
        return env.createSession(modele.toString(), options);
    }

    // La liste des caracteres est rangee dans le modele ; sinon on la cherche dans
    // un .txt a cote.
    private static Lecteur lecteur(OrtEnvironment env, Path modele) throws OrtException, IOException {
        OrtSession s = session(env, modele);
        String meta = s.getMetadata().getCustomMetadata().get("character");
        List<String> caracteres;
        if (meta != null && !meta.isBlank()) {
            caracteres = meta.lines().toList();
        } else {
            Path txt = modele.resolveSibling(modele.getFileName().toString().replace(".onnx", ".txt"));
            caracteres = Files.readAllLines(txt, StandardCharsets.UTF_8).stream().map(x -> x.replace("\r", ""))
                    .toList();
        }
        return new Lecteur(s, Reconnaissance.dictionnaire(caracteres));
    }

    private static BufferedImage enRgb(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_INT_RGB) {
            return src;
        }
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        g.drawImage(src, 0, 0, java.awt.Color.WHITE, null);
        g.dispose();
        return out;
    }

    @Override
    public void destroy() throws Exception {
        if (detection != null) {
            detection.close();
        }
        if (latin != null) {
            latin.session().close();
        }
    }
}