package com.example.ocr.service;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.dto.response.CinRectoResponse;
import com.example.ocr.image.ImageLoader;
import com.example.ocr.recto.LecteurRecto;
import com.example.ocr.recto.LecteurNomsArabes;
import com.example.ocr.recto.LecteurRectoPaddle;
import com.example.ocr.recto.ControleArabe;
import com.example.ocr.recto.LectureRecto;
import com.example.ocr.engine.MoteurOcrException;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class CinRectoServiceImpl implements CinRectoService {

    static final String A_RELIRE = "Lecture du recto : relisez tous les champs (aucun chiffre de controle au recto)";
    static final String CIN_NON_LUE = "CIN non lue : saisissez-la manuellement";
    static final String NOM_NON_LU = "Nom ou prenom non lu : saisissez-le manuellement";
    static final String ARABE_A_RELIRE = "Nom et prenom en arabe a relire attentivement : les noms courts "
            + "peuvent etre mal lus";
    static final String ARABE_NON_CONFIRME = "Nom ou prenom en arabe non confirme (illisible ou different du nom "
            + "en francais) : saisissez-le manuellement";
    static final String RECTO_ILLISIBLE = "Recto illisible : reprenez une photo nette du recto, a plat et bien eclairee";

    private final LecteurRecto lecteur;
    private final LecteurRectoPaddle lecteurPaddle;
    private final LecteurNomsArabes lecteurArabe;

    @Override
    public CinRectoResponse lire(byte[] contenu) {
        long debut = System.nanoTime();
        BufferedImage image = ImageLoader.charger(contenu);
        // PaddleOCR (modeles ONNX) s'ils sont installes, sinon Tesseract
        boolean paddle = lecteurPaddle.disponible();
        String moteur = paddle ? "paddle" : "tesseract";
        LectureRecto r = paddle ? lecteurPaddle.lire(image) : lecteur.lire(image);
        if (paddle && !r.vide() && lecteurArabe.disponible()) {
            try {
                r = lecteurArabe.completer(image, r);
            } catch (MoteurOcrException e) {
                // les champs en francais restent ; les noms en arabe sont a saisir
                log.warn("Lecture des noms en arabe impossible : {}", e.getMessage());
            }
        }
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
            // CONFIRME et CORRIGE_PAR_LISTE : pas d'alerte en plus de "relisez tous les champs"
            if (r.controleArabe() == ControleArabe.DESACCORD)
                alertes.add(ARABE_NON_CONFIRME);
            else if (r.controleArabe() == ControleArabe.NON_CONTROLE && (r.nomArabe() != null || r.prenomArabe() != null))
                alertes.add(ARABE_A_RELIRE);
        }
        log.info("Lecture recto ({}) : statut={}, cin lue={}, nom et prenom lus={}, en arabe={} ({}), duree={} ms",
                moteur, statut, r.cin() != null, r.nom() != null && r.prenom() != null,
                r.nomArabe() != null && r.prenomArabe() != null, r.controleArabe(), dureeMs);
        return new CinRectoResponse(r.cin(), r.nom(), r.prenom(), r.nomArabe(), r.prenomArabe(),
                statut, alertes, dureeMs);
    }
}