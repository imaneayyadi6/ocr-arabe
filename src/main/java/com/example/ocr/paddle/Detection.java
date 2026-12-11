package com.example.ocr.paddle;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Detection des blocs de texte (modele DB de PaddleOCR) : preparation de l'image et lecture
 * de la carte de probabilites renvoyee par le modele. Java pur, reprend le post-traitement de PaddleOCR.
 */
final class Detection {

    static final double SEUIL = 0.3;
    static final double SEUIL_BOITE = 0.6;
    static final double EXPANSION = 1.5;
    private static final int MAX_CANDIDATS = 1000;
    private static final float[] MOYENNE_BGR = {0.485f, 0.456f, 0.406f};
    private static final float[] ECART_BGR = {0.229f, 0.224f, 0.225f};

    private Detection() {
    }

    /** Image preparee pour le modele : CHW, canaux B, G, R normalises, cotes multiples de 32. */
    record Entree(float[] donnees, int hauteur, int largeur) {
    }

    static Entree preparer(BufferedImage rgb, int coteMax) {
        int h = rgb.getHeight(), w = rgb.getWidth();
        double ratio = Math.max(h, w) > coteMax ? (double) coteMax / Math.max(h, w) : 1.0;
        int rh = Math.max(32, (int) Math.round(h * ratio / 32) * 32);
        int rw = Math.max(32, (int) Math.round(w * ratio / 32) * 32);
        BufferedImage r = redimensionner(rgb, rw, rh);
        float[] d = new float[3 * rh * rw];
        int plan = rh * rw;
        for (int y = 0; y < rh; y++) {
            for (int x = 0; x < rw; x++) {
                int p = r.getRGB(x, y), i = y * rw + x;
                float rr = ((p >> 16) & 0xff) / 255f, gg = ((p >> 8) & 0xff) / 255f, bb = (p & 0xff) / 255f;
                d[i] = (bb - MOYENNE_BGR[0]) / ECART_BGR[0];
                d[plan + i] = (gg - MOYENNE_BGR[1]) / ECART_BGR[1];
                d[2 * plan + i] = (rr - MOYENNE_BGR[2]) / ECART_BGR[2];
            }
        }
        return new Entree(d, rh, rw);
    }

