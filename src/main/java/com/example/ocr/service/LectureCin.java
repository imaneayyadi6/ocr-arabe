package com.example.ocr.service;

import java.util.List;

/**
 * Resultat final de la lecture d'une CIN, renvoye au front pour pre-remplir le formulaire.
 *
 * @param cin     numero de CIN lu, ou null
 * @param nom     nom lu, ou null
 * @param prenom  prenom lu, ou null
 * @param statut  niveau de confiance (voir {@link StatutLecture})
 * @param alertes messages pour l'agent (jamais de donnee personnelle)
 * @param dureeMs temps de traitement
 */
public record LectureCin(
        String cin,
        String nom,
        String prenom,
        StatutLecture statut,
        List<String> alertes,
        long dureeMs) {

    public LectureCin {
        alertes = List.copyOf(alertes);
    }
}