package com.example.ocr.dto.response;

import java.util.List;
import com.example.ocr.service.StatutLecture;

/**
 * Reponse de {@code POST /cin/recto}. Chaque champ est null s'il n'a pas pu
 * etre lu.
 *
 * @param nomArabe    nom en arabe (modele arabe de PaddleOCR, controle avec le nom en francais), ou null
 * @param prenomArabe prenom en arabe (modele arabe de PaddleOCR, controle avec le nom en francais), ou null
 * @param statut      A_VERIFIER (au moins un champ lu) ou ILLISIBLE
 */
public record CinRectoResponse(
        String cin,
        String nom,
        String prenom,
        String nomArabe,
        String prenomArabe,
        StatutLecture statut,
        List<String> alertes,
        long dureeMs) {

    public CinRectoResponse {
        alertes = List.copyOf(alertes);
    }

    /** Sans nom ni prenom en arabe. */
    public CinRectoResponse(String cin, String nom, String prenom, StatutLecture statut, List<String> alertes,
            long dureeMs) {
        this(cin, nom, prenom, null, null, statut, alertes, dureeMs);
    }
}
