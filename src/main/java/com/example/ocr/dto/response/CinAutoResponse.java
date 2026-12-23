package com.example.ocr.dto.response;

import java.util.List;
import com.example.ocr.service.LectureCin;
import com.example.ocr.service.StatutLecture;

/**
 * Reponse de {@code POST /cin/auto}. {@code nomArabe} et {@code prenomArabe} ne sont lus qu'au
 * recto, par le modele arabe de PaddleOCR (null sinon).
 */
public record CinAutoResponse(
        String face,
        String cin,
        String nom,
        String prenom,
        String nomArabe,
        String prenomArabe,
        StatutLecture statut,
        List<String> alertes,
        long dureeMs) {

    public static final String RECTO = "recto";
    public static final String VERSO = "verso";

    public CinAutoResponse {
        alertes = List.copyOf(alertes);
    }

    public static CinAutoResponse duRecto(CinRectoResponse r, long dureeMs) {
        return new CinAutoResponse(RECTO, r.cin(), r.nom(), r.prenom(), r.nomArabe(), r.prenomArabe(),
                r.statut(), r.alertes(), dureeMs);
    }

    public static CinAutoResponse duVerso(LectureCin v, long dureeMs) {
        return new CinAutoResponse(VERSO, v.cin(), v.nom(), v.prenom(), null, null, v.statut(), v.alertes(),
                dureeMs);
    }
}
