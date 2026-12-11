package com.example.ocr.service;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.engine.MoteurOcrException;
import com.example.ocr.engine.OcrEngine;
import com.example.ocr.image.ImageLoader;
import org.springframework.stereotype.Component;

/**
 * Un seul passage rapide de Tesseract pour savoir si la photo montre le verso :
 * seul le verso porte la MRZ (beaucoup de "<", et IDMAR au debut).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DetecteurVerso {

    static final int COTE_MAX = 1600;
    static final int CHEVRONS_MIN = 10;

    private final OcrEngine moteur;

    public boolean estUnVerso(byte[] contenu) {
        long debut = System.nanoTime();
        BufferedImage image = reduire(ImageLoader.charger(contenu), COTE_MAX);
        String texte;
        try {
            texte = moteur.lire(image);
        } catch (MoteurOcrException e) {
            log.warn("Detection de la face impossible, on lit comme un recto");
            return false;
        }
        String propre = nettoyer(texte);
        long chevrons = propre.chars().filter(c -> c == '<').count();
        boolean idmar = propre.contains("IDMAR");
        boolean verso = idmar || chevrons >= CHEVRONS_MIN;
        // Que des compteurs : rien de ce qui est lu sur la carte n'est journalise.
        log.info("Detection de la face : verso={}, chevrons={}, idmar={}, duree={} ms",
                verso, chevrons, idmar, (System.nanoTime() - debut) / 1_000_000L);
        return verso;
    }

    static boolean contientMrz(String texte) {
        String propre = nettoyer(texte);
        return propre.contains("IDMAR") || propre.chars().filter(c -> c == '<').count() >= CHEVRONS_MIN;
    }

    // Tesseract rend parfois "<<" sous la forme d'un guillemet « ou d'un ‹.
    private static String nettoyer(String texte) {
        if (texte == null) {
            return "";
        }
        return texte.toUpperCase()
                .replace(" ", "")
                .replace("«", "<<")
                .replace("‹", "<");
    }

    // Une photo de telephone fait souvent 4000 px : Tesseract irait 5 a 10 fois moins vite.
    static BufferedImage reduire(BufferedImage image, int coteMax) {
        int cote = Math.max(image.getWidth(), image.getHeight());
        if (cote <= coteMax) {
            return image;
        }
        double f = (double) coteMax / cote;
        int largeur = Math.max(1, (int) Math.round(image.getWidth() * f));
        int hauteur = Math.max(1, (int) Math.round(image.getHeight() * f));
        BufferedImage petite = new BufferedImage(largeur, hauteur, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = petite.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image, 0, 0, largeur, hauteur, null);
        g.dispose();
        return petite;
    }
}