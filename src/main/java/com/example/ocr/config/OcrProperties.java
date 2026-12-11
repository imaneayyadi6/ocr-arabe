package com.example.ocr.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Parametres du service OCR, lus depuis {@code ocr.*} dans
 * application.yml.
 *
 * @param tessdata dossier qui contient les fichiers
 *                 {@code <langue>.traineddata} de Tesseract
 * @param langue   langue Tesseract ({@code eng} : la MRZ n'utilise que A-Z, 0-9
 *                 et "<")
 * @param budgetMs temps maximum de lecture d'une carte, en millisecondes
 */
@Validated
@ConfigurationProperties(prefix = "ocr")
public record OcrProperties(
        @NotBlank String tessdata,
        @NotBlank String langue,
        @Positive long budgetMs) {
}