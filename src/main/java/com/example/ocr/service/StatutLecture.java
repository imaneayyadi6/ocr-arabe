package com.example.ocr.service;

/**
 * Ce que le front doit faire du resultat. Dans tous les cas, l'agent relit
 * avant d'enregistrer.
 */
public enum StatutLecture {

    /**
     * CIN garantie par les chiffres de controle de la MRZ ; nom et prenom lus mais
     * a relire
     * (ils n'ont pas de chiffre de controle).
     */
    CIN_CONFIRMEE,
    /**
     * Lecture partielle ou non garantie : champs pre-remplis et signales a l'agent.
     */
    A_VERIFIER,
    /** Rien d'exploitable : l'agent saisit a la main (ou reprend une photo). */
    ILLISIBLE
}