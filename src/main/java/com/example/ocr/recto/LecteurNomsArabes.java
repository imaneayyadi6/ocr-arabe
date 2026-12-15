package com.example.ocr.recto;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.engine.MoteurOcrException;
import com.example.ocr.paddle.ModelesPaddle;
import com.example.ocr.paddle.ModelesPaddle.ZoneTexte;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Lit le nom et le prenom en arabe du RECTO avec le modele arabe de PaddleOCR ({@code rec_arabic.onnx}),
 * une fois le nom et le prenom en francais lus :
 * <ol>
 *   <li>le detecteur PaddleOCR ({@code det.onnx}) trouve les lignes de la colonne de droite ;</li>
 *   <li>le modele arabe lit chacune ;</li>
 *   <li>un nom arabe n'est garde que s'il se prononce comme le nom en francais de la carte
 *       (voir {@link #controler}). Sinon le champ est vide et l'agent le saisit : mieux vaut rien
 *       qu'un faux nom.</li>
 * </ol>
 * Tout tourne en Java (ONNX Runtime), sur CPU.
 */
@Slf4j
@Component
public class LecteurNomsArabes {

    private static final Pattern ARABE = Pattern.compile("\\p{IsArabic}");
    /** Tout ce qui n'est pas une lettre arabe : lettres latines, chiffres (arabes compris), ponctuation. */
    private static final Pattern NON_LETTRE = Pattern.compile("[^\\u0621-\\u064A\\u0640\\u064B-\\u065F\\u0670-\\u06D3]+");
    /** Les noms arabes sont dans la colonne de droite : une ligne qui finit avant n'est pas lue. */
    private static final double DEBUT_COLONNE = 0.5;

    private final ModelesPaddle modeles;
    private final NomsConnus nomsConnus;

    @Autowired
    public LecteurNomsArabes(ModelesPaddle modeles) {
        this(modeles, NomsConnus.charger());
    }

    LecteurNomsArabes(ModelesPaddle modeles, NomsConnus nomsConnus) {
        this.modeles = modeles;
        this.nomsConnus = nomsConnus;
    }

    /** Il faut le detecteur de lignes et le modele arabe installes. */
    public boolean disponible() {
        return modeles.disponible() && modeles.arabeDisponible();
    }

    /**
     * Ajoute le nom et le prenom en arabe a la lecture en francais {@code r}.
     *
     * @throws MoteurOcrException modele en erreur
     */
    public LectureRecto completer(BufferedImage photo, LectureRecto r) {
        ModelesPaddle.Decoupage decoupage = modeles.decouper(photo);
        int largeur = decoupage.carte().getWidth();
        List<ZoneTexte> droite = decoupage.zones().stream().filter(z -> z.x2() > DEBUT_COLONNE * largeur).toList();
        List<BlocTexte> lignes = new ArrayList<>(droite.size());
        for (ZoneTexte z : droite) {
            ModelesPaddle.LigneLue l = modeles.lireArabe(z.image());
            lignes.add(new BlocTexte(espaces(l.texte()), l.score(), z.x1(), z.y1(), z.x2(), z.y2()));
        }
        // par position (prenom = 1re ligne, nom = 2e) : sert seulement si le nom francais manque
        List<String> parPosition = LecteurRectoPaddle.nomsArabes(lignes, DEBUT_COLONNE * largeur, -1, -1);
        LectureRecto avecPosition = new LectureRecto(r.cin(), r.nom(), r.prenom(),
                parPosition.size() > 1 ? parPosition.get(1) : null, parPosition.isEmpty() ? null : parPosition.get(0));
        List<String> lues = lignes.stream().map(BlocTexte::texte).filter(t -> ARABE.matcher(t).find()).toList();
        return controler(avecPosition, lues, latin -> relireBande(decoupage, latin), nomsConnus);
    }

    /**
     * Une lecture du modele arabe.
     *
     * @param bande lu dans la bande a cote du nom francais : on peut y chercher le nom parmi les mots
     *              (ailleurs, un mot d'une autre ligne pourrait se prononcer comme un nom court)
     */
    record Lecture(String texte, boolean bande) {
    }

    static LectureRecto controler(LectureRecto r, List<String> lignes, Function<String, List<Lecture>> bande) {
        return controler(r, lignes, bande, NomsConnus.AUCUN);
    }

    /**
     * Choisit le nom et le prenom en arabe en les confrontant au nom et au prenom en francais de la
     * carte : un nom arabe n'est garde que s'il se prononce comme le nom francais (meme squelette de
     * consonnes), puis il est corrige a une lettre pres avec la liste des noms connus ({@link NomsConnus}).
     * Sinon le champ est vide : mieux vaut rien qu'un faux nom.
     * <ol>
     *   <li>on cherche parmi les lignes arabes trouvees par le detecteur ;</li>
     *   <li>sinon on relit la bande ou le nom arabe est imprime, a cote du nom francais
     *       ({@code bande}) : le detecteur manque souvent les noms arabes sur une photo floue ou
     *       penchee, ou coupe leur debut (a droite) ;</li>
     *   <li>sinon une lecture a une lettre pres d'un nom connu qui se prononce comme le francais.</li>
     * </ol>
     * Chaque nom arabe va dans le champ du nom francais auquel il correspond, jamais selon l'ordre
     * des lignes : une ligne manquante ne peut pas decaler le nom dans le prenom.
     */
    static LectureRecto controler(LectureRecto r, List<String> lignes, Function<String, List<Lecture>> bande,
            NomsConnus noms) {
        List<Lecture> lues = lignes.stream().map(t -> new Lecture(espaces(t), false)).toList();
        Choix prenom = choisir(r.prenom(), r.prenomArabe(), lues, bande, noms);
        Choix nom = choisir(r.nom(), r.nomArabe(), lues, bande, noms);
        log.debug("[diag arabe] controle : nom={}, prenom={}", nom.verdict(), prenom.verdict());
        return new LectureRecto(r.cin(), r.nom(), r.prenom(), nom.texte(), prenom.texte(),
                bilan(nom.verdict(), prenom.verdict()));
    }

    private static ControleArabe bilan(ControleArabe a, ControleArabe b) {
        for (ControleArabe c : List.of(ControleArabe.DESACCORD, ControleArabe.NON_CONTROLE,
                ControleArabe.CORRIGE_PAR_LISTE)) {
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

    /** La premiere lecture qui se prononce comme {@code latin}, corrigee avec la liste des noms connus. Null si aucune. */
    static Choix parmi(String latin, List<Lecture> lues, NomsConnus noms) {
        for (Lecture l : lues) {
            for (String m : morceaux(l.texte(), l.bande())) {
                if (Translitteration.correspond(m, latin)) {
                    String c = noms.corriger(m, latin);
                    return c == null ? new Choix(NomsConnus.propre(m), ControleArabe.CONFIRME)
                            : new Choix(c, ControleArabe.CORRIGE_PAR_LISTE);
                }
            }
        }
        return null;
    }

    /** Une lecture a une lettre pres d'un nom connu qui se prononce comme {@code latin}. Null si aucune. */
    static Choix parListe(String latin, List<Lecture> lues, NomsConnus noms) {
        for (Lecture l : lues) {
            for (String m : morceaux(l.texte(), l.bande())) {
                String c = noms.corriger(m, latin);
                if (c != null) {
                    return new Choix(c, ControleArabe.CORRIGE_PAR_LISTE);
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

    /**
     * Relit la bande du nom arabe a cote de la ligne du nom francais {@code latin}. La ligne francaise
     * est retrouvee en relisant les lignes de gauche avec le modele latin.
     */
    private List<Lecture> relireBande(ModelesPaddle.Decoupage d, String latin) {
        String cle = lettres(latin);
        int largeur = d.carte().getWidth();
        for (ZoneTexte z : d.zones()) {
            if (z.x1() >= DEBUT_COLONNE * largeur || !lettres(modeles.lireLatin(z.image()).texte()).equals(cle)) {
                continue;
            }
            BufferedImage img = ModelesPaddle.bandeArabe(d.carte(), z.boite());
            return img == null ? List.of() : List.of(new Lecture(espaces(modeles.lireArabe(img).texte()), true));
        }
        return List.of();
    }

    private static String lettres(String s) {
        return LecteurRecto.latin(s).toUpperCase().replaceAll("[^A-Z]", "");
    }

    private static String espaces(String s) {
        return s == null ? "" : s.strip().replaceAll("\\s+", " ");
    }
}
