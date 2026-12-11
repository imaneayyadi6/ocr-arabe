package com.example.ocr.recto;

public record MotLu(String texte, int x, int y, int largeur, int hauteur) {

    public double centreY() {
        return y + hauteur / 2.0;
    }
}