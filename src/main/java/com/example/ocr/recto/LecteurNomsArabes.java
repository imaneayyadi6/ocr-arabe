package com.example.ocr.recto;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.engine.BudgetTemps;
import com.example.ocr.engine.MoteurOcrException;
import com.example.ocr.paddle.ModelesPaddle;
import com.example.ocr.paddle.ProbabilitesLigne;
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
     * Ajoute le nom et le prenom en arabe a la lecture en francais {@code r}. Si le temps
     * est ecoule, on s'arrete aux lignes deja lues : un nom non trouve reste vide.
     *
     * @throws MoteurOcrException modele en erreur
     */
    public LectureRecto completer(BufferedImage photo, LectureRecto r, BudgetTemps budget) {
        if (budget.epuise()) {
            return r;
        }
        ModelesPaddle.Decoupage decoupage = modeles.decouper(photo);
        int largeur = decoupage.carte().getWidth();
        List<ZoneTexte> droite = decoupage.zones().stream().filter(z -> z.x2() > DEBUT_COLONNE * largeur).toList();
        List<BlocTexte> lignes = new ArrayList<>(droite.size());
        List<Lecture> lues = new ArrayList<>(droite.size());
        for (ZoneTexte z : droite) {
            if (budget.epuise()) {
                break;
            }
            ModelesPaddle.LigneArabe l = modeles.lireArabeDetaillee(z.image());
            lignes.add(new BlocTexte(espaces(l.texte()), l.score(), z.x1(), z.y1(), z.x2(), z.y2()));
            lues.add(new Lecture(espaces(l.texte()), false, l.probabilites()));
        }
        // par position (prenom = 1re ligne, nom = 2e) : sert seulement si le nom francais manque
        // (lignes incompletes : la position ne veut plus rien dire)
        List<String> parPosition = budget.depasse() ? List.of()
                : LecteurRectoPaddle.nomsArabes(lignes, DEBUT_COLONNE * largeur, -1, -1);
        LectureRecto avecPosition = new LectureRecto(r.cin(), r.nom(), r.prenom(),
                parPosition.size() > 1 ? parPosition.get(1) : null, parPosition.isEmpty() ? null : parPosition.get(0));
        double fin = finColonneArabe(lignes, largeur, decoupage.carte().getHeight());
        // chaque bande n'est relue qu'une fois, meme si le controle est refait (colonne agrandie)
        java.util.Map<String, List<Lecture>> bandes = new java.util.HashMap<>();
        Function<String, List<Lecture>> bande = latin -> bandes.computeIfAbsent(latin,
                l -> relireBande(decoupage, l, fin, budget));
        LectureRecto res = controlerLectures(avecPosition, lues, bande, nomsConnus);
        if ((manque(r.nom(), res.nomArabe()) || manque(r.prenom(), res.prenomArabe())) && !budget.epuise()) {
            // seconde chance : la colonne de droite agrandie, ou un texte petit ou pale est mieux trouve
            List<Lecture> plus = new ArrayList<>(lues);
            for (BufferedImage img : modeles.lignesAgrandies(decoupage.carte(), DEBUT_COLONNE - 0.1)) {
                if (budget.epuise()) {
                    break;
                }
                ModelesPaddle.LigneArabe l = modeles.lireArabeDetaillee(img);
                plus.add(new Lecture(espaces(l.texte()), false, l.probabilites()));
            }
            LectureRecto agrandie = controlerLectures(avecPosition, plus, bande, nomsConnus);
            if (remplis(agrandie) > remplis(res)) {
                log.debug("[diag arabe] nom trouve sur la colonne agrandie");
                res = agrandie;
            }
        }
        return res;
    }

    /**
     * Ou finit la colonne des textes arabes : le bord droit des lignes arabes sous l'en-tete
     * (la plus longue), un peu elargi. Sur la nouvelle carte, c'est le bord de la carte ; sur l'ancienne, la
     * photo commence juste apres.
     */
    static double finColonneArabe(List<BlocTexte> lignes, int largeur, int hauteur) {
        double[] bords = lignes.stream()
                .filter(b -> b.y1() > EN_TETE * hauteur && LETTRES_ARABES.matcher(b.texte()).results().count() >= 3)
                .mapToDouble(BlocTexte::x2).sorted().toArray();
        if (bords.length < 2) {
            return largeur - 1;
        }
        return Math.min(largeur - 1, bords[bords.length - 1] + MARGE_FIN * largeur);
    }

    private static final Pattern LETTRES_ARABES = Pattern.compile("[\\u0621-\\u064A]");
    /** L'en-tete de la carte (ROYAUME DU MAROC...) va au-dessus de la photo : on ne le compte pas. */
    private static final double EN_TETE = 0.2;
    private static final double MARGE_FIN = 0.03;

    private static boolean manque(String latin, String arabe) {
        return latin != null && arabe == null;
    }

    private static int remplis(LectureRecto r) {
        return (r.nomArabe() != null ? 1 : 0) + (r.prenomArabe() != null ? 1 : 0);
    }

    /**
     * Une lecture du modele arabe.
     *
     * @param bande        lu dans la bande a cote du nom francais : on peut y chercher le nom parmi les
     *                     mots (ailleurs, un mot d'une autre ligne pourrait se prononcer comme un nom court)
     * @param probabilites ce que le modele a vu sur la ligne, pour choisir entre plusieurs noms
     *                     possibles ; null si inconnu
     */
    record Lecture(String texte, boolean bande, ProbabilitesLigne probabilites) {
        Lecture(String texte, boolean bande) {
            this(texte, bande, null);
        }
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
        return controlerLectures(r, lignes.stream().map(t -> new Lecture(espaces(t), false)).toList(), bande, noms);
    }

    /** Comme {@link #controler(LectureRecto, List, Function, NomsConnus)}, avec les probabilites des lignes. */
    static LectureRecto controlerLectures(LectureRecto r, List<Lecture> lues, Function<String, List<Lecture>> bande,
            NomsConnus noms) {
        Choix prenom = choisir(r.prenom(), r.prenomArabe(), lues, bande, noms);
        Choix nom = choisir(r.nom(), r.nomArabe(), lues, bande, noms);
        log.debug("[diag arabe] controle : nom={}, prenom={}", nom.verdict(), prenom.verdict());
        return new LectureRecto(r.cin(), r.nom(), r.prenom(), nom.texte(), prenom.texte(),
                bilan(nom.verdict(), prenom.verdict()),
                nom.verdict() == ControleArabe.CORRIGE_PAR_LISTE
                        || prenom.verdict() == ControleArabe.CORRIGE_PAR_LISTE);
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

    /**
     * @param lecture ce qui a ete lu sur l'image, avant correction par la liste (egal a {@code texte} sinon)
     */
    record Choix(String texte, ControleArabe verdict, String lecture) {
        Choix(String texte, ControleArabe verdict) {
            this(texte, verdict, texte);
        }
    }

    private static Choix choisir(String latin, String parPosition, List<Lecture> lues,
            Function<String, List<Lecture>> bande, NomsConnus noms) {
        if (latin == null) {
            // pas de nom francais pour verifier : le nom arabe trouve par sa position, a relire
            return new Choix(parPosition, ControleArabe.NON_CONTROLE);
        }
        List<String> candidats = noms.candidats(latin);
        Choix c = parScore(latin, lues, parmi(latin, lues, noms), candidats, noms);
        if (c != null) {
            return c;
        }
        List<Lecture> relues = bande.apply(latin);
        c = parScore(latin, relues, parmi(latin, relues, noms), candidats, noms);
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
                            : new Choix(c, ControleArabe.CORRIGE_PAR_LISTE, NomsConnus.propre(m));
                }
            }
        }
        return null;
    }

    /**
     * Choix parmi les noms de la liste qui se prononcent comme le francais ({@code candidats}), en
     * demandant au modele ce que chacun coute sur l'image ({@link ProbabilitesLigne#ecart}) au lieu de
     * se fier a sa seule lecture lettre par lettre. Le modele hesite souvent entre {@code ا} et
     * {@code إ}, ou sur un point : la bonne ecriture coute alors presque rien, meme si la lecture a
     * donne l'autre. Un nom que l'image ne montre pas coute cher et n'est jamais pris.
     *
     * @param lu ce que donne la lecture ordinaire ({@link #parmi}) ; null si rien ne se prononce comme
     *           le francais
     * @return le meilleur nom de la liste s'il est assez probable, sinon {@code lu}
     */
    static Choix parScore(String latin, List<Lecture> lues, Choix lu, List<String> candidats, NomsConnus noms) {
        if (lu != null && lu.verdict() == ControleArabe.CORRIGE_PAR_LISTE) {
            // correction a une lettre pres par la liste : refusee si l'image montre nettement la lettre lue
            // (تورية lu net, absent de la liste, ne devient pas ثورية)
            // seulement pour une lettre remplacee : une lettre fine sautee (ا de الخالدي) est souvent
            // manquee avec assurance par le modele, et la liste la remet a raison
            boolean remplacement = lu.lecture().length() == lu.texte().length();
            double rangLu = rang(lues, lu.lecture()), rangCorrige = rang(lues, lu.texte());
            if (remplacement && rangLu - rangCorrige > VETO_CORRECTION) {
                log.debug("[diag arabe] {} : correction {} -> {} refusee, l'image montre la lecture", latin,
                        lu.lecture(), lu.texte());
                return new Choix(lu.lecture(), ControleArabe.CONFIRME);
            }
            return lu;
        }
        if (lu != null && noms.contient(lu.texte())) {
            return lu; // un nom connu, lu sur l'image et qui se prononce comme le francais
        }
        String meilleur = null;
        double rangMeilleur = Double.NEGATIVE_INFINITY;
        double second = Double.NEGATIVE_INFINITY; // le meilleur rang d'un autre nom de la liste
        for (String n : candidats) {
            if (lu != null && Double.isInfinite(NomsConnus.distance(NomsConnus.propre(lu.texte()), n))) {
                // il faudrait effacer une lettre bien lue (الحدادي -> الحداد) : jamais
                continue;
            }
            double rangNom = Double.NEGATIVE_INFINITY;
            boolean pris = false;
            for (Lecture l : lues) {
                if (l.probabilites() == null) {
                    continue;
                }
                // classement : toute lettre lue hors du nom compte (memes autres mots pour tous les noms) ;
                // acceptation : dans la bande, les autres mots ne comptent pas, mais le seuil est plus strict
                double rang = l.probabilites().ecart(n, false);
                double accepte = l.bande() ? l.probabilites().ecart(n, true) : rang;
                pris |= accepte >= -(l.bande() ? ECART_MAX_BANDE : ECART_MAX);
                rangNom = Math.max(rangNom, rang);
            }
            if (pris && rangNom > rangMeilleur) {
                second = Math.max(second, rangMeilleur);
                meilleur = n;
                rangMeilleur = rangNom;
            } else {
                second = Math.max(second, rangNom);
            }
        }
        if (meilleur == null) {
            return lu;
        }
        if (rangMeilleur - second < MARGE_AMBIGUITE) {
            // deux noms de la liste presque aussi probables (نبيل et نبيلة) : l'image ne tranche pas
            log.debug("[diag arabe] {} : {} et un autre nom presque aussi probables, pas de choix", latin, meilleur);
            return lu;
        }
        if (lu != null) {
            double rangLu = Double.NEGATIVE_INFINITY;
            for (Lecture l : lues) {
                if (l.probabilites() != null) {
                    rangLu = Math.max(rangLu, l.probabilites().ecart(lu.texte(), false));
                }
            }
            // un nom rare absent de la liste, nettement mieux vu que tout nom de la liste : on le garde
            if (rangLu - PREFERENCE_LISTE > rangMeilleur) {
                return lu;
            }
        }
        log.debug("[diag arabe] {} : {} choisi par score ({}), lecture ordinaire {}", latin, meilleur,
                Math.round(rangMeilleur * 100) / 100.0, lu == null ? "aucune" : lu.texte());
        boolean lisible = false;
        for (Lecture l : lues) {
            lisible |= morceaux(l.texte(), true).stream().map(NomsConnus::propre).anyMatch(meilleur::equals);
        }
        return new Choix(meilleur, lisible ? ControleArabe.CONFIRME : ControleArabe.CORRIGE_PAR_LISTE);
    }

    /** Meilleur rang de {@code nom} sur les lignes ; moins l'infini si aucune n'a ses probabilites. */
    private static double rang(List<Lecture> lues, String nom) {
        double r = Double.NEGATIVE_INFINITY;
        for (Lecture l : lues) {
            if (l.probabilites() != null) {
                r = Math.max(r, l.probabilites().ecart(nom, false));
            }
        }
        return r;
    }

    /**
     * Une correction par la liste est refusee quand la lecture est bien plus probable qu'elle sur l'image
     * (log-probabilite) : le modele a vu nettement une autre lettre, le nom n'est pas celui de la liste.
     */
    static final double VETO_CORRECTION = 4.0;
    /** Un nom de la liste n'est pris que si l'image le montre assez : ecart maximal (log-probabilite). */
    static final double ECART_MAX = 4.0;
    /** Pareil dans la bande relue a cote du nom francais, plus bruitee (autres mots, bord de la photo). */
    static final double ECART_MAX_BANDE = 3.0;
    /** Le nom choisi doit etre nettement plus probable que tout autre nom de la liste. */
    static final double MARGE_AMBIGUITE = 1.0;
    /** Avantage donne a un nom de la liste sur une lecture qui n'y est pas (log-probabilite). */
    static final double PREFERENCE_LISTE = 1.5;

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
    private List<Lecture> relireBande(ModelesPaddle.Decoupage d, String latin, double fin, BudgetTemps budget) {
        String cle = lettres(latin);
        int largeur = d.carte().getWidth();
        for (ZoneTexte z : d.zones()) {
            if (budget.epuise()) {
                return List.of();
            }
            if (z.x1() >= DEBUT_COLONNE * largeur || !lettres(modeles.lireLatin(z.image()).texte()).equals(cle)) {
                continue;
            }
            // a la hauteur habituelle, puis plus haut (ancien modele de carte : nom arabe plus haut)
            List<Lecture> res = new ArrayList<>();
            for (double decalage : DECALAGES_BANDE) {
                if (budget.epuise()) {
                    break;
                }
                BufferedImage img = ModelesPaddle.bandeArabe(d.carte(), z.boite(), decalage, fin);
                if (img != null) {
                    ModelesPaddle.LigneArabe l = modeles.lireArabeDetaillee(img);
                    res.add(new Lecture(espaces(l.texte()), true, l.probabilites()));
                }
            }
            return res;
        }
        return List.of();
    }

    /** Hauteurs (en hauteurs de ligne au-dessus de la place habituelle) ou chercher le nom arabe. */
    private static final double[] DECALAGES_BANDE = { 0, 0.6, 1.2, 1.8, 2.4 };

    private static String lettres(String s) {
        return LecteurRecto.latin(s).toUpperCase().replaceAll("[^A-Z]", "");
    }

    private static String espaces(String s) {
        return s == null ? "" : s.strip().replaceAll("\\s+", " ");
    }
}
