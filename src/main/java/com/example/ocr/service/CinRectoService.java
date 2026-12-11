package com.example.ocr.service;

import com.example.ocr.dto.response.CinRectoResponse;

/**
 * Lecture du RECTO de la CIN : prenom et nom et numero de CIN.
 */
public interface CinRectoService {

    /**
     * @param contenu photo ou scan du recto (JPEG, PNG, BMP, TIFF, WEBP ou PDF)
     * @throws com.example.ocr.image.FichierNonLisibleException fichier refuse
     *                                                               ou abime
     * @throws com.example.ocr.engine.MoteurOcrException        panne du moteur
     *                                                               OCR
     */
    CinRectoResponse lire(byte[] contenu);
}