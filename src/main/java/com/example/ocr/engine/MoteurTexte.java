package com.example.ocr.engine;

import java.awt.image.BufferedImage;
import java.util.List;
import com.example.ocr.recto.MotLu;

/**
 * Lecture de texte libre (recto de la CIN), par opposition a la MRZ.
 * Interface separee de {@link OcrEngine} pour pouvoir tester sans Tesseract.
 */
public interface MoteurTexte {

    /** Lit une seule ligne de texte (image deja decoupee sur la ligne). */
    String lireLigne(BufferedImage image, String langue);

    /**
     * Lit les mots disperses d'une image, avec leur position (pour reperer les
     * ancres).
     */
    List<MotLu> lireMots(BufferedImage image, String langue);

    /** Vrai si le modele de cette langue est installe (ex. "eng"). */
    boolean langueDisponible(String langue);
}