package com.example.ocr.image;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.util.ArrayList;
import java.util.List;

/**
 * Prepare une image de CIN pour la lecture de la MRZ.
 *
 * <p>
 * Produit plusieurs variantes de l'image, de la plus probable a la plus robuste
 * :
 * le service les lit dans l'ordre et s'arrete des qu'il obtient une lecture
 * fiable.
 * Toutes les operations sont en Java pur (niveaux de gris), sans bibliotheque
 * native.
 */
public final class ImagePreprocessor {

    /**
     * Largeur de travail : assez grande pour que les caracteres MRZ fassent ~30 px
     * de haut.
     */
    static final int LARGEUR_TRAVAIL = 1800;
    static final int LARGEUR_ZONE_MRZ = 2400;
    /** Part basse de la carte ou se trouve la MRZ. */
    static final double PART_BASSE = 0.45;
    /**
     * Un pixel plus sombre que ce seuil appartient a la carte (fond de scan suppose
     * clair).
     */
    static final int SEUIL_FOND_CLAIR = 215;
    /**
     * Si la zone utile couvre plus de cette part de l'image, l'image est deja
     * cadree sur la carte.
     */
    static final double PART_MAX_CARTE = 0.6;
    static final double ANGLE_MAX_DEGRES = 6;
    static final double PAS_ANGLE_DEGRES = 0.5;

    private ImagePreprocessor() {
    }

    /** Variantes a lire, dans l'ordre. La liste n'est jamais vide. */
    public static List<BufferedImage> variantes(BufferedImage source) {
        BufferedImage gris = niveauxDeGris(source);
        // Scan A4 ou photo large : on recadre d'abord sur la carte pour que la MRZ soit
        // assez grande.
        // Le contraste est etire APRES le recadrage, sinon le blanc de la page fausse
        // le calcul.
        BufferedImage carte = recadrerCarte(gris);
        BufferedImage base = agrandir(etirerContraste(carte != null ? carte : gris), LARGEUR_TRAVAIL);

        List<BufferedImage> out = new ArrayList<>();
        out.add(base);
        BufferedImage bas = agrandir(recadrerBas(base, PART_BASSE), LARGEUR_TRAVAIL);
        out.add(bas);
        out.add(binariser(bas));

        BufferedImage droite = redresser(base);
        BufferedImage basDroit = agrandir(recadrerBas(droite, PART_BASSE), LARGEUR_ZONE_MRZ);
        out.add(basDroit);
        out.add(binariser(basDroit));

        BufferedImage zone = zoneMrz(droite);
        if (zone != null) {
            BufferedImage z = agrandir(zone, LARGEUR_ZONE_MRZ);
            out.add(z);
            out.add(binariser(z));
        }
        out.add(agrandir(droite, LARGEUR_ZONE_MRZ));
        if (carte != null) {
            // Filet de securite si le recadrage s'est trompe.
            out.add(agrandir(etirerContraste(gris), LARGEUR_TRAVAIL));
        }
        return out;
    }

    // ------------------------------------------------------------- recadrage

