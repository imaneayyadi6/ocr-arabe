package com.example.ocr.vl;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Modele PaddleOCR-VL (Baidu), servi en local par llama-server (llama.cpp).
 *
 * @param url       adresse du serveur, ex. {@code http://127.0.0.1:8090} (variable OCR_VL_URL) ;
 *                  vide = PaddleOCR-VL desactive, le recto est lu par PaddleOCR classique
 * @param timeoutMs temps maximum d'une lecture par le modele
 * @param coteMax   plus grand cote de l'image envoyee au modele (les grandes photos sont reduites)
 */
@ConfigurationProperties(prefix = "ocr.vl")
public record VlProperties(
        @DefaultValue("") String url,
        @DefaultValue("30000") long timeoutMs,
        @DefaultValue("1600") int coteMax) {

    public boolean active() {
        return url != null && !url.isBlank();
    }
}
