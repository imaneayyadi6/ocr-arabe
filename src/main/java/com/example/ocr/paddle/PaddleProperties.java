package com.example.ocr.paddle;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Modeles PaddleOCR (format ONNX) pour la lecture du recto.
 *
 * @param dossier dossier contenant det.onnx et rec_latin.onnx
 *                (variable d'environnement OCR_PADDLE_DOSSIER)
 * @param coteMax plus grand cote de l'image donnee a la detection (les grandes photos sont reduites)
 */
@ConfigurationProperties(prefix = "ocr.paddle")
public record PaddleProperties(
        @DefaultValue("./models") String dossier,
        @DefaultValue("1280") int coteMax) {
}
