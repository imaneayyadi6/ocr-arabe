package com.example.ocr.recto;

/** Un bloc de texte trouve sur la carte, avec sa lecture, la confiance (0 a 1) et sa position en pixels. */
public record BlocTexte(String texte, double score, int x1, int y1, int x2, int y2) {
}