    /**
     * Boites des blocs de texte a partir de la carte de probabilites (h x w), ramenees a la taille
     * de l'image d'origine. Triees de haut en bas.
     */
    static List<Boite> boites(float[] proba, int h, int w, int largeurSource, int hauteurSource) {
        int[] etiquettes = new int[h * w];
        Arrays.fill(etiquettes, -1);
        int[] pile = new int[h * w];
        List<Boite> res = new ArrayList<>();
        int candidats = 0;
        for (int depart = 0; depart < h * w && candidats < MAX_CANDIDATS; depart++) {
            if (proba[depart] <= SEUIL || etiquettes[depart] >= 0) {
                continue;
            }
            candidats++;
            // Composante connexe (8 voisins) ; on garde ses pixels de bord pour l'enveloppe convexe
            List<double[]> bord = new ArrayList<>();
            int sommet = 0;
            pile[sommet++] = depart;
            etiquettes[depart] = candidats;
            while (sommet > 0) {
                int c = pile[--sommet], cx = c % w, cy = c / w;
                boolean estBord = false;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dy == 0) continue;
                        int nx = cx + dx, ny = cy + dy;
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h || proba[ny * w + nx] <= SEUIL) {
                            estBord = true;
                            continue;
                        }
                        int n = ny * w + nx;
                        if (etiquettes[n] < 0) {
                            etiquettes[n] = candidats;
                            pile[sommet++] = n;
                        }
                    }
                }
                if (estBord) bord.add(new double[]{cx, cy});
            }
            Rectangle r = rectangleMinimal(enveloppe(bord));
            if (r == null || Math.min(r.l, r.h) < 3) continue;
            double score = scoreMoyen(proba, h, w, r);
            if (score < SEUIL_BOITE) continue;
            double dist = r.l * r.h * EXPANSION / (2 * (r.l + r.h));
            Rectangle e = new Rectangle(r.cx, r.cy, r.l + 2 * dist, r.h + 2 * dist, r.ux, r.uy);
            if (Math.min(e.l, e.h) < 5) continue;
            Boite b = versSource(e, w, h, largeurSource, hauteurSource, score);
            if (b != null) res.add(b);
        }
        res.sort(Comparator.comparingInt(Boite::y1).thenComparingInt(Boite::x1));
        return res;
    }

    /** Rectangle oriente : centre, longueur selon u, hauteur selon v = (-uy, ux). */
    record Rectangle(double cx, double cy, double l, double h, double ux, double uy) {
    }

    /** Enveloppe convexe (chaine monotone d'Andrew). */
    static List<double[]> enveloppe(List<double[]> pts) {
        if (pts.size() < 3) return pts;
        List<double[]> p = new ArrayList<>(pts);
        p.sort(Comparator.<double[]>comparingDouble(a -> a[0]).thenComparingDouble(a -> a[1]));
        double[][] env = new double[2 * p.size()][];
        int k = 0;
        for (double[] q : p) {
            while (k >= 2 && croix(env[k - 2], env[k - 1], q) <= 0) k--;
            env[k++] = q;
        }
        for (int i = p.size() - 2, t = k + 1; i >= 0; i--) {
            double[] q = p.get(i);
            while (k >= t && croix(env[k - 2], env[k - 1], q) <= 0) k--;
            env[k++] = q;
        }
        return new ArrayList<>(Arrays.asList(env).subList(0, Math.max(1, k - 1)));
    }

    private static double croix(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    /** Rectangle d'aire minimale contenant l'enveloppe (methode des pieds a coulisse tournants). */
    static Rectangle rectangleMinimal(List<double[]> env) {
        if (env.isEmpty()) return null;
        if (env.size() == 1) return new Rectangle(env.get(0)[0], env.get(0)[1], 0, 0, 1, 0);
        Rectangle meilleur = null;
        double aireMin = Double.MAX_VALUE;
        for (int i = 0; i < env.size(); i++) {
            double[] a = env.get(i), b = env.get((i + 1) % env.size());
            double dx = b[0] - a[0], dy = b[1] - a[1], n = Math.hypot(dx, dy);
            if (n == 0) continue;
            double ux = dx / n, uy = dy / n, vx = -uy, vy = ux;
            double minU = Double.MAX_VALUE, maxU = -Double.MAX_VALUE, minV = Double.MAX_VALUE, maxV = -Double.MAX_VALUE;
            for (double[] q : env) {
                double pu = q[0] * ux + q[1] * uy, pv = q[0] * vx + q[1] * vy;
                minU = Math.min(minU, pu); maxU = Math.max(maxU, pu);
                minV = Math.min(minV, pv); maxV = Math.max(maxV, pv);
            }
            double aire = (maxU - minU) * (maxV - minV);
            if (aire < aireMin) {
                aireMin = aire;
                double mu = (minU + maxU) / 2, mv = (minV + maxV) / 2;
                meilleur = new Rectangle(mu * ux + mv * vx, mu * uy + mv * vy, maxU - minU, maxV - minV, ux, uy);
            }
        }
        if (meilleur == null) return null;
        // On oriente le rectangle "en largeur" (axe u proche de l'horizontale)
        if (Math.abs(meilleur.uy) > Math.abs(meilleur.ux)) {
            meilleur = new Rectangle(meilleur.cx, meilleur.cy, meilleur.h, meilleur.l, meilleur.uy, -meilleur.ux);
        }
        if (meilleur.ux < 0) {
            meilleur = new Rectangle(meilleur.cx, meilleur.cy, meilleur.l, meilleur.h, -meilleur.ux, -meilleur.uy);
        }
        return meilleur;
    }

    /** Probabilite moyenne a l'interieur du rectangle (comme le mode "fast" de PaddleOCR). */
    private static double scoreMoyen(float[] proba, int h, int w, Rectangle r) {
        double vx = -r.uy, vy = r.ux, demiL = r.l / 2 + 0.5, demiH = r.h / 2 + 0.5;
        double ex = Math.abs(r.ux) * demiL + Math.abs(vx) * demiH, ey = Math.abs(r.uy) * demiL + Math.abs(vy) * demiH;
        int x0 = Math.max(0, (int) Math.floor(r.cx - ex)), x1 = Math.min(w - 1, (int) Math.ceil(r.cx + ex));
        int y0 = Math.max(0, (int) Math.floor(r.cy - ey)), y1 = Math.min(h - 1, (int) Math.ceil(r.cy + ey));
        double somme = 0;
        int n = 0;
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                double px = x - r.cx, py = y - r.cy;
                if (Math.abs(px * r.ux + py * r.uy) <= demiL && Math.abs(px * vx + py * vy) <= demiH) {
                    somme += proba[y * w + x];
                    n++;
                }
            }
        }
        return n == 0 ? 0 : somme / n;
    }

    private static Boite versSource(Rectangle r, int w, int h, int ls, int hs, double score) {
        double vx = -r.uy, vy = r.ux, a = r.l / 2, b = r.h / 2;
        double[][] coins = {
                {r.cx - r.ux * a - vx * b, r.cy - r.uy * a - vy * b},   // haut-gauche
                {r.cx + r.ux * a - vx * b, r.cy + r.uy * a - vy * b},   // haut-droit
                {r.cx + r.ux * a + vx * b, r.cy + r.uy * a + vy * b},   // bas-droit
                {r.cx - r.ux * a + vx * b, r.cy - r.uy * a + vy * b}};  // bas-gauche
        double[] xs = new double[4], ys = new double[4];
        for (int i = 0; i < 4; i++) {
            xs[i] = Math.clamp(Math.round(coins[i][0] / w * ls), 0, ls - 1);
            ys[i] = Math.clamp(Math.round(coins[i][1] / h * hs), 0, hs - 1);
        }
        Boite boite = new Boite(xs, ys, score);
        if (Math.hypot(xs[1] - xs[0], ys[1] - ys[0]) <= 3 || Math.hypot(xs[3] - xs[0], ys[3] - ys[0]) <= 3) {
            return null;
        }
        return boite;
    }

    /**
     * Decoupe le bloc dans l'image d'origine et le remet a plat (interpolation bilineaire).
     * Un bloc vertical (hauteur >= 1,5 x largeur) est tourne d'un quart de tour, comme dans PaddleOCR.
     */
    static BufferedImage decouper(BufferedImage src, Boite b) {
        double[] xs = b.xs(), ys = b.ys();
        int l = (int) Math.max(1, Math.max(Math.hypot(xs[1] - xs[0], ys[1] - ys[0]), Math.hypot(xs[2] - xs[3], ys[2] - ys[3])));
        int h = (int) Math.max(1, Math.max(Math.hypot(xs[3] - xs[0], ys[3] - ys[0]), Math.hypot(xs[2] - xs[1], ys[2] - ys[1])));
        BufferedImage out = new BufferedImage(l, h, BufferedImage.TYPE_INT_RGB);
        for (int v = 0; v < h; v++) {
            double bv = (v + 0.5) / h;
            for (int u = 0; u < l; u++) {
                double a = (u + 0.5) / l;
                double sx = (1 - a) * (1 - bv) * xs[0] + a * (1 - bv) * xs[1] + a * bv * xs[2] + (1 - a) * bv * xs[3];
                double sy = (1 - a) * (1 - bv) * ys[0] + a * (1 - bv) * ys[1] + a * bv * ys[2] + (1 - a) * bv * ys[3];
                out.setRGB(u, v, bilineaire(src, sx - 0.5, sy - 0.5));
            }
        }
        return (double) h / l >= 1.5 ? quartDeTourGauche(out) : out;
    }

    private static int bilineaire(BufferedImage src, double x, double y) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        double fx = x - x0, fy = y - y0;
        int[] c00 = canaux(src, x0, y0), c10 = canaux(src, x0 + 1, y0), c01 = canaux(src, x0, y0 + 1), c11 = canaux(src, x0 + 1, y0 + 1);
        int p = 0;
        for (int k = 0; k < 3; k++) {
            double v = (1 - fx) * (1 - fy) * c00[k] + fx * (1 - fy) * c10[k] + (1 - fx) * fy * c01[k] + fx * fy * c11[k];
            p = (p << 8) | Math.clamp((int) Math.round(v), 0, 255);
        }
        return p;
    }

    private static int[] canaux(BufferedImage src, int x, int y) {
        int p = src.getRGB(Math.clamp(x, 0, src.getWidth() - 1), Math.clamp(y, 0, src.getHeight() - 1));
        return new int[]{(p >> 16) & 0xff, (p >> 8) & 0xff, p & 0xff};
    }

    /** Equivalent de numpy.rot90 : quart de tour dans le sens inverse des aiguilles d'une montre. */
    static BufferedImage quartDeTourGauche(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        BufferedImage out = new BufferedImage(h, w, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(y, w - 1 - x, src.getRGB(x, y));
            }
        }
        return out;
    }

    static BufferedImage redimensionner(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }
}
