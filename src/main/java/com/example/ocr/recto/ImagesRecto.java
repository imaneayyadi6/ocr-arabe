package com.example.ocr.recto;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Traitements d'image du recto : detection de la carte sur la photo, mise a une
 * taille fixe,
 * decoupage en lignes de texte. Java pur, niveaux de gris.
 */
final class ImagesRecto {

    /** Taille normalisee de la carte (format ID-1, 85,6 x 54 mm). */
    static final int LARGEUR = 1012;
    static final int HAUTEUR = 638;
    private static final int TAILLE_DETECTION = 800;

    private ImagesRecto() {
    }

    /**
     * Isole la carte dans la photo (fond estime sur les bords), la redresse et la
     * met a la taille normalisee.
     * Si la carte remplit deja l'image, l'image est simplement redimensionnee.
     */
    static BufferedImage carte(BufferedImage source) {
        BufferedImage g = gris(source);
        int fond = fond(g);
        double angle = angleCarte(g, fond);
        if (Math.abs(angle) > 0.3) {
            BufferedImage droite = rotation(g, -angle, fond);
            // carte qui remplit deja l'image (scan) : la forme trouvee est la photo d'identite, pas la carte,
            // et la redresser pencherait une carte droite
            if (boiteCarte(droite, fond) != null) {
                g = droite;
            }
        }
        int[] boite = boiteCarte(g, fond);
        if (boite != null) {
            g = g.getSubimage(boite[0], boite[1], boite[2] - boite[0], boite[3] - boite[1]);
        }
        return etirer(redimensionner(g, LARGEUR, HAUTEUR));
    }

    // ------------------------------------------------------------------ detection

    private static int fond(BufferedImage g) {
        var r = g.getRaster();
        int w = g.getWidth(), h = g.getHeight(), b = Math.max(2, Math.min(w, h) / 100);
        List<Integer> v = new ArrayList<>();
        for (int x = 0; x < w; x += 2) {
            for (int k = 0; k < b; k++) {
                v.add(r.getSample(x, k, 0));
                v.add(r.getSample(x, h - 1 - k, 0));
            }
        }
        for (int y = 0; y < h; y += 2) {
            for (int k = 0; k < b; k++) {
                v.add(r.getSample(k, y, 0));
                v.add(r.getSample(w - 1 - k, y, 0));
            }
        }
        v.sort(null);
        return v.get(v.size() / 2);
    }

