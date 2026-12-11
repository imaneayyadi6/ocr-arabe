package com.example.ocr.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.dto.response.CinAutoResponse;
import com.example.ocr.dto.response.CinRectoResponse;
import com.example.ocr.engine.MoteurOcrException;
import org.springframework.stereotype.Service;


@Slf4j
@Service
@RequiredArgsConstructor
public class CinAutoServiceImpl implements CinAutoService {

    private final CinRectoService recto;
    private final CinOcrService verso;
    private final DetecteurVerso detecteur;

    @Override
    public CinAutoResponse lire(byte[] contenu) {
        long debut = System.nanoTime();
        CinAutoResponse reponse = detecteur.estUnVerso(contenu)
                ? commencerParLeVerso(contenu, debut)
                : commencerParLeRecto(contenu, debut);
        log.info("Lecture auto : face={}, statut={}, duree={} ms", reponse.face(), reponse.statut(), reponse.dureeMs());
        return reponse;
    }

    private CinAutoResponse commencerParLeVerso(byte[] contenu, long debut) {
        LectureCin v = lireLaMrz(contenu);
        if (v != null && v.statut() != StatutLecture.ILLISIBLE) {
            return CinAutoResponse.duVerso(v, depuis(debut));
        }
        return CinAutoResponse.duRecto(recto.lire(contenu), depuis(debut));
    }

    private CinAutoResponse commencerParLeRecto(byte[] contenu, long debut) {
        CinRectoResponse r = recto.lire(contenu);
        if (r.nom() != null && r.prenom() != null) {
            return CinAutoResponse.duRecto(r, depuis(debut));
        }
        LectureCin v = lireLaMrz(contenu);
        if (v != null && v.statut() != StatutLecture.ILLISIBLE) {
            return CinAutoResponse.duVerso(v, depuis(debut));
        }
        return CinAutoResponse.duRecto(r, depuis(debut));
    }

    private LectureCin lireLaMrz(byte[] contenu) {
        try {
            return verso.lire(contenu);
        } catch (MoteurOcrException e) {
            log.warn("Lecture auto : Tesseract indisponible, on garde la lecture du recto");
            return null;
        }
    }

    private static long depuis(long debut) {
        return (System.nanoTime() - debut) / 1_000_000L;
    }
}