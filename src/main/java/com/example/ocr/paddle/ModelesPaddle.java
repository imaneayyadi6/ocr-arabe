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
    static final String ARABE = "rec_arabic.onnx";
    private static final int HAUTEUR_MIN = 8;
    private static final double MARGE_LONG = 0.6;
    private static final double MARGE_TRAVERS = 0.25;
    private static final double PAVE_MAX = 2.5;
    /** Partie de la carte (en hauteur) ou chercher de nouveau un nom arabe manquant. */
    private static final double HAUT_AGRANDI = 0.15;
    private static final double BAS_AGRANDI = 0.8;

    private final int coteMax;
    private final OrtEnvironment env;
    private final OrtSession detection;
    private final Lecteur latin;
    private final Lecteur arabe;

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
        Lecteur a = null;
        if (l != null && Files.isRegularFile(dossier.resolve(ARABE))) {
            try {
                a = lecteur(e, dossier.resolve(ARABE));
                log.info("Modele arabe PaddleOCR pret : controle croise des noms en arabe actif");
            } catch (OrtException | IOException | RuntimeException ex) {
                log.warn("Modele arabe PaddleOCR illisible ({}) : noms en arabe sans controle croise", ex.getMessage());
            }
        }
        this.env = e;
        this.detection = d;
        this.latin = l;
        this.arabe = a;
    }

    /** Vrai si le modele de reconnaissance arabe ({@code rec_arabic.onnx}) est installe. */
    public boolean arabeDisponible() {
        return arabe != null;
    }

    /**
     * Lit une ligne deja decoupee avec le modele arabe de PaddleOCR (noms en arabe).
     *
     * @throws MoteurOcrException modele absent ou en erreur
     */
    public LigneLue lireArabe(BufferedImage ligne) {
        LigneArabe l = lireArabeDetaillee(ligne);
        return new LigneLue(l.texte(), l.score());
    }

    /**
     * Comme {@link #lireArabe}, en gardant aussi les probabilites de chaque lettre a chaque position :
     * elles servent a choisir entre plusieurs noms possibles (voir {@link ProbabilitesLigne#ecart}).
     *
     * @throws MoteurOcrException modele absent ou en erreur
     */
    public LigneArabe lireArabeDetaillee(BufferedImage ligne) {
        if (arabe == null) {
            throw new MoteurOcrException("Modele arabe PaddleOCR indisponible", null);
        }
        try {
            Reconnaissance.Entree e = Reconnaissance.preparer(enRgb(ligne));
            long[] forme = new long[3];
            float[] sortie = executer(arabe.session(), e.donnees(),
                    new long[] { 1, 3, Reconnaissance.HAUTEUR, e.largeur() }, forme);
            int pas = (int) forme[1], classes = (int) forme[2];
            Reconnaissance.TexteLu t = Reconnaissance.decoder(sortie, pas, classes, arabe.dictionnaire());
            return new LigneArabe(ordreDeLecture(t.texte()), t.score(),
                    ProbabilitesLigne.de(sortie, pas, classes, arabe.dictionnaire()));
        } catch (OrtException ex) {
            throw new MoteurOcrException("Le modele arabe PaddleOCR n'a pas pu lire la ligne", ex);
        }
    }

    /** Une ligne lue par le modele arabe : texte (ordre de lecture), confiance, et probabilites. */
    public record LigneArabe(String texte, double score, ProbabilitesLigne probabilites) {
    }

    /**
     * Lit une ligne deja decoupee avec le modele latin de PaddleOCR.
     *
     * @throws MoteurOcrException modele absent ou en erreur
     */
    public LigneLue lireLatin(BufferedImage ligne) {
        if (latin == null) {
            throw new MoteurOcrException("Modele latin PaddleOCR indisponible", null);
        }
        try {
            Reconnaissance.TexteLu t = lire(latin, enRgb(ligne));
            return new LigneLue(t.texte().strip(), t.score());
        } catch (OrtException ex) {
            throw new MoteurOcrException("Le modele latin PaddleOCR n'a pas pu lire la ligne", ex);
        }
    }

    /**
     * Le modele arabe rend les lettres dans l'ordre d'affichage (de gauche a droite) : on les remet
     * dans l'ordre de lecture (de droite a gauche). Prevu pour des lignes tout en arabe (noms).
     */
    static String ordreDeLecture(String affiche) {
        return new StringBuilder(affiche).reverse().toString().strip();
    }

    /** Texte d'une ligne et confiance moyenne du modele (0 a 1). */
    public record LigneLue(String texte, double score) {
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
        BufferedImage carte = carte(image, retouche);
        try {
            List<Boite> boites = detecter(carte);
            List<BlocTexte> blocs = new ArrayList<>(boites.size());
            for (Boite b : boites) {
                // les tout petits blocs ne servent pas : on ne les lit pas. La colonne de droite est
                // lue aussi : la CIN de l'ancien modele est sous la photo, a droite
                if (b.y2() - b.y1() < HAUTEUR_MIN) {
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

    /**
     * Toutes les lignes de texte de la carte (colonne arabe comprise), decoupees et remises a
     * plat, sans les lire. Du haut vers le bas.
     */
    public List<ZoneTexte> zones(BufferedImage image) {
        return decouper(image).zones();
    }

    /** Comme {@link #zones}, en gardant aussi la carte preparee (pour y redecouper une bande). */
    public Decoupage decouper(BufferedImage image) {
        if (!disponible()) {
            throw new MoteurOcrException("Moteur PaddleOCR indisponible", null);
        }
        BufferedImage carte = carte(image, UnaryOperator.identity());
        try {
            List<Boite> boites = detecter(carte);
            double epaisseurLigne = mediane(boites.stream().mapToInt(ModelesPaddle::epaisseur).toArray());
            List<ZoneTexte> zones = new ArrayList<>();
            for (Boite b : boites) {
                // une zone epaisse dans les deux sens (photo, embleme) n'est pas une ligne de texte
                boolean pave = epaisseur(b) > PAVE_MAX * epaisseurLigne;
                if (b.y2() - b.y1() >= HAUTEUR_MIN && !pave) {
                    zones.add(new ZoneTexte(avecMarge(carte, b), b.x1(), b.y1(), b.x2(), b.y2(), b));
                }
            }
            return new Decoupage(carte, zones);
        } catch (OrtException ex) {
            throw new MoteurOcrException("Le moteur PaddleOCR n'a pas pu lire l'image", ex);
        }
    }

    /** La carte preparee et ses lignes de texte. */
    public record Decoupage(BufferedImage carte, List<ZoneTexte> zones) {
    }

    /** Debut de la colonne arabe, en part de la largeur de la carte. */
    static final double DEBUT_COLONNE_ARABE = 0.55;
    /** Ligne arabe par rapport a la ligne francaise du meme champ : un peu plus haut (en hauteurs de ligne). */
    static final double BANDE_HAUT = 1.1;
    static final double BANDE_BAS = 0.8;

    /**
     * Bande ou est imprime le nom en arabe, deduite de la ligne du meme nom en francais : meme
     * inclinaison, un peu plus haut, de la colonne de droite jusqu'au bord de la carte. Sert quand
     * le detecteur n'a pas vu la ligne arabe (photo floue, penchee) ou l'a coupee : en arabe, le
     * debut du mot est a droite, au bord de la carte.
     *
     * @return null si la ligne francaise n'est pas a peu pres horizontale
     */
    public static BufferedImage bandeArabe(BufferedImage carte, Boite latin) {
        return bandeArabe(carte, latin, 0, carte.getWidth() - 1);
    }

    /**
     * Comme {@link #bandeArabe(BufferedImage, Boite)}, montee de {@code decalage} hauteurs de ligne
     * (sur l'ancien modele de carte, le nom arabe est imprime plus haut au-dessus du nom francais) et
     * arretee a {@code xFin} : sur l'ancien modele, la photo est a droite des noms arabes et ne doit
     * pas etre lue avec eux.
     */
    public static BufferedImage bandeArabe(BufferedImage carte, Boite latin, double decalage, double xFin) {
        double[] xs = latin.xs(), ys = latin.ys();
        double ux = xs[1] - xs[0], uy = ys[1] - ys[0], lu = Math.hypot(ux, uy);
        double nx = xs[3] - xs[0], ny = ys[3] - ys[0], h = Math.hypot(nx, ny);
        if (lu < 1 || h < 1 || Math.abs(ux / lu) < 0.7) {
            return null;
        }
        ux /= lu;
        uy /= lu;
        nx /= h;
        ny /= h;
        double w = carte.getWidth();
        double tDebut = Math.max(0, (DEBUT_COLONNE_ARABE * w - xs[0]) / ux);
        double tFin = (Math.min(w - 1, xFin) - xs[0]) / ux;
        if (tFin <= tDebut) {
            return null;
        }
        double haut = -(BANDE_HAUT + decalage) * h, bas = (BANDE_BAS - decalage) * h;
        double[] t = { tDebut, tFin, tFin, tDebut };
        double[] o = { haut, haut, bas, bas };
        double[] bx = new double[4], by = new double[4];
        for (int i = 0; i < 4; i++) {
            bx[i] = Math.clamp(xs[0] + t[i] * ux + o[i] * nx, 0, w - 1);
            by[i] = Math.clamp(ys[0] + t[i] * uy + o[i] * ny, 0, carte.getHeight() - 1);
        }
        return Detection.decouper(carte, new Boite(bx, by, 1.0));
    }

    /**
     * Decoupe la ligne avec une marge autour : la boite du detecteur est serree et coupe les
     * premieres et dernieres lettres des mots courts en arabe (zay, ba...), que le modele lit mal.
     */
    static BufferedImage avecMarge(BufferedImage carte, Boite b) {
        int e = epaisseur(b);
        // plus de marge dans le sens de la ligne qu'en travers (pour ne pas attraper la ligne voisine)
        boolean verticale = b.y2() - b.y1() > b.x2() - b.x1();
        int le = Math.max(4, (int) Math.round(e * MARGE_LONG)), tr = Math.max(3, (int) Math.round(e * MARGE_TRAVERS));
        int mx = verticale ? tr : le, my = verticale ? le : tr;
        double[] xs = b.xs().clone(), ys = b.ys().clone();
        double cx = (xs[0] + xs[1] + xs[2] + xs[3]) / 4, cy = (ys[0] + ys[1] + ys[2] + ys[3]) / 4;
        for (int i = 0; i < 4; i++) {
            xs[i] = Math.clamp(xs[i] + Math.signum(xs[i] - cx) * mx, 0, carte.getWidth() - 1);
            ys[i] = Math.clamp(ys[i] + Math.signum(ys[i] - cy) * my, 0, carte.getHeight() - 1);
        }
        return Detection.decouper(carte, new Boite(xs, ys, b.score()));
    }

    /** Epaisseur d'une ligne : son petit cote (hauteur d'une ligne horizontale, largeur d'une verticale). */
    private static int epaisseur(Boite b) {
        return Math.min(b.x2() - b.x1(), b.y2() - b.y1());
    }

    private static double mediane(int[] v) {
        if (v.length == 0) {
            return 0;
        }
        int[] t = v.clone();
        java.util.Arrays.sort(t);
        return t[t.length / 2];
    }

    /** Une ligne de texte detectee : l'image decoupee et sa position sur la carte. */
    public record ZoneTexte(BufferedImage image, int x1, int y1, int x2, int y2, Boite boite) {
    }

    // on garde la carte seule, remise droite, a une taille fixe : les petites photos sont agrandies
    private BufferedImage carte(BufferedImage image, UnaryOperator<BufferedImage> retouche) {
        BufferedImage rgb = enRgb(image);
        BufferedImage carte = retouche.apply(Cadrage.aLaTaille(Cadrage.redresser(Cadrage.recadrer(rgb)), coteMax));
        if (log.isDebugEnabled()) {
            log.debug("[diag paddle] image {}x{} -> carte {}x{}, nettete={}", rgb.getWidth(), rgb.getHeight(),
                    carte.getWidth(), carte.getHeight(), Math.round(Cadrage.nettete(carte)));
        }
        return carte;
    }

    /**
     * Seconde chance quand une ligne de nom arabe n'a pas ete trouvee : la partie droite de la carte
     * (a partir de {@code debut}, en part de la largeur), sans l'en-tete ni le bas ou il n'y a pas de
     * nom, est agrandie deux fois et les lignes y sont cherchees de nouveau. Un texte petit ou pale
     * est souvent trouve une fois plus grand.
     *
     * @return les lignes trouvees, decoupees (sans les lire)
     * @throws MoteurOcrException modele en erreur
     */
    public List<BufferedImage> lignesAgrandies(BufferedImage carte, double debut) {
        if (!disponible()) {
            throw new MoteurOcrException("Moteur PaddleOCR indisponible", null);
        }
        int x0 = (int) Math.clamp(debut * carte.getWidth(), 0, carte.getWidth() - 1);
        int y0 = (int) (HAUT_AGRANDI * carte.getHeight()), y1 = (int) (BAS_AGRANDI * carte.getHeight());
        BufferedImage partie = carte.getSubimage(x0, y0, carte.getWidth() - x0, Math.max(1, y1 - y0));
        BufferedImage grande = Detection.redimensionner(enRgb(partie), 2 * partie.getWidth(), 2 * partie.getHeight());
        try {
            Detection.Entree e = Detection.preparer(grande, 2 * coteMax);
            float[] proba = executer(detection, e.donnees(), new long[] { 1, 3, e.hauteur(), e.largeur() });
            List<Boite> boites = Detection.boites(proba, e.hauteur(), e.largeur(), grande.getWidth(),
                    grande.getHeight());
            double epaisseurLigne = mediane(boites.stream().mapToInt(ModelesPaddle::epaisseur).toArray());
            List<BufferedImage> res = new ArrayList<>();
            for (Boite b : boites) {
                boolean pave = epaisseur(b) > PAVE_MAX * epaisseurLigne;
                if (b.y2() - b.y1() >= 2 * HAUTEUR_MIN && !pave) {
                    res.add(avecMarge(grande, b));
                }
            }
            return res;
        } catch (OrtException ex) {
            throw new MoteurOcrException("Le moteur PaddleOCR n'a pas pu lire l'image", ex);
        }
    }

    /** Plus grand cote d'une page de document pour la detection : le texte y est bien plus petit que sur une carte. */
    private static final int COTE_PAGE = 1920;

    /** Blocs de texte d'une page entiere (document scanne) : sans le recadrage prevu pour une carte. */
    public List<BlocTexte> lirePage(BufferedImage image) {
        if (!disponible()) {
            throw new MoteurOcrException("Moteur PaddleOCR indisponible", null);
        }
        BufferedImage page = enRgb(image);
        try {
            Detection.Entree e = Detection.preparer(page, COTE_PAGE);
            float[] proba = executer(detection, e.donnees(), new long[] { 1, 3, e.hauteur(), e.largeur() });
            List<BlocTexte> blocs = new ArrayList<>();
            for (Boite b : Detection.boites(proba, e.hauteur(), e.largeur(), page.getWidth(), page.getHeight())) {
                if (b.y2() - b.y1() < HAUTEUR_MIN) {
                    continue;
                }
                Reconnaissance.TexteLu t = lire(Detection.decouper(page, b));
                if (!t.texte().isBlank()) {
                    blocs.add(new BlocTexte(t.texte().strip(), t.score(), b.x1(), b.y1(), b.x2(), b.y2()));
                }
            }
            return blocs;
        } catch (OrtException ex) {
            throw new MoteurOcrException("Le moteur PaddleOCR n'a pas pu lire la page", ex);
        }
    }

    private List<Boite> detecter(BufferedImage carte) throws OrtException {
        Detection.Entree e = Detection.preparer(carte, coteMax);
        float[] proba = executer(detection, e.donnees(), new long[] { 1, 3, e.hauteur(), e.largeur() });
        return Detection.boites(proba, e.hauteur(), e.largeur(), carte.getWidth(), carte.getHeight());
    }

    private Reconnaissance.TexteLu lire(BufferedImage bloc) throws OrtException {
        return lire(latin, bloc);
    }

    private Reconnaissance.TexteLu lire(Lecteur lecteur, BufferedImage bloc) throws OrtException {
        Reconnaissance.Entree e = Reconnaissance.preparer(bloc);
        long[] forme = new long[3];
        float[] sortie = executer(lecteur.session(), e.donnees(),
                new long[] { 1, 3, Reconnaissance.HAUTEUR, e.largeur() }, forme);
        return Reconnaissance.decoder(sortie, (int) forme[1], (int) forme[2], lecteur.dictionnaire());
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

    // La liste des caracteres est rangee dans le modele ; sinon on la cherche dans un .txt a cote,
    // ou dans le .yml fourni par PaddlePaddle avec ses modeles ONNX (PostProcess.character_dict).
    private static Lecteur lecteur(OrtEnvironment env, Path modele) throws OrtException, IOException {
        OrtSession s = session(env, modele);
        String meta = s.getMetadata().getCustomMetadata().get("character");
        String nom = modele.getFileName().toString();
        Path txt = modele.resolveSibling(nom.replace(".onnx", ".txt"));
        Path yml = modele.resolveSibling(nom.replace(".onnx", ".yml"));
        List<String> caracteres;
        if (meta != null && !meta.isBlank()) {
            caracteres = meta.lines().toList();
        } else if (Files.isRegularFile(txt)) {
            caracteres = Files.readAllLines(txt, StandardCharsets.UTF_8).stream().map(x -> x.replace("\r", ""))
                    .toList();
        } else {
            caracteres = caracteresDuYml(Files.readString(yml, StandardCharsets.UTF_8));
        }
        return new Lecteur(s, Reconnaissance.dictionnaire(caracteres));
    }

    static List<String> caracteresDuYml(String yml) {
        Object racine = new org.yaml.snakeyaml.Yaml().load(yml);
        if (racine instanceof Map<?, ?> m && m.get("PostProcess") instanceof Map<?, ?> post
                && post.get("character_dict") instanceof List<?> liste && !liste.isEmpty()) {
            return liste.stream().map(String::valueOf).toList();
        }
        throw new IllegalStateException("Liste des caracteres introuvable (PostProcess.character_dict)");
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
        if (arabe != null) {
            arabe.session().close();
        }
    }
}