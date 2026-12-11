package com.example.ocr.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import com.example.ocr.dto.response.CinRectoResponse;
import com.example.ocr.image.FichierNonLisibleException;
import com.example.ocr.service.CinRectoService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Lecture du RECTO de la CIN ({@code POST /cin/recto}). */
@Tag(name = "OCR", description = "Lecture automatique de la CIN")
@RestController
@RequiredArgsConstructor
public class OcrRectoController {

    private static final String PROBLEME = "application/problem+json";

    private final CinRectoService cinRectoService;

    @Operation(summary = "Lit le prenom, le nom et la CIN au recto de la carte",
            description = "Formats : JPEG, PNG, BMP, TIFF, WEBP ou PDF (1re page). Rien n'est conserve. "
                    + "Aucun champ du recto n'est verifiable : l'agent relit toujours avant d'enregistrer.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lecture faite : statut A_VERIFIER ou ILLISIBLE"),
            @ApiResponse(responseCode = "413", description = "Fichier plus lourd que la limite (10 Mo par defaut)",
                    content = @Content(mediaType = PROBLEME, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "Fichier refuse : format non pris en charge, vide ou abime",
                    content = @Content(mediaType = PROBLEME, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "503", description = "Moteur OCR indisponible : l'agent saisit a la main",
                    content = @Content(mediaType = PROBLEME, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping(path = "/cin/recto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CinRectoResponse> lireRecto(@RequestPart("fichier") MultipartFile fichier) throws IOException {
        if (fichier.isEmpty()) {
            throw new FichierNonLisibleException("Le fichier envoye est vide.");
        }
        CinRectoResponse reponse = cinRectoService.lire(fichier.getBytes());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reponse);
    }
}
