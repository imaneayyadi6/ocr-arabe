package com.example.ocr.recto;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.engine.MoteurOcrException;
import com.example.ocr.paddle.ModelesPaddle;
import com.example.ocr.paddle.ModelesPaddle.ZoneTexte;
import com.example.ocr.vl.ClientPaddleVl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Lecture du RECTO avec PaddleOCR-VL (Baidu), comme le pipeline officiel de PaddleOCR-VL :
 * <ol>
 *   <li>le detecteur PaddleOCR ({@code det.onnx}, en Java) trouve chaque ligne de texte ;</li>
 *   <li>PaddleOCR-VL lit chaque ligne decoupee (tache "OCR:"), latin ET arabe ;</li>
 *   <li>les regles de mise en page de {@link LecteurRectoPaddle} retrouvent les champs ;</li>
 *   <li>controle des noms en arabe : chaque ligne arabe est relue par le modele arabe de PaddleOCR
 *       ({@code rec_arabic.onnx}), et un nom arabe n'est garde que s'il se prononce comme le nom
 *       en francais de la carte (voir {@link #controler}). Sinon le champ est vide et l'agent le
 *       saisit : mieux vaut rien qu'un faux nom.</li>
 * </ol>
 * Lire ligne par ligne est bien plus fiable que donner toute la carte au modele (qui saute ou
 * repete des lignes sur une mise en page aussi chargee).
 */
@Slf4j
@Component
public class LecteurRectoVl {

    /** Lignes lues en meme temps : autant que de places du serveur (llama-server -np 4). */
    static final int EN_PARALLELE = 4;
    private static final Pattern ARABE = Pattern.compile("\\p{IsArabic}");
    /** Tout ce qui n'est pas une lettre arabe : lettres latines, chiffres (arabes compris), ponctuation. */
    private static final Pattern NON_LETTRE = Pattern.compile("[^\\u0621-\\u064A\\u0640\\u064B-\\u065F\\u0670-\\u06D3]+");
    /** Tatweel, voyelles courtes et signes (harakat), espaces : ne changent pas le nom. */
    private static final Pattern NON_SIGNIFICATIF = Pattern.compile("[\\u0640\\u064B-\\u065F\\u0670\\s]");

    private final ModelesPaddle modeles;
    private final ClientPaddleVl vl;
    private final NomsConnus nomsConnus;

    @Autowired
    public LecteurRectoVl(ModelesPaddle modeles, ClientPaddleVl vl) {
        this(modeles, vl, NomsConnus.charger());
    }

    LecteurRectoVl(ModelesPaddle modeles, ClientPaddleVl vl, NomsConnus nomsConnus) {
        this.modeles = modeles;
        this.vl = vl;
        this.nomsConnus = nomsConnus;
    }

    /** Il faut le serveur PaddleOCR-VL configure et le detecteur de lignes installe. */
    public boolean disponible() {
        return vl.disponible() && modeles.disponible();
    }

    /** @throws MoteurOcrException serveur PaddleOCR-VL arrete ou en erreur */
    public LectureRecto lire(BufferedImage photo) {
        ModelesPaddle.Decoupage decoupage = modeles.decouper(photo);
        List<Ligne> lignes = lireZones(decoupage.zones());
        LectureRecto r = LecteurRectoPaddle.extraire(lignes.stream().map(Ligne::bloc).toList(),
                LecteurRectoPaddle::cinExacte);
        LectureRecto c = controler(r, lignes, latin -> relireBande(decoupage, lignes, latin), nomsConnus);
        return c.avecSecondsAvis(relireLatin(c.nom(), lignes), relireLatin(c.prenom(), lignes));
    }

    /**
     * Relit la ligne du nom (ou du prenom) en francais avec le modele latin de PaddleOCR. PaddleOCR-VL
     * change parfois une lettre ({@code OUDGHIRE} pour {@code OUDGHIRI}) et rien d'autre ne le voit.
     *
     * @return la seconde lecture si elle differe, sinon null (d'accord, ligne introuvable, modele absent)
     */
    private String relireLatin(String champ, List<Ligne> lignes) {
        if (champ == null) {
            return null;
        }
        String cle = lettres(champ);
        ZoneTexte z = lignes.stream().filter(l -> l.zone() != null && lettres(l.bloc().texte()).equals(cle))
                .map(Ligne::zone).findFirst().orElse(null);
        if (z == null) {
            return null;
        }
        try {
            return secondAvis(champ, modeles.lireLatin(z.image()).texte());
        } catch (MoteurOcrException e) {
            log.debug("[diag vl] second avis latin impossible : {}", e.getMessage());
            return null;
        }
    }

    /**
     * La seconde lecture, si ses lettres different de celles de la premiere ; null si elles sont
     * pareilles (espaces, ponctuation et accents ignores) ou si la seconde n'a rien lu.
     */
    static String secondAvis(String lu, String relu) {
        String r = relu == null ? "" : LecteurRecto.latin(relu).toUpperCase().replaceAll("[^A-Z ]", " ")
                .strip().replaceAll("\\s+", " ");
        if (r.isEmpty() || lettres(r).equals(lettres(lu))) {
            return null;
        }
        return r;
    }

    /**
     * Une ligne lue par PaddleOCR-VL, et sa relecture par le modele arabe (null si pas d'arabe ou
     * pas de modele arabe). {@code zone} : sa position sur la carte (null dans les tests).
     */
    record Ligne(BlocTexte bloc, String secondAvis, ZoneTexte zone) {
        Ligne(BlocTexte bloc, String secondAvis) {
            this(bloc, secondAvis, null);
        }
    }

    /**
     * Deux lectures du meme morceau de carte : PaddleOCR-VL et le modele arabe (null s'il manque).
     *
     * @param bande lu dans la bande a cote du nom francais : on peut y chercher le nom parmi les mots
     *              (ailleurs, un mot d'une autre ligne pourrait se prononcer comme un nom court)
     */
    record Lecture(String vl, String arabe, boolean bande) {
        Lecture(String vl, String arabe) {
            this(vl, arabe, false);
        }
    }

    /**
     * Choisit le nom et le prenom en arabe en les confrontant au nom et au prenom en francais de la
     * carte, toujours bien lus : un nom arabe n'est garde que s'il se prononce comme le nom
     * francais (meme squelette de consonnes). Sinon le champ est vide : mieux vaut rien qu'un faux nom.
     * <ol>
     *   <li>on cherche parmi les lignes arabes trouvees par le detecteur ;</li>
     *   <li>sinon on relit la bande ou le nom arabe est imprime, a cote du nom francais
     *       ({@code bande}) : le detecteur manque souvent les noms arabes sur une photo floue ou
     *       penchee, ou coupe leur debut (a droite).</li>
     * </ol>
     * Chaque nom arabe va dans le champ du nom francais auquel il correspond, jamais selon l'ordre
     * des lignes : une ligne manquante ne peut pas decaler le nom dans le prenom.
     */
    static LectureRecto controler(LectureRecto r, List<Ligne> lignes, Function<String, List<Lecture>> bande) {
        return controler(r, lignes, bande, NomsConnus.AUCUN);
    }

    /**
     * Comme {@link #controler(LectureRecto, List, Function)}, puis chaque nom garde est corrige a une
     * lettre pres avec la liste des noms connus ({@link NomsConnus}) ; et une lecture qui ne se
     * prononce pas comme le nom francais a cause d'une seule lettre mal lue est rattrapee de la meme facon.
     */
    static LectureRecto controler(LectureRecto r, List<Ligne> lignes, Function<String, List<Lecture>> bande,
            NomsConnus noms) {
        List<Lecture> lues = lignes.stream()
                .filter(l -> ARABE.matcher(l.bloc().texte()).find() || l.secondAvis() != null)
                .map(l -> new Lecture(espaces(l.bloc().texte()), l.secondAvis() == null ? null : espaces(l.secondAvis())))
                .toList();
        Choix prenom = choisir(r.prenom(), r.prenomArabe(), lues, bande, noms);
        Choix nom = choisir(r.nom(), r.nomArabe(), lues, bande, noms);
        log.debug("[diag vl] controle arabe : nom={}, prenom={}", nom.verdict(), prenom.verdict());
        return new LectureRecto(r.cin(), r.nom(), r.prenom(), nom.texte(), prenom.texte(),
                bilan(nom.verdict(), prenom.verdict()));
    }

    private static ControleArabe bilan(ControleArabe a, ControleArabe b) {
        for (ControleArabe c : List.of(ControleArabe.DESACCORD, ControleArabe.NON_CONTROLE,
                ControleArabe.CORRIGE_PAR_LISTE, ControleArabe.DEPARTAGE_PAR_LATIN)) {
            if (a == c || b == c) {
                return c;
            }
        }
        return ControleArabe.CONFIRME;
    }

    record Choix(String texte, ControleArabe verdict) {
    }

    private static Choix choisir(String latin, String parPosition, List<Lecture> lues,
            Function<String, List<Lecture>> bande, NomsConnus noms) {
        if (latin == null) {
            // pas de nom francais pour verifier : le nom arabe trouve par sa position, a relire
            return new Choix(parPosition, ControleArabe.NON_CONTROLE);
        }
        Choix c = parmi(latin, lues, noms);
        if (c != null) {
            return c;
        }
        List<Lecture> relues = bande.apply(latin);
        c = parmi(latin, relues, noms);
        if (c == null) {
            // aucune lecture ne se prononce comme le nom francais : une seule lettre mal lue ?
            List<Lecture> toutes = new ArrayList<>(lues);
            toutes.addAll(relues);
            c = parListe(latin, toutes, noms);
        }
        return c != null ? c : new Choix(null, ControleArabe.DESACCORD);
    }

    static Choix parmi(String latin, List<Lecture> lues) {
        return parmi(latin, lues, NomsConnus.AUCUN);
    }

    /**
     * La meilleure lecture qui se prononce comme {@code latin} : d'abord celle ou les deux modeles
     * sont d'accord, puis celle d'un seul modele ; corrigee avec la liste des noms connus si elle en
     * differe d'une lettre. Null si aucune.
     */
    static Choix parmi(String latin, List<Lecture> lues, NomsConnus noms) {
        for (Lecture l : lues) {
            List<String> parArabe = morceaux(l.arabe(), l.bande());
            for (String m : morceaux(l.vl(), l.bande())) {
                if (Translitteration.correspond(m, latin) && parArabe.stream().anyMatch(a -> memeNom(m, a))) {
                    return retouche(m, latin, ControleArabe.CONFIRME, noms);
                }
            }
        }
        for (Lecture l : lues) {
            for (String lu : java.util.Arrays.asList(l.vl(), l.arabe())) {
                for (String m : morceaux(lu, l.bande())) {
                    if (Translitteration.correspond(m, latin)) {
                        return retouche(m, latin, ControleArabe.DEPARTAGE_PAR_LATIN, noms);
                    }
                }
            }
        }
        return null;
    }

    private static Choix retouche(String lu, String latin, ControleArabe verdict, NomsConnus noms) {
        String c = noms.corriger(lu, latin);
        return c == null ? new Choix(NomsConnus.propre(lu), verdict) : new Choix(c, ControleArabe.CORRIGE_PAR_LISTE);
    }

    /** Une lecture a une lettre pres d'un nom connu qui se prononce comme {@code latin}. Null si aucune. */
    static Choix parListe(String latin, List<Lecture> lues, NomsConnus noms) {
        for (Lecture l : lues) {
            for (String lu : java.util.Arrays.asList(l.vl(), l.arabe())) {
                for (String m : morceaux(lu, l.bande())) {
                    String c = noms.corriger(m, latin);
                    if (c != null) {
                        return new Choix(c, ControleArabe.CORRIGE_PAR_LISTE);
                    }
                }
            }
        }
        return null;
    }

    /**
     * Les morceaux d'une lecture qui peuvent etre le nom : chaque suite de mots arabes voisins
     * ("رفيع كر" donne "رفيع كر", "رفيع" et "كر"), les plus longs d'abord. Un mot ou une lettre
     * latine est collee ("رفيR") est mal lu et ecarte : sans le R, "رفي" se prononcerait encore
     * comme RAFIA (le ع ne s'ecrit pas en francais) et serait un faux nom.
     *
     * @param parMots false : la lecture entiere seulement (nettoyee)
     */
    static List<String> morceaux(String lu, boolean parMots) {
        if (lu == null || lu.isBlank()) {
            return List.of();
        }
        // groupes de mots arabes voisins ; un mot colle a autre chose ("رفيR") est mal lu : il coupe le groupe
        List<List<String>> groupes = new ArrayList<>();
        List<String> courant = new ArrayList<>();
        boolean intact = true;
        for (String mot : lu.strip().split("\\s+")) {
            if (!NON_LETTRE.matcher(mot).find()) {
                courant.add(mot);
                continue;
            }
            intact = false;
            if (!courant.isEmpty()) {
                groupes.add(courant);
                courant = new ArrayList<>();
            }
        }
        if (!courant.isEmpty()) {
            groupes.add(courant);
        }
        if (!parMots) {
            // la lecture entiere, seulement si rien n'y est mal lu
            return intact && groupes.size() == 1 ? List.of(String.join(" ", groupes.get(0))) : List.of();
        }
        List<String> res = new ArrayList<>();
        for (List<String> g : groupes) {
            for (int n = g.size(); n >= 1; n--) {
                for (int i = 0; i + n <= g.size(); i++) {
                    res.add(String.join(" ", g.subList(i, i + n)));
                }
            }
        }
        return res;
    }

    /** Relit la bande du nom arabe a cote de la ligne du nom francais {@code latin}. */
    private List<Lecture> relireBande(ModelesPaddle.Decoupage d, List<Ligne> lignes, String latin) {
        String cle = lettres(latin);
        ZoneTexte z = lignes.stream().filter(l -> l.zone() != null && lettres(l.bloc().texte()).equals(cle))
                .map(Ligne::zone).findFirst().orElse(null);
        BufferedImage img = z == null ? null : ModelesPaddle.bandeArabe(d.carte(), z.boite());
        if (img == null) {
            return List.of();
        }
        String lu = nettoyer(vl.lire(img));
        String arabe = modeles.arabeDisponible() ? espaces(modeles.lireArabe(img).texte()) : null;
        return List.of(new Lecture(espaces(lu), arabe, true));
    }

    private static String lettres(String s) {
        return LecteurRecto.latin(s).toUpperCase().replaceAll("[^A-Z]", "");
    }

    /** Meme nom en arabe, aux differences d'ecriture pres (espaces, tatweel, harakat, hamza sur alif). */
    static boolean memeNom(String a, String b) {
        return normaliser(a).equals(normaliser(b)) && !normaliser(a).isEmpty();
    }

    private static String normaliser(String s) {
        return NON_SIGNIFICATIF.matcher(s == null ? "" : s).replaceAll("").replaceAll("[أإآ]", "ا");
    }

    private static String espaces(String s) {
        return s.strip().replaceAll("\\s+", " ");
    }

    /**
     * On envoie une seule ligne : une reponse sur plusieurs lignes est du texte invente par le
     * modele (vu sur la zone de la photo) et est ignoree. Le point final ajoute parfois est retire.
     */
    static String nettoyer(String lu) {
        String t = lu == null ? "" : lu.strip();
        if (t.contains("\n")) {
            return "";
        }
        return t.replaceAll("[.\\s]+$", "");
    }

    private List<Ligne> lireZones(List<ZoneTexte> zones) {
        Semaphore places = new Semaphore(EN_PARALLELE);
        boolean secondModele = modeles.arabeDisponible();
        try (ExecutorService executeur = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<String>> lectures = new ArrayList<>(zones.size());
            for (ZoneTexte z : zones) {
                lectures.add(executeur.submit(() -> {
                    places.acquire();
                    try {
                        return nettoyer(vl.lire(z.image()));
                    } finally {
                        places.release();
                    }
                }));
            }
            List<Ligne> lignes = new ArrayList<>(zones.size());
            for (int i = 0; i < zones.size(); i++) {
                ZoneTexte z = zones.get(i);
                String texte = lectures.get(i).get();
                String secondAvis = secondModele && ARABE.matcher(texte).find()
                        ? modeles.lireArabe(z.image()).texte() : null;
                // PaddleOCR-VL ne donne pas de score : une ligne lue est consideree sure, l'agent relit tout
                lignes.add(new Ligne(new BlocTexte(texte, 1.0, z.x1(), z.y1(), z.x2(), z.y2()), secondAvis, z));
            }
            return lignes;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof MoteurOcrException m) {
                throw m;
            }
            throw new MoteurOcrException("Lecture PaddleOCR-VL en erreur", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MoteurOcrException("Lecture PaddleOCR-VL interrompue", e);
        }
    }
}
