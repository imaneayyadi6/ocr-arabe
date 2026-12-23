package com.example.ocr.dto.response;

import com.example.ocr.document.ReferenceTrouvee;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Resultat de {@code POST /documents/extraction}. */
public record ExtractionResponse(
        @Schema(description = "Nombre de pages, vide si le format n'en a pas (Word, EPUB...)") Integer pages,
        List<ReferenceTrouvee> resultats,
        @Schema(description = "Ce qui a ete demande et n'a pas ete trouve") List<String> nonTrouves,
        List<String> alertes,
        long dureeMs) {
}
