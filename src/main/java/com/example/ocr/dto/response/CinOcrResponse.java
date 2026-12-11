package com.example.ocr.dto.response;

import java.util.List;
import com.example.ocr.service.LectureCin;
import com.example.ocr.service.StatutLecture;

/**
 * Reponse de {@code POST /cin}, utilisee par le front pour pre-remplir le formulaire.
 *
 * @param cin     numero de CIN lu, ou null
 * @param nom     nom lu, ou null
 * @param prenom  prenom lu, ou null
 * @param statut  CIN_CONFIRMEE, A_VERIFIER ou ILLISIBLE
 * @param alertes messages a afficher a l'agent
 * @param dureeMs temps de traitement
 */
public record CinOcrResponse(
        String cin,
        String nom,
        String prenom,
        StatutLecture statut,
        List<String> alertes,
        long dureeMs) {

    public static CinOcrResponse depuis(LectureCin l) {
        return new CinOcrResponse(l.cin(), l.nom(), l.prenom(), l.statut(), l.alertes(), l.dureeMs());
    }
}