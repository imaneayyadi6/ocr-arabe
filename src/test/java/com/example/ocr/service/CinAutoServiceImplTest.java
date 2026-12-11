package com.example.ocr.service;

import java.util.List;
import com.example.ocr.dto.response.CinAutoResponse;
import com.example.ocr.dto.response.CinRectoResponse;
import com.example.ocr.engine.MoteurOcrException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Donnees fictives uniquement. */
class CinAutoServiceImplTest {

    private CinRectoService recto;
    private CinOcrService verso;
    private DetecteurVerso detecteur;
    private CinAutoServiceImpl service;

    @BeforeEach
    void preparer() {
        recto = mock(CinRectoService.class);
        verso = mock(CinOcrService.class);
        detecteur = mock(DetecteurVerso.class);
        service = new CinAutoServiceImpl(recto, verso, detecteur);
    }

    private static CinRectoResponse rectoLu(String cin, String nom, String prenom, StatutLecture statut) {
        return new CinRectoResponse(cin, nom, prenom, statut, List.of(), 1000);
    }

    private static LectureCin mrzLue() {
        return new LectureCin("AB123456", "EL IDRISSI", "MOHAMED", StatutLecture.CIN_CONFIRMEE, List.of(), 1500);
    }

    private static LectureCin mrzIllisible() {
        return new LectureCin(null, null, null, StatutLecture.ILLISIBLE, List.of(), 2000);
    }

    @Test
    void un_verso_reconnu_ne_passe_pas_par_le_recto() {
        when(detecteur.estUnVerso(any())).thenReturn(true);
        when(verso.lire(any())).thenReturn(mrzLue());

        CinAutoResponse r = service.lire(new byte[] { 1 });

        assertThat(r.face()).isEqualTo("verso");
        assertThat(r.statut()).isEqualTo(StatutLecture.CIN_CONFIRMEE);
        verifyNoInteractions(recto);
    }

    @Test
    void un_verso_sans_mrz_lisible_repasse_par_le_recto() {
        when(detecteur.estUnVerso(any())).thenReturn(true);
        when(verso.lire(any())).thenReturn(mrzIllisible());
        when(recto.lire(any())).thenReturn(rectoLu("AB123456", "EL IDRISSI", "MOHAMED", StatutLecture.A_VERIFIER));

        assertThat(service.lire(new byte[] { 1 }).face()).isEqualTo("recto");
    }

    @Test
    void un_recto_complet_ne_passe_pas_par_la_mrz() {
        when(detecteur.estUnVerso(any())).thenReturn(false);
        when(recto.lire(any())).thenReturn(rectoLu("AB123456", "EL IDRISSI", "MOHAMED", StatutLecture.A_VERIFIER));

        CinAutoResponse r = service.lire(new byte[] { 1 });

        assertThat(r.face()).isEqualTo("recto");
        verifyNoInteractions(verso);
    }

    @Test
    void un_verso_rate_par_la_detection_est_rattrape_par_la_mrz() {
        when(detecteur.estUnVerso(any())).thenReturn(false);
        when(recto.lire(any())).thenReturn(rectoLu("AB123456", null, null, StatutLecture.A_VERIFIER));
        when(verso.lire(any())).thenReturn(mrzLue());

        assertThat(service.lire(new byte[] { 1 }).face()).isEqualTo("verso");
    }

    @Test
    void sans_mrz_on_garde_la_lecture_du_recto() {
        when(detecteur.estUnVerso(any())).thenReturn(false);
        when(recto.lire(any())).thenReturn(rectoLu(null, null, null, StatutLecture.ILLISIBLE));
        when(verso.lire(any())).thenReturn(mrzIllisible());

        CinAutoResponse r = service.lire(new byte[] { 1 });

        assertThat(r.face()).isEqualTo("recto");
        assertThat(r.statut()).isEqualTo(StatutLecture.ILLISIBLE);
    }

    @Test
    void si_tesseract_est_en_panne_on_garde_le_recto() {
        when(detecteur.estUnVerso(any())).thenReturn(false);
        when(recto.lire(any())).thenReturn(rectoLu("AB123456", null, null, StatutLecture.A_VERIFIER));
        when(verso.lire(any())).thenThrow(new MoteurOcrException("panne simulee", new RuntimeException()));

        CinAutoResponse r = service.lire(new byte[] { 1 });

        assertThat(r.face()).isEqualTo("recto");
        assertThat(r.cin()).isEqualTo("AB123456");
    }
}