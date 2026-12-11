package com.example.ocr.service;

/**
 * Lecture des informations d'une CIN marocaine a partir de la photo ou du scan
 * de son verso.
 */
public interface CinOcrService {

    /**
     * Lit la CIN, le nom et le prenom dans la MRZ.
     *
     * @param contenu fichier envoye (JPEG, PNG, BMP, TIFF, WEBP ou PDF)
     * @throws com.example.ocr.image.FichierNonLisibleException fichier refuse
     *                                                               ou abime
     * @throws com.example.ocr.engine.MoteurOcrException        panne du moteur
     *                                                               OCR
     */
    LectureCin lire(byte[] contenu);
}