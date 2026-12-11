package com.example.ocr.controller;

import java.util.List;
import com.example.ocr.dto.response.CinRectoResponse;
import com.example.ocr.exception.OcrExceptionHandler;
import com.example.ocr.service.CinRectoService;
import com.example.ocr.service.StatutLecture;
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

class OcrRectoControllerTest {

    private final CinRectoService service = mock(CinRectoService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new OcrRectoController(service))
            .setControllerAdvice(new OcrExceptionHandler())
            .build();

    @Test
    void renvoie_la_cin_le_nom_et_le_prenom_sans_cache() throws Exception {
        when(service.lire(any())).thenReturn(new CinRectoResponse("AB123456", "EL IDRISSI", "MOHAMED",
                StatutLecture.A_VERIFIER, List.of("Lecture du recto : relisez"), 900));

        mvc.perform(multipart("/cin/recto").file(new MockMultipartFile("fichier", "r.png", "image/png", new byte[]{1})))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.cin").value("AB123456"))
                .andExpect(jsonPath("$.prenom").value("MOHAMED"))
                .andExpect(jsonPath("$.nom").value("EL IDRISSI"))
                .andExpect(jsonPath("$.statut").value("A_VERIFIER"));
    }

    @Test
    void un_fichier_vide_donne_422_sans_appeler_le_service() throws Exception {
        mvc.perform(multipart("/cin/recto").file(new MockMultipartFile("fichier", "v.png", "image/png", new byte[0])))
                .andExpect(status().is(422));
        verifyNoInteractions(service);
    }
}