    /**
     * Masque "differe du fond", ferme pour boucher le texte, puis plus grande
     * composante.
     */
    private static boolean[][] composanteCarte(BufferedImage g, int fond, double[] echelleSortie) {
        double s = Math.min(1.0, (double) TAILLE_DETECTION / Math.max(g.getWidth(), g.getHeight()));
        BufferedImage p = s < 1 ? redimensionner(g, (int) (g.getWidth() * s), (int) (g.getHeight() * s)) : g;
        echelleSortie[0] = s;
        int w = p.getWidth(), h = p.getHeight();
        var r = p.getRaster();
        boolean[][] m = new boolean[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                m[y][x] = Math.abs(r.getSample(x, y, 0) - fond) > 18;
            }
        }
        int k = Math.max(7, w / 60);
        m = eroder(dilater(m, k), k);
        boolean[][] vu = new boolean[h][w];
        List<int[]> meilleure = List.of();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (m[y][x] && !vu[y][x]) {
                    List<int[]> comp = new ArrayList<>();
                    ArrayDeque<int[]> pile = new ArrayDeque<>();
                    pile.push(new int[] { x, y });
                    vu[y][x] = true;
                    while (!pile.isEmpty()) {
                        int[] c = pile.pop();
                        comp.add(c);
                        int[][] voisins = { { c[0] + 1, c[1] }, { c[0] - 1, c[1] }, { c[0], c[1] + 1 },
                                { c[0], c[1] - 1 } };
                        for (int[] v : voisins) {
                            if (v[0] >= 0 && v[1] >= 0 && v[0] < w && v[1] < h && m[v[1]][v[0]] && !vu[v[1]][v[0]]) {
                                vu[v[1]][v[0]] = true;
                                pile.push(v);
                            }
                        }
                    }
                    if (comp.size() > meilleure.size()) {
                        meilleure = comp;
                    }
                }
            }
        }
        double aire = (double) w * h;
        if (meilleure.size() < 0.03 * aire || meilleure.size() > 0.97 * aire) {
            return null;
        }
        boolean[][] res = new boolean[h][w];
        for (int[] c : meilleure) {
            res[c[1]][c[0]] = true;
        }
        return res;
    }

    /**
     * Angle (degres) du grand axe de la carte, par les moments de la composante.
     */
    private static double angleCarte(BufferedImage g, int fond) {
        double[] s = new double[1];
        boolean[][] c = composanteCarte(g, fond, s);
        if (c == null) {
            return 0;
        }
        double n = 0, mx = 0, my = 0;
        for (int y = 0; y < c.length; y++)
            for (int x = 0; x < c[0].length; x++)
                if (c[y][x]) {
                    n++;
                    mx += x;
                    my += y;
                }
        mx /= n;
        my /= n;
        double mu20 = 0, mu02 = 0, mu11 = 0;
        for (int y = 0; y < c.length; y++) {
            for (int x = 0; x < c[0].length; x++) {
                if (c[y][x]) {
                    mu20 += (x - mx) * (x - mx);
                    mu02 += (y - my) * (y - my);
                    mu11 += (x - mx) * (y - my);
                }
            }
        }
        double a = Math.toDegrees(0.5 * Math.atan2(2 * mu11, mu20 - mu02));
        return Math.abs(a) <= 15 ? a : 0;
    }

    /**
     * Boite englobante de la carte dans l'image pleine resolution, ou null si la
     * carte remplit l'image.
     */
    private static int[] boiteCarte(BufferedImage g, int fond) {
        double[] s = new double[1];
        boolean[][] c = composanteCarte(g, fond, s);
        if (c == null) {
            return null;
        }
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = -1, y1 = -1;
        long n = 0;
        for (int y = 0; y < c.length; y++) {
            for (int x = 0; x < c[0].length; x++) {
                if (c[y][x]) {
                    n++;
                    x0 = Math.min(x0, x);
                    y0 = Math.min(y0, y);
                    x1 = Math.max(x1, x);
                    y1 = Math.max(y1, y);
                }
            }
        }
        double ratio = (double) (x1 - x0) / Math.max(1, y1 - y0);
        double plein = (double) n / ((x1 - x0 + 1L) * (y1 - y0 + 1L));
        if (ratio < 1.35 || ratio > 1.85 || plein < 0.7) {
            return null;
        }
        int X0 = (int) (x0 / s[0]), Y0 = (int) (y0 / s[0]);
        int X1 = Math.min(g.getWidth(), (int) ((x1 + 1) / s[0])), Y1 = Math.min(g.getHeight(), (int) ((y1 + 1) / s[0]));
        return new int[] { X0, Y0, X1, Y1 };
    }

    private static boolean[][] dilater(boolean[][] m, int k) {
        return morpho(m, k, true);
    }

    private static boolean[][] eroder(boolean[][] m, int k) {
        return morpho(m, k, false);
    }

    /** Dilatation / erosion carree par image integrale. */
    private static boolean[][] morpho(boolean[][] m, int k, boolean dilatation) {
        int h = m.length, w = m[0].length, r = k / 2;
        int[][] ii = new int[h + 1][w + 1];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                ii[y + 1][x + 1] = (m[y][x] ? 1 : 0) + ii[y][x + 1] + ii[y + 1][x] - ii[y][x];
            }
        }
        boolean[][] out = new boolean[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int ya = Math.max(0, y - r), yb = Math.min(h, y + r + 1), xa = Math.max(0, x - r),
                        xb = Math.min(w, x + r + 1);
                int somme = ii[yb][xb] - ii[ya][xb] - ii[yb][xa] + ii[ya][xa];
                out[y][x] = dilatation ? somme > 0 : somme == (yb - ya) * (xb - xa);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ lignes de
    // texte

    /**
     * Lignes de texte d'une zone (haut, bas) : binarisation d'Otsu, ouverture 2x2
     * pour effacer
     * les fines guilloches du fond, puis projection horizontale.
     */
    static List<int[]> lignes(BufferedImage zone) {
        int w = zone.getWidth(), h = zone.getHeight();
        int seuilOtsu = otsu(zone);
        var r = zone.getRaster();
        boolean[][] encre = new boolean[h][w];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                encre[y][x] = r.getSample(x, y, 0) <= seuilOtsu;
        encre = dilater(eroder(encre, 2), 2);
        double seuil = Math.max(4, 0.02 * w);
        List<int[]> res = new ArrayList<>();
        int debut = -1;
        for (int y = 0; y <= h; y++) {
            int n = 0;
            if (y < h)
                for (int x = 0; x < w; x++)
                    if (encre[y][x])
                        n++;
            if (n > seuil && debut < 0) {
                debut = y;
            } else if (n <= seuil && debut >= 0) {
                if (y - debut >= 12)
                    res.add(new int[] { debut, y });
                debut = -1;
            }
        }
        return res;
    }

    static int otsu(BufferedImage g) {
        int[] histo = new int[256];
        var r = g.getRaster();
        for (int y = 0; y < g.getHeight(); y++)
            for (int x = 0; x < g.getWidth(); x++)
                histo[r.getSample(x, y, 0)]++;
        long total = (long) g.getWidth() * g.getHeight();
        double somme = 0;
        for (int i = 0; i < 256; i++)
            somme += (double) i * histo[i];
        double sB = 0, max = 0;
        long wB = 0;
        int seuil = 128;
        for (int t = 0; t < 256; t++) {
            wB += histo[t];
            if (wB == 0)
                continue;
            long wF = total - wB;
            if (wF == 0)
                break;
            sB += (double) t * histo[t];
            double mB = sB / wB, mF = (somme - sB) / wF;
            double entre = (double) wB * wF * (mB - mF) * (mB - mF);
            if (entre > max) {
                max = entre;
                seuil = t;
            }
        }
        return seuil;
    }

    // ------------------------------------------------------------------ outils

    static BufferedImage zone(BufferedImage carte, double x0, double y0, double x1, double y1) {
        int a = (int) Math.max(0, x0), b = (int) Math.max(0, y0);
        int c = (int) Math.min(carte.getWidth(), x1), d = (int) Math.min(carte.getHeight(), y1);
        return carte.getSubimage(a, b, Math.max(1, c - a), Math.max(1, d - b));
    }

    static BufferedImage agrandir(BufferedImage src, double facteur) {
        if (facteur == 1)
            return src;
        return redimensionner(src, (int) Math.round(src.getWidth() * facteur),
                (int) Math.round(src.getHeight() * facteur));
    }

    static BufferedImage gris(BufferedImage src) {
        BufferedImage g = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g2 = g.createGraphics();
        g2.drawImage(src, 0, 0, null);
        g2.dispose();
        return g;
    }

    static BufferedImage redimensionner(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src, 0, 0, out.getWidth(), out.getHeight(), null);
        g.dispose();
        return out;
    }

    private static BufferedImage rotation(BufferedImage src, double degres, int fond) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = out.createGraphics();
        g.setColor(new Color(fond, fond, fond));
        g.fillRect(0, 0, src.getWidth(), src.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.rotate(Math.toRadians(degres), src.getWidth() / 2.0, src.getHeight() / 2.0);
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    /** Etire le contraste entre les centiles 1 % et 99 %. */
    static BufferedImage etirer(BufferedImage g) {
        var r = g.getRaster();
        int w = g.getWidth(), h = g.getHeight();
        int[] v = new int[w * h];
        for (int y = 0, i = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                v[i++] = r.getSample(x, y, 0);
        int[] tri = v.clone();
        Arrays.sort(tri);
        int bas = tri[(int) (tri.length * 0.01)], haut = tri[(int) (tri.length * 0.99) - 1];
        if (haut - bas < 10)
            return g;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        WritableRaster o = out.getRaster();
        for (int y = 0, i = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                o.setSample(x, y, 0, Math.clamp((v[i++] - bas) * 255 / (haut - bas), 0, 255));
            }
        }
        return out;
    }
}