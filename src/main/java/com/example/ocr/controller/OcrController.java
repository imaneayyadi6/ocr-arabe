package com.example.ocr.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import com.example.ocr.dto.response.CinOcrResponse;
import com.example.ocr.image.FichierNonLisibleException;
import com.example.ocr.service.CinOcrService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Lecture de la CIN a partir de la photo ou du scan de son verso.
 * Endpoint {@code POST /cin}.
 */
@Tag(name = "OCR", description = "Lecture automatique de la CIN (zone MRZ du verso)")
@RestController
@RequiredArgsConstructor
public class OcrController {

    private static final String PROBLEME = "application/problem+json";

    private final CinOcrService cinOcrService;

    @Operation(summary = "Lit la CIN, le nom et le prenom dans la MRZ du verso de la carte",
            description = "Formats : JPEG, PNG, BMP, TIFF, WEBP ou PDF (1re page). "
                    + "Rien n'est conserve. Le nom et le prenom sont toujours a relire par l'agent.")
    @ApiResponses({
            @ApiResponse(responseCode = "200",
                    description = "Lecture faite, meme partielle : voir le statut "
                            + "(CIN_CONFIRMEE, A_VERIFIER ou ILLISIBLE)"),
            @ApiResponse(responseCode = "413", description = "Fichier plus lourd que la limite (10 Mo par defaut)",
                    content = @Content(mediaType = PROBLEME, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "Fichier refuse : format non pris en charge, vide ou abime",
                    content = @Content(mediaType = PROBLEME, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "503", description = "Moteur OCR indisponible : l'agent saisit a la main",
                    content = @Content(mediaType = PROBLEME, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping(path = "/cin", consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CinOcrResponse> lireCin(@RequestPart("fichier") MultipartFile fichier) throws IOException {
        if (fichier.isEmpty()) {
            throw new FichierNonLisibleException("Le fichier envoye est vide.");
        }
        CinOcrResponse reponse = CinOcrResponse.depuis(cinOcrService.lire(fichier.getBytes()));
        // Donnees personnelles : aucune copie dans le cache du navigateur ou d'un proxy.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reponse);
    }
}