package com.example.ocr.dto.response;

import java.util.List;
import com.example.ocr.service.LectureCin;
import com.example.ocr.service.StatutLecture;

public record CinAutoResponse(
        String face,
        String cin,
        String nom,
        String prenom,
        StatutLecture statut,
        List<String> alertes,
        long dureeMs) {

    public static final String RECTO = "recto";
    public static final String VERSO = "verso";

    public CinAutoResponse {
        alertes = List.copyOf(alertes);
    }

    public static CinAutoResponse duRecto(CinRectoResponse r, long dureeMs) {
        return new CinAutoResponse(RECTO, r.cin(), r.nom(), r.prenom(), r.statut(), r.alertes(), dureeMs);
    }

    public static CinAutoResponse duVerso(LectureCin v, long dureeMs) {
        return new CinAutoResponse(VERSO, v.cin(), v.nom(), v.prenom(), v.statut(), v.alertes(), dureeMs);
    }
}