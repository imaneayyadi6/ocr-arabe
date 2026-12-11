package com.example.ocr.image;

/**
 * Le fichier envoye ne peut pas etre transforme en image (format refuse, fichier abime,
 * image trop grande...). Le message est destine a l'agent : il ne contient aucune donnee
 * personnelle.
 */
public class FichierNonLisibleException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public FichierNonLisibleException(String message) {
        super(message);
    }

    public FichierNonLisibleException(String message, Throwable cause) {
        super(message, cause);
    }
}