    /**
     * Cadre l'image sur la carte quand celle-ci n'occupe qu'une partie de l'image
     * (scan A4, photo prise de loin). Renvoie null si l'image est deja cadree ou si
     * aucune zone utile n'est trouvee.
     */
    static BufferedImage recadrerCarte(BufferedImage gris) {
        int w = gris.getWidth();
        int h = gris.getHeight();
        var r = gris.getRaster();
        int[] lignes = new int[h];
        int[] colonnes = new int[w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (r.getSample(x, y, 0) < SEUIL_FOND_CLAIR) {
                    lignes[y]++;
                    colonnes[x]++;
                }
            }
        }
        int[] yr = etendue(lignes, Math.max(2, w / 200));
        int[] xr = etendue(colonnes, Math.max(2, h / 200));
        if (yr == null || xr == null) {
            return null;
        }
        int largeur = xr[1] - xr[0];
        int hauteur = yr[1] - yr[0];
        if ((double) largeur * hauteur > PART_MAX_CARTE * w * h) {
            return null;
        }
        int marge = Math.max(largeur, hauteur) / 40;
        int x0 = Math.max(0, xr[0] - marge);
        int y0 = Math.max(0, yr[0] - marge);
        int x1 = Math.min(w, xr[1] + marge);
        int y1 = Math.min(h, yr[1] + marge);
        return gris.getSubimage(x0, y0, x1 - x0, y1 - y0);
    }

    /**
     * Premier et dernier indice dont le compte depasse le seuil, en ignorant 1 % de
     * chaque bord.
     */
    private static int[] etendue(int[] profil, int seuil) {
        int bord = profil.length / 100;
        int debut = -1;
        int fin = -1;
        for (int i = bord; i < profil.length - bord; i++) {
            if (profil[i] >= seuil) {
                if (debut < 0)
                    debut = i;
                fin = i + 1;
            }
        }
        return debut < 0 ? null : new int[] { debut, fin };
    }

    static BufferedImage recadrerBas(BufferedImage src, double part) {
        int y = (int) (src.getHeight() * (1 - part));
        return src.getSubimage(0, y, src.getWidth(), src.getHeight() - y);
    }

    /**
     * Bande horizontale la plus dense en transitions noir/blanc : la MRZ (3 lignes
     * de texte serre).
     */
    static BufferedImage zoneMrz(BufferedImage gris) {
        BufferedImage bin = binariser(gris);
        var r = bin.getRaster();
        int w = bin.getWidth();
        int h = bin.getHeight();
        double[] densite = new double[h];
        for (int y = 0; y < h; y++) {
            int noirs = 0;
            int transitions = 0;
            int precedent = 255;
            for (int x = 0; x < w; x++) {
                int v = r.getSample(x, y, 0);
                if (v == 0)
                    noirs++;
                if (v != precedent)
                    transitions++;
                precedent = v;
            }
            densite[y] = noirs < w * 0.6 ? transitions : 0;
        }
        int fenetre = Math.max(20, h / 4);
        double meilleur = -1;
        int meilleurY = -1;
        for (int y = h / 3; y + fenetre <= h; y += 4) {
            double s = 0;
            for (int k = y; k < y + fenetre; k++)
                s += densite[k];
            if (s > meilleur) {
                meilleur = s;
                meilleurY = y;
            }
        }
        if (meilleurY < 0) {
            return null;
        }
        int y0 = Math.max(0, meilleurY - fenetre / 6);
        int y1 = Math.min(h, meilleurY + fenetre + fenetre / 6);
        return gris.getSubimage(0, y0, w, y1 - y0);
    }

    // ------------------------------------------------------------- redressement

    /**
     * Redresse une photo legerement penchee : l'angle retenu maximise le contraste
     * ligne a ligne.
     */
    static BufferedImage redresser(BufferedImage gris) {
        BufferedImage petite = reduire(gris, 600);
        double meilleurAngle = 0;
        double meilleurScore = -1;
        for (double a = -ANGLE_MAX_DEGRES; a <= ANGLE_MAX_DEGRES + 1e-9; a += PAS_ANGLE_DEGRES) {
            double score = varianceDesLignes(rotation(petite, a));
            if (score > meilleurScore) {
                meilleurScore = score;
                meilleurAngle = a;
            }
        }
        return meilleurAngle == 0 ? gris : rotation(gris, meilleurAngle);
    }

    static BufferedImage rotation(BufferedImage src, double degres) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.rotate(Math.toRadians(degres), w / 2.0, h / 2.0);
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    private static double varianceDesLignes(BufferedImage img) {
        var r = img.getRaster();
        int w = img.getWidth();
        int h = img.getHeight();
        double[] sommes = new double[h];
        double moyenne = 0;
        for (int y = 0; y < h; y++) {
            double s = 0;
            for (int x = 0; x < w; x++)
                s += 255 - r.getSample(x, y, 0);
            sommes[y] = s;
            moyenne += s;
        }
        moyenne /= h;
        double variance = 0;
        for (double s : sommes)
            variance += (s - moyenne) * (s - moyenne);
        return variance;
    }

    // ------------------------------------------------------------- niveaux de gris
    // et contraste

    static BufferedImage niveauxDeGris(BufferedImage src) {
        BufferedImage g = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g2 = g.createGraphics();
        g2.drawImage(src, 0, 0, null);
        g2.dispose();
        return g;
    }

    /**
     * Etire l'histogramme entre les centiles 1 % et 99 % (photos ternes ou
     * sombres).
     */
    static BufferedImage etirerContraste(BufferedImage gris) {
        var r = gris.getRaster();
        int w = gris.getWidth();
        int h = gris.getHeight();
        int[] histo = new int[256];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                histo[r.getSample(x, y, 0)]++;
        long total = (long) w * h;
        int bas = centile(histo, total, 0.01, false);
        int haut = centile(histo, total, 0.01, true);
        if (haut - bas < 10) {
            return gris;
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        WritableRaster o = out.getRaster();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = (r.getSample(x, y, 0) - bas) * 255 / (haut - bas);
                o.setSample(x, y, 0, Math.clamp(v, 0, 255));
            }
        }
        return out;
    }

    private static int centile(int[] histo, long total, double part, boolean depuisLeHaut) {
        long cumul = 0;
        for (int i = 0; i < 256; i++) {
            int idx = depuisLeHaut ? 255 - i : i;
            cumul += histo[idx];
            if (cumul >= total * part)
                return idx;
        }
        return depuisLeHaut ? 255 : 0;
    }

    /**
     * Binarisation par la methode d'Otsu (seuil qui separe au mieux texte et fond).
     */
    static BufferedImage binariser(BufferedImage gris) {
        int w = gris.getWidth();
        int h = gris.getHeight();
        var r = gris.getRaster();
        int[] histo = new int[256];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                histo[r.getSample(x, y, 0)]++;
        long total = (long) w * h;
        double somme = 0;
        for (int i = 0; i < 256; i++)
            somme += (double) i * histo[i];
        double sommeFond = 0;
        double max = 0;
        long poidsFond = 0;
        int seuil = 128;
        for (int t = 0; t < 256; t++) {
            poidsFond += histo[t];
            if (poidsFond == 0)
                continue;
            long poidsTexte = total - poidsFond;
            if (poidsTexte == 0)
                break;
            sommeFond += (double) t * histo[t];
            double mFond = sommeFond / poidsFond;
            double mTexte = (somme - sommeFond) / poidsTexte;
            double entre = (double) poidsFond * poidsTexte * (mFond - mTexte) * (mFond - mTexte);
            if (entre > max) {
                max = entre;
                seuil = t;
            }
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        WritableRaster o = out.getRaster();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                o.setSample(x, y, 0, r.getSample(x, y, 0) > seuil ? 255 : 0);
            }
        }
        return out;
    }

    // -------------------------------------------------------------
    // redimensionnement

    /** Agrandit jusqu'a la largeur cible ; ne reduit jamais. */
    static BufferedImage agrandir(BufferedImage src, int largeurCible) {
        if (src.getWidth() >= largeurCible) {
            return src;
        }
        return redimensionner(src, largeurCible, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    }

    /** Reduit jusqu'a la largeur maximale ; n'agrandit jamais. */
    static BufferedImage reduire(BufferedImage src, int largeurMax) {
        if (src.getWidth() <= largeurMax) {
            return src;
        }
        return redimensionner(src, largeurMax, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }

    private static BufferedImage redimensionner(BufferedImage src, int largeur, Object interpolation) {
        int hauteur = (int) Math.round(src.getHeight() * (double) largeur / src.getWidth());
        BufferedImage out = new BufferedImage(largeur, hauteur, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
        g.drawImage(src, 0, 0, largeur, hauteur, null);
        g.dispose();
        return out;
    }
}