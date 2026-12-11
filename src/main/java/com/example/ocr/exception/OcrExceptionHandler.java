package com.example.ocr.exception;

import java.net.URI;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.engine.MoteurOcrException;
import com.example.ocr.image.FichierNonLisibleException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * Erreurs propres au service OCR, au format ProblemDetail (RFC 9457).
 * Passe avant la gestion d'erreurs par defaut de Spring.
 * Les messages ne contiennent jamais de donnee personnelle.
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class OcrExceptionHandler {

    static final String TYPE_BASE = "urn:ocr:erreur:";

    /** 422 : fichier recu mais inutilisable (format refuse, abime, image trop grande, vide). */
    @ExceptionHandler(FichierNonLisibleException.class)
    public ResponseEntity<ProblemDetail> fichierNonLisible(FichierNonLisibleException e) {
        log.info("Fichier refuse : {}", e.getMessage());
        return probleme(422, "fichier-non-lisible", "Fichier non lisible", e.getMessage());
    }

    /** 413 : fichier plus lourd que la limite (OCR_MAX_FILE_SIZE, 10 Mo par defaut). */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> fichierTropLourd(MaxUploadSizeExceededException e) {
        log.info("Fichier refuse : taille maximale depassee");
        return probleme(413, "fichier-trop-lourd", "Fichier trop lourd",
                "Le fichier depasse la taille autorisee : envoyez une photo moins lourde.");
    }

    /**
     * 400 : formulaire abime ou sans champ « fichier ».
     * Sans ce cas, Spring repondait 500 (vu au scan OWASP ZAP).
     */
    @ExceptionHandler({MultipartException.class, MissingServletRequestPartException.class})
    public ResponseEntity<ProblemDetail> requeteInvalide(Exception e) {
        log.info("Requete refusee : {}", e.getClass().getSimpleName());
        return probleme(400, "requete-invalide", "Requete invalide",
                "Envoyez la photo de la carte dans le champ « fichier ».");
    }

    /** 503 : panne cote serveur ; l'agent peut toujours saisir a la main. */
    @ExceptionHandler(MoteurOcrException.class)
    public ResponseEntity<ProblemDetail> moteurIndisponible(MoteurOcrException e) {
        log.error("Moteur OCR en erreur", e);
        return probleme(503, "ocr-indisponible", "Lecture automatique indisponible",
                "La lecture automatique est indisponible : saisissez les informations manuellement.");
    }

    private static ResponseEntity<ProblemDetail> probleme(int statut, String type, String titre, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(statut), detail);
        p.setType(URI.create(TYPE_BASE + type));
        p.setTitle(titre);
        return ResponseEntity.status(statut).body(p);
    }
}