package com.example.ocr.paddle;

import java.awt.Graphics2D;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Prepare la photo avant la lecture : on garde seulement la carte (une page A4 scannee ou une
 * photo prise sur une table contient surtout du fond), puis on la met a une taille de travail fixe.
 */
final class Cadrage {

    private static final int ECART_FOND = 40;
    private static final double SURFACE_MAX = 0.5;
    private static final double ALLONGEMENT_MAX = 2.2;

    private Cadrage() {
    }

    /** Coupe le fond autour de la carte. Si la carte remplit deja l'image, l'image est rendue telle quelle. */
    static BufferedImage recadrer(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] fond = couleurDuBord(img);
        int[] parLigne = new int[h], parColonne = new int[w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (ecart(img.getRGB(x, y), fond) > ECART_FOND) {
                    parLigne[y]++;
                    parColonne[x]++;
                }
            }
        }
        int[] lignes = etendue(parLigne, Math.max(3, w / 200));
        int[] colonnes = etendue(parColonne, Math.max(3, h / 200));
        if (lignes == null || colonnes == null) {
            return img;
        }
        int marge = Math.max(4, Math.max(w, h) / 50);
        int x0 = Math.max(0, colonnes[0] - marge), x1 = Math.min(w, colonnes[1] + 1 + marge);
        int y0 = Math.max(0, lignes[0] - marge), y1 = Math.min(h, lignes[1] + 1 + marge);
        if ((double) (x1 - x0) * (y1 - y0) > SURFACE_MAX * w * h) {
            return img;
        }
        // une bande tres allongee n'est pas une carte : sur une photo sombre ou tres floue, le fond se confond
        double allongement = (double) Math.max(x1 - x0, y1 - y0) / Math.min(x1 - x0, y1 - y0);
        if (allongement > ALLONGEMENT_MAX) {
            return img;
        }
        return img.getSubimage(x0, y0, x1 - x0, y1 - y0);
    }

    /** Remet la carte droite si la photo a ete prise de travers (jusqu'a 15 degres). */
    static BufferedImage redresser(BufferedImage img) {
        double angle = inclinaison(img);
        if (Math.abs(angle) < 1) {
            return img;
        }
        double a = Math.toRadians(-angle);
        int w = img.getWidth(), h = img.getHeight();
        double sin = Math.abs(Math.sin(a)), cos = Math.abs(Math.cos(a));
        int nw = (int) Math.ceil(w * cos + h * sin), nh = (int) Math.ceil(h * cos + w * sin);
        int[] fond = couleurDuBord(img);
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(new Color(fond[0], fond[1], fond[2]));
        g.fillRect(0, 0, nw, nh);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        AffineTransform t = new AffineTransform();
        t.translate(nw / 2.0, nh / 2.0);
        t.rotate(a);
        t.translate(-w / 2.0, -h / 2.0);
        g.drawImage(img, t, null);
        g.dispose();
        return recadrer(out);
    }

    // Angle des lignes de texte, en degres : on cherche l'angle ou les lignes sombres
    // tombent le mieux sur des rangees horizontales.
    static double inclinaison(BufferedImage img) {
        double r = Math.min(1.0, 500.0 / Math.max(img.getWidth(), img.getHeight()));
        int w = Math.max(1, (int) (img.getWidth() * r)), h = Math.max(1, (int) (img.getHeight() * r));
        BufferedImage petite = aLaTaille(img, Math.max(w, h));
        w = petite.getWidth();
        h = petite.getHeight();
        int[] fond = couleurDuBord(petite);
        double moyenne = 0;
        double[] gris = new double[w * h];
        boolean[] carte = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                gris[y * w + x] = gris(petite, x, y);
                carte[y * w + x] = ecart(petite.getRGB(x, y), fond) > ECART_FOND;
                moyenne += gris[y * w + x];
            }
        }
        moyenne /= gris.length;
        int n = 0;
        int[] px = new int[gris.length], py = new int[gris.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                // le fond autour de la carte ne compte pas, meme s'il est sombre
                if (carte[y * w + x] && gris[y * w + x] < moyenne - 50) {
                    px[n] = x;
                    py[n] = y;
                    n++;
                }
            }
        }
        if (n < 50) {
            return 0;
        }
        double meilleur = 0, scoreMax = -1;
        int diag = (int) Math.ceil(Math.hypot(w, h)) + 2;
        for (double angle = -15; angle <= 15; angle += 0.5) {
            double a = Math.toRadians(angle), sin = Math.sin(a), cos = Math.cos(a);
            int[] rangees = new int[2 * diag];
            for (int i = 0; i < n; i++) {
                rangees[(int) Math.round(py[i] * cos - px[i] * sin) + diag]++;
            }
            double score = 0;
            for (int i = 1; i < rangees.length; i++) {
                double d = rangees[i] - rangees[i - 1];
                score += d * d;
            }
            if (score > scoreMax) {
                scoreMax = score;
                meilleur = angle;
            }
        }
        return meilleur;
    }

    /** Agrandit ou reduit l'image pour que son plus grand cote fasse {@code cote} pixels. */
    static BufferedImage aLaTaille(BufferedImage img, int cote) {
        double ratio = (double) cote / Math.max(img.getWidth(), img.getHeight());
        if (Math.abs(ratio - 1) < 0.05) {
            return img;
        }
        int w = Math.max(1, (int) Math.round(img.getWidth() * ratio));
        int h = Math.max(1, (int) Math.round(img.getHeight() * ratio));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(img, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    /** Etire les niveaux de gris : une photo sombre ou terne retrouve du contraste. */
    static BufferedImage contraste(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] histo = new int[256];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                histo[(int) gris(img, x, y)]++;
            }
        }
        int bas = centile(histo, w * h, 0.01), haut = centile(histo, w * h, 0.99);
        if (haut - bas < 10 || (bas < 5 && haut > 250)) {
            return img;
        }
        double k = 255.0 / (haut - bas);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = img.getRGB(x, y);
                int r = borne((((p >> 16) & 0xff) - bas) * k);
                int g = borne((((p >> 8) & 0xff) - bas) * k);
                int b = borne(((p & 0xff) - bas) * k);
                out.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }
        return out;
    }

    /** Accentue les contours des lettres (masque flou) : aide sur une photo un peu floue. */
    static BufferedImage renforcer(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        BufferedImage flou = aLaTaille(aLaTaille(img, Math.max(1, Math.max(w, h) / 3)), Math.max(w, h));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = img.getRGB(x, y), f = flou.getRGB(Math.min(x, flou.getWidth() - 1), Math.min(y, flou.getHeight() - 1));
                int r = borne(2 * ((p >> 16) & 0xff) - ((f >> 16) & 0xff));
                int g = borne(2 * ((p >> 8) & 0xff) - ((f >> 8) & 0xff));
                int b = borne(2 * (p & 0xff) - (f & 0xff));
                out.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }
        return out;
    }

    private static int centile(int[] histo, int total, double part) {
        long cumul = 0;
        for (int i = 0; i < histo.length; i++) {
            cumul += histo[i];
            if (cumul >= part * total) {
                return i;
            }
        }
        return 255;
    }

    private static int borne(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    /**
     * Mesure la nettete (variance du laplacien sur les niveaux de gris) : plus c'est bas, plus la photo est floue.
     */
    static double nettete(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        if (w < 3 || h < 3) {
            return 0;
        }
        double somme = 0, sommeCarres = 0;
        int n = 0;
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                double l = 4 * gris(img, x, y) - gris(img, x - 1, y) - gris(img, x + 1, y)
                        - gris(img, x, y - 1) - gris(img, x, y + 1);
                somme += l;
                sommeCarres += l * l;
                n++;
            }
        }
        double moyenne = somme / n;
        return sommeCarres / n - moyenne * moyenne;
    }

    private static int ecart(int p, int[] fond) {
        return Math.max(Math.abs(((p >> 16) & 0xff) - fond[0]),
                Math.max(Math.abs(((p >> 8) & 0xff) - fond[1]), Math.abs((p & 0xff) - fond[2])));
    }

    private static double gris(BufferedImage img, int x, int y) {
        int p = img.getRGB(x, y);
        return 0.299 * ((p >> 16) & 0xff) + 0.587 * ((p >> 8) & 0xff) + 0.114 * (p & 0xff);
    }

    // couleur mediane du cadre exterieur de l'image
    private static int[] couleurDuBord(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight(), e = Math.max(1, Math.min(w, h) / 100);
        int n = 0;
        int[][] c = new int[3][2 * e * (w + h)];
        for (int x = 0; x < w; x++) {
            for (int k = 0; k < e; k++) {
                n = ajouter(c, n, img.getRGB(x, k));
                n = ajouter(c, n, img.getRGB(x, h - 1 - k));
            }
        }
        for (int y = 0; y < h; y++) {
            for (int k = 0; k < e; k++) {
                n = ajouter(c, n, img.getRGB(k, y));
                n = ajouter(c, n, img.getRGB(w - 1 - k, y));
            }
        }
        int[] res = new int[3];
        for (int i = 0; i < 3; i++) {
            int[] v = Arrays.copyOf(c[i], n);
            Arrays.sort(v);
            res[i] = v[n / 2];
        }
        return res;
    }

    private static int ajouter(int[][] c, int n, int p) {
        if (n >= c[0].length) {
            return n;
        }
        c[0][n] = (p >> 16) & 0xff;
        c[1][n] = (p >> 8) & 0xff;
        c[2][n] = p & 0xff;
        return n + 1;
    }

    // premier et dernier indice ou le compte depasse le seuil, ou null
    private static int[] etendue(int[] comptes, int seuil) {
        int debut = -1, fin = -1;
        for (int i = 0; i < comptes.length; i++) {
            if (comptes[i] > seuil) {
                if (debut < 0) {
                    debut = i;
                }
                fin = i;
            }
        }
        return debut < 0 ? null : new int[]{debut, fin};
    }
}