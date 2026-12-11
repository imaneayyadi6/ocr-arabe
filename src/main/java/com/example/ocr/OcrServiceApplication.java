package com.example.ocr;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Service OCR : lit la CIN (recto, et MRZ du verso) pour pre-remplir une saisie.
 * Sans base de donnees et sans authentification : service autonome, a lancer en local.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class OcrServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(OcrServiceApplication.class, args);
    }
}
