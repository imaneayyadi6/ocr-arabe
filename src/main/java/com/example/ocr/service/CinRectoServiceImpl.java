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
import com.example.ocr.recto.ControleArabe;
import com.example.ocr.recto.LecteurRectoVl;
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
    /** Deux lectures differentes du nom ou du prenom en francais : %s champ, %s lu, %s second avis. */
    static final String LATIN_A_VERIFIER = "%s en francais a verifier : lu \"%s\", seconde lecture \"%s\"";
    static final String RECTO_ILLISIBLE = "Recto illisible : reprenez une photo nette du recto, a plat et bien eclairee";

    private final LecteurRecto lecteur;
    private final LecteurRectoPaddle lecteurPaddle;
    private final LecteurRectoVl lecteurVl;

    @Override
    public CinRectoResponse lire(byte[] contenu) {
        long debut = System.nanoTime();
        BufferedImage image = ImageLoader.charger(contenu);
        // PaddleOCR-VL si son serveur tourne, sinon PaddleOCR classique, sinon Tesseract
        String moteur = null;
        LectureRecto r = null;
        if (lecteurVl.disponible()) {
            try {
                r = lecteurVl.lire(image);
                moteur = "paddleocr-vl";
            } catch (MoteurOcrException e) {
                log.warn("Lecture recto par PaddleOCR-VL impossible, repli sur PaddleOCR classique");
            }
        }
        if (r == null || r.vide()) {
            boolean paddle = lecteurPaddle.disponible();
            r = paddle ? lecteurPaddle.lire(image) : lecteur.lire(image);
            moteur = paddle ? "paddle" : "tesseract";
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
            // CONFIRME et DEPARTAGE_PAR_LATIN : pas d'alerte en plus de "relisez tous les champs"
            if (r.controleArabe() == ControleArabe.DESACCORD)
                alertes.add(ARABE_NON_CONFIRME);
            else if (r.controleArabe() == ControleArabe.NON_CONTROLE && (r.nomArabe() != null || r.prenomArabe() != null))
                alertes.add(ARABE_A_RELIRE);
            if (r.prenomSecondAvis() != null)
                alertes.add(String.format(LATIN_A_VERIFIER, "Prenom", r.prenom(), r.prenomSecondAvis()));
            if (r.nomSecondAvis() != null)
                alertes.add(String.format(LATIN_A_VERIFIER, "Nom", r.nom(), r.nomSecondAvis()));
        }
        log.info("Lecture recto ({}) : statut={}, cin lue={}, nom et prenom lus={}, en arabe={} ({}), duree={} ms",
                moteur, statut, r.cin() != null, r.nom() != null && r.prenom() != null,
                r.nomArabe() != null && r.prenomArabe() != null, r.controleArabe(), dureeMs);
        return new CinRectoResponse(r.cin(), r.nom(), r.prenom(), r.nomArabe(), r.prenomArabe(),
                statut, alertes, dureeMs);
    }
}