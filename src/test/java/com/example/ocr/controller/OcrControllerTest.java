package com.example.ocr.controller;

import java.util.List;
import com.example.ocr.engine.MoteurOcrException;
import com.example.ocr.exception.OcrExceptionHandler;
import com.example.ocr.image.FichierNonLisibleException;
import com.example.ocr.service.CinOcrService;
import com.example.ocr.service.LectureCin;
import com.example.ocr.service.StatutLecture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API {@code POST /cin}, avec un service simule (donnees fictives). */
class OcrControllerTest {

    private CinOcrService service;
    private MockMvc mvc;

    @BeforeEach
    void preparer() {
        service = mock(CinOcrService.class);
        mvc = MockMvcBuilders.standaloneSetup(new OcrController(service))
                .setControllerAdvice(new OcrExceptionHandler())
                .build();
    }

    private static MockMultipartFile photo() {
        return new MockMultipartFile("fichier", "carte.png", "image/png", new byte[]{1, 2, 3});
    }

    @Test
    void renvoie_la_lecture_en_json_sans_cache() throws Exception {
        when(service.lire(any())).thenReturn(new LectureCin("AB123456", "EL IDRISSI", "MOHAMED",
                StatutLecture.CIN_CONFIRMEE, List.of("Nom et prenom a relire"), 1200));

        mvc.perform(multipart("/cin").file(photo()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.cin").value("AB123456"))
                .andExpect(jsonPath("$.nom").value("EL IDRISSI"))
                .andExpect(jsonPath("$.prenom").value("MOHAMED"))
                .andExpect(jsonPath("$.statut").value("CIN_CONFIRMEE"))
                .andExpect(jsonPath("$.alertes[0]").value("Nom et prenom a relire"))
                .andExpect(jsonPath("$.dureeMs").value(1200));
    }

    @Test
    void une_carte_illisible_reste_une_reponse_200() throws Exception {
        when(service.lire(any())).thenReturn(new LectureCin(null, null, null,
                StatutLecture.ILLISIBLE, List.of("Zone MRZ introuvable sur l'image"), 900));

        mvc.perform(multipart("/cin").file(photo()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ILLISIBLE"))
                .andExpect(jsonPath("$.cin").doesNotExist());
    }

    @Test
    void un_fichier_refuse_donne_422_avec_un_message_clair() throws Exception {
        when(service.lire(any())).thenThrow(new FichierNonLisibleException("Format HEIC (photo iPhone) non pris en charge"));

        mvc.perform(multipart("/cin").file(photo()))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.type").value("urn:ocr:erreur:fichier-non-lisible"))
                .andExpect(jsonPath("$.detail").value(containsString("HEIC")));
    }

    @Test
    void un_fichier_vide_donne_422_sans_appeler_le_service() throws Exception {
        MockMultipartFile vide = new MockMultipartFile("fichier", "vide.png", "image/png", new byte[0]);

        mvc.perform(multipart("/cin").file(vide))
                .andExpect(status().is(422));
        verifyNoInteractions(service);
    }

    @Test
    void une_panne_du_moteur_donne_503() throws Exception {
        when(service.lire(any())).thenThrow(new MoteurOcrException("panne simulee", new RuntimeException()));

        mvc.perform(multipart("/cin").file(photo()))
                .andExpect(status().is(503))
                .andExpect(jsonPath("$.type").value("urn:ocr:erreur:ocr-indisponible"));
    }

    @Test
    void sans_fichier_la_requete_est_refusee() throws Exception {
        mvc.perform(multipart("/cin"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}