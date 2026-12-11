package com.example.ocr.engine;

import java.awt.image.BufferedImage;

/**
 * Moteur de reconnaissance de caracteres : transforme une image en texte brut.
 *
 * <p>Interface separee pour pouvoir tester le service sans Tesseract
 * (on lui donne un faux moteur qui renvoie un texte choisi).
 */
public interface OcrEngine {

    /**
     * Lit le texte de l'image.
     *
     * @throws MoteurOcrException si le moteur ne fonctionne pas (installation, memoire...)
     */
    String lire(BufferedImage image);
}