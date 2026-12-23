package com.example.ocr.controller;

import com.example.ocr.document.TypeReference;
import com.example.ocr.dto.response.ExtractionResponse;
import com.example.ocr.image.FichierNonLisibleException;
import com.example.ocr.service.ExtractionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Extraction de references precises dans un document ({@code POST /documents/extraction}). */
@Tag(name = "Documents", description = "Extraction de references dans un document")
@RestController
@RequiredArgsConstructor
public class ExtractionController {

    private static final String PROBLEME = "application/problem+json";

    private final ExtractionService service;

    @Operation(summary = "Trouve un telephone, un code-barres, un IBAN ou toute reference dans un document",
            description = "Formats : PDF (texte ou scan), Word, Excel, PowerPoint, OpenOffice, EPUB, RTF, HTML, texte "
                    + "et images. Sans types ni champs, tout ce qui est reconnu est renvoye. Rien n'est conserve.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Document lu ; ce qui manque est dans nonTrouves"),
            @ApiResponse(responseCode = "413", description = "Fichier plus lourd que la limite (10 Mo par defaut)",
                    content = @Content(mediaType = PROBLEME, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "Fichier refuse : format non pris en charge, vide, protege ou abime",
                    content = @Content(mediaType = PROBLEME, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "503", description = "Moteur OCR indisponible ou service occupe",
                    content = @Content(mediaType = PROBLEME, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping(path = "/documents/extraction", consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ExtractionResponse> extraire(@RequestPart("fichier") MultipartFile fichier,
            @Parameter(description = "Types a chercher ; vide : tous")
            @RequestParam(name = "types", required = false) Set<TypeReference> types,
            @Parameter(description = "Etiquettes dont on veut la valeur, telles qu'ecrites dans le document : N° facture")
            @RequestParam(name = "champs", required = false) List<String> champs) throws IOException {
        if (fichier.isEmpty()) {
            throw new FichierNonLisibleException("Le fichier envoye est vide.");
        }
        List<String> etiquettes = champs == null ? List.of()
                : champs.stream().filter(c -> c != null && !c.isBlank()).map(String::strip).distinct().limit(50).toList();
        ExtractionResponse reponse = service.extraire(fichier.getBytes(), fichier.getOriginalFilename(),
                types == null ? Set.of() : types, etiquettes);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reponse);
    }
}
