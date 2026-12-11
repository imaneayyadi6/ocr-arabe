package com.example.ocr.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ces erreurs sont levees par Spring avant le controleur : on teste le gestionnaire
 * directement.
 */
class OcrExceptionHandlerTest {

    @Test
    void un_fichier_trop_lourd_donne_413() {
        ResponseEntity<ProblemDetail> r = new OcrExceptionHandler()
                .fichierTropLourd(new MaxUploadSizeExceededException(10L * 1024 * 1024));

        assertThat(r.getStatusCode().value()).isEqualTo(413);
        assertThat(r.getBody().getType().toString()).isEqualTo(OcrExceptionHandler.TYPE_BASE + "fichier-trop-lourd");
        assertThat(r.getBody().getDetail()).contains("moins lourde");
    }

    @Test
    void un_formulaire_abime_donne_400_et_pas_500() {
        ResponseEntity<ProblemDetail> r = new OcrExceptionHandler()
                .requeteInvalide(new MultipartException("formulaire illisible"));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getType().toString()).isEqualTo(OcrExceptionHandler.TYPE_BASE + "requete-invalide");
        assertThat(r.getBody().getDetail()).doesNotContain("formulaire illisible");
    }
}