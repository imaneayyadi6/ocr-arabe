package com.example.ocr.engine;

/**
 * Le moteur OCR n'a pas pu fonctionner : probleme technique cote serveur,
 * pas un probleme de la photo envoyee.
 */
public class MoteurOcrException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public MoteurOcrException(String message, Throwable cause) {
        super(message, cause);
    }
}