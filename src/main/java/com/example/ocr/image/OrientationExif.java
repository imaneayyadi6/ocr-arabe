package com.example.ocr.image;

import java.awt.image.BufferedImage;

public final class OrientationExif {

    private OrientationExif() {
    }

    public static int lire(byte[] contenu) {
        try {
            return lireSansControle(contenu);
        } catch (RuntimeException e) {
            return 1;
        }
    }

    public static BufferedImage redresser(BufferedImage image, int orientation) {
        if (orientation < 2 || orientation > 8) {
            return image;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        boolean echange = orientation >= 5;
        int largeur = echange ? h : w;
        int hauteur = echange ? w : h;
        int[] source = image.getRGB(0, 0, w, h, null, 0, w);
        int[] cible = new int[source.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int dx;
                int dy;
                switch (orientation) {
                    case 2 -> { dx = w - 1 - x; dy = y; }
                    case 3 -> { dx = w - 1 - x; dy = h - 1 - y; }
                    case 4 -> { dx = x; dy = h - 1 - y; }
                    case 5 -> { dx = y; dy = x; }
                    case 6 -> { dx = h - 1 - y; dy = x; }
                    case 7 -> { dx = h - 1 - y; dy = w - 1 - x; }
                    default -> { dx = y; dy = w - 1 - x; }
                }
                cible[dy * largeur + dx] = source[y * w + x];
            }
        }
        int type = image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage resultat = new BufferedImage(largeur, hauteur, type);
        resultat.setRGB(0, 0, largeur, hauteur, cible, 0, largeur);
        return resultat;
    }

    private static int lireSansControle(byte[] c) {
        if (c == null || c.length < 4 || (c[0] & 0xFF) != 0xFF || (c[1] & 0xFF) != 0xD8) {
            return 1;
        }
        int i = 2;
        while (i + 4 <= c.length) {
            if ((c[i] & 0xFF) != 0xFF) {
                return 1;
            }
            int marqueur = c[i + 1] & 0xFF;
            if (marqueur == 0xDA || marqueur == 0xD9) {
                return 1;
            }
            int longueur = u16(c, i + 2, true);
            if (marqueur == 0xE1 && longueur >= 8 && i + 10 <= c.length && estExif(c, i + 4)) {
                return orientationTiff(c, i + 10, Math.min(c.length, i + 2 + longueur));
            }
            i += 2 + longueur;
        }
        return 1;
    }

    private static boolean estExif(byte[] c, int p) {
        return c[p] == 'E' && c[p + 1] == 'x' && c[p + 2] == 'i' && c[p + 3] == 'f' && c[p + 4] == 0 && c[p + 5] == 0;
    }

    private static int orientationTiff(byte[] c, int debut, int fin) {
        boolean grosBoutiste;
        if (c[debut] == 'M' && c[debut + 1] == 'M') {
            grosBoutiste = true;
        } else if (c[debut] == 'I' && c[debut + 1] == 'I') {
            grosBoutiste = false;
        } else {
            return 1;
        }
        long decalage = u32(c, debut + 4, grosBoutiste);
        if (decalage < 8 || debut + decalage + 2 > fin) {
            return 1;
        }
        int ifd = debut + (int) decalage;
        int entrees = u16(c, ifd, grosBoutiste);
        for (int k = 0; k < entrees; k++) {
            int e = ifd + 2 + 12 * k;
            if (e + 12 > fin) {
                return 1;
            }
            if (u16(c, e, grosBoutiste) == 0x0112) {
                int valeur = u16(c, e + 8, grosBoutiste);
                return valeur >= 1 && valeur <= 8 ? valeur : 1;
            }
        }
        return 1;
    }

    private static int u16(byte[] c, int p, boolean grosBoutiste) {
        int a = c[p] & 0xFF;
        int b = c[p + 1] & 0xFF;
        return grosBoutiste ? (a << 8) | b : (b << 8) | a;
    }

    private static long u32(byte[] c, int p, boolean grosBoutiste) {
        long a = c[p] & 0xFF;
        long b = c[p + 1] & 0xFF;
        long d = c[p + 2] & 0xFF;
        long e = c[p + 3] & 0xFF;
        return grosBoutiste ? (a << 24) | (b << 16) | (d << 8) | e : (e << 24) | (d << 16) | (b << 8) | a;
    }
}