package com.example.ocr.paddle;

/**
 * Boite d'un bloc de texte detecte : 4 coins (haut-gauche, haut-droit, bas-droit, bas-gauche),
 * en pixels de l'image d'origine. La boite peut etre legerement penchee.
 */
public record Boite(double[] xs, double[] ys, double score) {

    public int x1() {
        return (int) Math.round(Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3])));
    }

    public int x2() {
        return (int) Math.round(Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3])));
    }

    public int y1() {
        return (int) Math.round(Math.min(Math.min(ys[0], ys[1]), Math.min(ys[2], ys[3])));
    }

    public int y2() {
        return (int) Math.round(Math.max(Math.max(ys[0], ys[1]), Math.max(ys[2], ys[3])));
    }
}
