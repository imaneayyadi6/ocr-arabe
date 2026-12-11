package com.example.ocr.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import com.example.ocr.dto.response.CinRectoResponse;
import com.example.ocr.engine.MoteurOcrException;
import com.example.ocr.recto.LecteurRecto;
import com.example.ocr.recto.LecteurRectoPaddle;
import com.example.ocr.recto.LecteurRectoVl;
import com.example.ocr.recto.LectureRecto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Ordre des moteurs du recto : PaddleOCR-VL, puis PaddleOCR classique, puis Tesseract. Donnees fictives. */
class CinRectoServiceImplTest {

    private LecteurRecto tesseract;
    private LecteurRectoPaddle paddle;
    private LecteurRectoVl vl;
    private CinRectoServiceImpl service;
    private byte[] png;

    @BeforeEach
    void preparer() throws IOException {
        tesseract = mock(LecteurRecto.class);
        paddle = mock(LecteurRectoPaddle.class);
        vl = mock(LecteurRectoVl.class);
        service = new CinRectoServiceImpl(tesseract, paddle, vl);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 25, BufferedImage.TYPE_INT_RGB), "png", out);
        png = out.toByteArray();
    }

    @Test
    void paddleocr_vl_lit_le_recto_avec_l_arabe() {
        when(vl.disponible()).thenReturn(true);
        when(vl.lire(any())).thenReturn(new LectureRecto("U1234567", "EL ALAMI", "ZAINEB", "العلمي", "زينب"));

        CinRectoResponse r = service.lire(png);

        assertThat(r.cin()).isEqualTo("U1234567");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.statut()).isEqualTo(StatutLecture.A_VERIFIER);
        verify(paddle, never()).lire(any());
    }

    @Test
    void noms_arabes_en_desaccord_l_agent_est_prevenu() {
        when(vl.disponible()).thenReturn(true);
        when(vl.lire(any())).thenReturn(new LectureRecto("U1234567", "EL ALAMI", "ZAINEB", "العلمي", null,
                com.example.ocr.recto.ControleArabe.DESACCORD));

        CinRectoResponse r = service.lire(png);

        assertThat(r.prenomArabe()).isNull();
        assertThat(r.alertes()).contains(CinRectoServiceImpl.ARABE_NON_CONFIRME)
                .doesNotContain(CinRectoServiceImpl.ARABE_A_RELIRE);
    }

    @Test
    void nom_francais_lu_differemment_par_le_second_modele_l_agent_est_prevenu() {
        when(vl.disponible()).thenReturn(true);
        when(vl.lire(any())).thenReturn(new LectureRecto("U1234567", "OUDGHIRE", "KAMAL", "الودغيري", "كمال",
                com.example.ocr.recto.ControleArabe.CONFIRME, "OUDGHIRI", null));

        CinRectoResponse r = service.lire(png);

        assertThat(r.nom()).isEqualTo("OUDGHIRE");
        assertThat(r.alertes()).contains("Nom en francais a verifier : lu \"OUDGHIRE\", seconde lecture \"OUDGHIRI\"")
                .noneMatch(a -> a.startsWith("Prenom en francais"));
    }

    @Test
    void serveur_paddleocr_vl_en_panne_on_repasse_par_paddleocr_classique() {
        when(vl.disponible()).thenReturn(true);
        when(vl.lire(any())).thenThrow(new MoteurOcrException("panne simulee", null));
        when(paddle.disponible()).thenReturn(true);
        when(paddle.lire(any())).thenReturn(new LectureRecto("U1234567", "EL ALAMI", "ZAINEB"));

        CinRectoResponse r = service.lire(png);

        assertThat(r.nom()).isEqualTo("EL ALAMI");
        assertThat(r.nomArabe()).isNull();
    }

    @Test
    void sans_paddleocr_vl_ni_modeles_on_lit_avec_tesseract() {
        when(vl.disponible()).thenReturn(false);
        when(paddle.disponible()).thenReturn(false);
        when(tesseract.lire(any())).thenReturn(new LectureRecto(null, null, null));

        assertThat(service.lire(png).statut()).isEqualTo(StatutLecture.ILLISIBLE);
        verify(vl, never()).lire(any());
    }
}
