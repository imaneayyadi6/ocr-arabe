package com.example.ocr.service;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.dto.response.CinRectoResponse;
import com.example.ocr.image.ImageLoader;
import com.example.ocr.recto.LecteurRecto;
import com.example.ocr.recto.LecteurRectoPaddle;
import com.example.ocr.recto.LectureRecto;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class CinRectoServiceImpl implements CinRectoService {

    static final String A_RELIRE = "Lecture du recto : relisez tous les champs (aucun chiffre de controle au recto)";
    static final String CIN_NON_LUE = "CIN non lue : saisissez-la manuellement";
    static final String NOM_NON_LU = "Nom ou prenom non lu : saisissez-le manuellement";
    static final String RECTO_ILLISIBLE = "Recto illisible : reprenez une photo nette du recto, a plat et bien eclairee";

    private final LecteurRecto lecteur;
    private final LecteurRectoPaddle lecteurPaddle;

    @Override
    public CinRectoResponse lire(byte[] contenu) {
        long debut = System.nanoTime();
        BufferedImage image = ImageLoader.charger(contenu);
        // PaddleOCR si ses modeles sont installes, sinon Tesseract
        boolean paddle = lecteurPaddle.disponible();
        LectureRecto r = paddle ? lecteurPaddle.lire(image) : lecteur.lire(image);
        long dureeMs = (System.nanoTime() - debut) / 1_000_000L;

        List<String> alertes = new ArrayList<>();
        StatutLecture statut;
        if (r.vide()) {
            statut = StatutLecture.ILLISIBLE;
            alertes.add(RECTO_ILLISIBLE);
        } else {
            statut = StatutLecture.A_VERIFIER;
            alertes.add(A_RELIRE);
            if (r.cin() == null)
                alertes.add(CIN_NON_LUE);
            if (r.nom() == null || r.prenom() == null)
                alertes.add(NOM_NON_LU);
        }
        log.info("Lecture recto ({}) : statut={}, cin lue={}, nom et prenom lus={}, duree={} ms",
                paddle ? "paddle" : "tesseract", statut, r.cin() != null, r.nom() != null && r.prenom() != null,
                dureeMs);
        return new CinRectoResponse(r.cin(), r.nom(), r.prenom(), statut, alertes, dureeMs);
    }
}