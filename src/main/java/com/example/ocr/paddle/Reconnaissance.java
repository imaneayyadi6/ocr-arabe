package com.example.ocr.paddle;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;


final class Reconnaissance {

    static final int HAUTEUR = 48;
    private static final int LARGEUR_MIN = 320;
    private static final int LARGEUR_MAX = 3200;

    private Reconnaissance() {
    }

    record Entree(float[] donnees, int largeur) {
    }

    record TexteLu(String texte, double score) {
    }

    static Entree preparer(BufferedImage bloc) {
        double ratio = (double) bloc.getWidth() / Math.max(1, bloc.getHeight());
        int largeur = Math.min(LARGEUR_MAX, Math.max(LARGEUR_MIN, (int) (HAUTEUR * ratio)));
        int utile = Math.max(1, Math.min(largeur, (int) Math.ceil(HAUTEUR * ratio)));
        BufferedImage r = Detection.redimensionner(bloc, utile, HAUTEUR);
        float[] d = new float[3 * HAUTEUR * largeur];
        int plan = HAUTEUR * largeur;
        for (int y = 0; y < HAUTEUR; y++) {
            for (int x = 0; x < utile; x++) {
                int p = r.getRGB(x, y), i = y * largeur + x;
                d[i] = ((p & 0xff) / 255f - 0.5f) / 0.5f;
                d[plan + i] = (((p >> 8) & 0xff) / 255f - 0.5f) / 0.5f;
                d[2 * plan + i] = (((p >> 16) & 0xff) / 255f - 0.5f) / 0.5f;
            }
        }
        return new Entree(d, largeur);
    }

   
    static List<String> dictionnaire(List<String> caracteres) {
        List<String> d = new ArrayList<>(caracteres.size() + 2);
        d.add("blank");
        d.addAll(caracteres);
        d.add(" ");
        return d;
    }

    
    static TexteLu decoder(float[] sortie, int pas, int classes, List<String> dictionnaire) {
        StringBuilder sb = new StringBuilder();
        double somme = 0;
        int n = 0, precedent = -1;
        for (int t = 0; t < pas; t++) {
            int meilleur = 0;
            float max = -Float.MAX_VALUE;
            for (int c = 0; c < classes; c++) {
                float v = sortie[t * classes + c];
                if (v > max) {
                    max = v;
                    meilleur = c;
                }
            }
            if (meilleur != 0 && meilleur != precedent && meilleur < dictionnaire.size()) {
                sb.append(dictionnaire.get(meilleur));
                somme += max;
                n++;
            }
            precedent = meilleur;
        }
        return new TexteLu(sb.toString(), n == 0 ? 0 : somme / n);
    }
}