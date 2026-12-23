package com.example.ocr.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import com.example.ocr.config.OcrProperties;
import com.example.ocr.dto.response.CinRectoResponse;
import com.example.ocr.engine.BudgetTemps;
import com.example.ocr.engine.MoteurOcrException;
import com.example.ocr.recto.ControleArabe;
import com.example.ocr.recto.LecteurNomsArabes;
import com.example.ocr.recto.LecteurRecto;
import com.example.ocr.recto.LecteurRectoPaddle;
import com.example.ocr.recto.LectureRecto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Ordre des moteurs du recto : PaddleOCR (ONNX) puis les noms en arabe, sinon Tesseract. Donnees fictives. */
class CinRectoServiceImplTest {

    private static final LectureRecto FRANCAIS = new LectureRecto("U1234567", "EL ALAMI", "ZAINEB");

    private LecteurRecto tesseract;
    private LecteurRectoPaddle paddle;
    private LecteurNomsArabes arabe;
    private CinRectoServiceImpl service;
    private byte[] png;

    @BeforeEach
    void preparer() throws IOException {
        tesseract = mock(LecteurRecto.class);
        paddle = mock(LecteurRectoPaddle.class);
        arabe = mock(LecteurNomsArabes.class);
        service = new CinRectoServiceImpl(tesseract, paddle, arabe, new OcrProperties("tessdata", "eng", 50));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 25, BufferedImage.TYPE_INT_RGB), "png", out);
        png = out.toByteArray();
    }

    @Test
    void paddleocr_lit_le_francais_puis_le_modele_arabe_les_noms_en_arabe() {
        when(paddle.disponible()).thenReturn(true);
        when(paddle.lire(any(), any())).thenReturn(FRANCAIS);
        when(arabe.disponible()).thenReturn(true);
        when(arabe.completer(any(), any(), any())).thenReturn(new LectureRecto("U1234567", "EL ALAMI", "ZAINEB",
                "العلمي", "زينب", ControleArabe.CONFIRME));

        CinRectoResponse r = service.lire(png);

        assertThat(r.cin()).isEqualTo("U1234567");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        assertThat(r.prenomArabe()).isEqualTo("زينب");
        assertThat(r.statut()).isEqualTo(StatutLecture.A_VERIFIER);
        assertThat(r.alertes()).containsExactly(CinRectoServiceImpl.A_RELIRE);
        verify(tesseract, never()).lire(any());
    }

    @Test
    void noms_arabes_en_desaccord_l_agent_est_prevenu_sans_nom_dans_l_alerte() {
        when(paddle.disponible()).thenReturn(true);
        when(paddle.lire(any(), any())).thenReturn(FRANCAIS);
        when(arabe.disponible()).thenReturn(true);
        when(arabe.completer(any(), any(), any())).thenReturn(new LectureRecto("U1234567", "EL ALAMI", "ZAINEB",
                "العلمي", null, ControleArabe.DESACCORD));

        CinRectoResponse r = service.lire(png);

        assertThat(r.prenomArabe()).isNull();
        assertThat(r.alertes()).contains(CinRectoServiceImpl.ARABE_NON_CONFIRME)
                .doesNotContain(CinRectoServiceImpl.ARABE_A_RELIRE)
                .noneMatch(a -> a.contains("ZAINEB") || a.contains("ALAMI"));
    }

    @Test
    void modele_arabe_en_erreur_le_francais_reste() {
        when(paddle.disponible()).thenReturn(true);
        when(paddle.lire(any(), any())).thenReturn(FRANCAIS);
        when(arabe.disponible()).thenReturn(true);
        when(arabe.completer(any(), any(), any())).thenThrow(new MoteurOcrException("panne simulee", null));

        CinRectoResponse r = service.lire(png);

        assertThat(r.nom()).isEqualTo("EL ALAMI");
        assertThat(r.nomArabe()).isNull();
        assertThat(r.alertes()).contains(CinRectoServiceImpl.ARABE_NON_CONFIRME);
    }

    @Test
    void sans_modeles_paddleocr_on_lit_avec_tesseract() {
        when(paddle.disponible()).thenReturn(false);
        when(tesseract.lire(any())).thenReturn(new LectureRecto(null, null, null));

        CinRectoResponse r = service.lire(png);

        assertThat(r.statut()).isEqualTo(StatutLecture.ILLISIBLE);
        assertThat(r.alertes()).contains(CinRectoServiceImpl.SECOURS);
        verify(arabe, never()).completer(any(), any(), any());
    }

    @Test
    void nom_corrige_par_la_liste_le_client_est_prevenu_meme_si_l_autre_nom_manque() {
        when(paddle.disponible()).thenReturn(true);
        when(paddle.lire(any(), any())).thenReturn(FRANCAIS);
        when(arabe.disponible()).thenReturn(true);
        when(arabe.completer(any(), any(), any())).thenReturn(new LectureRecto("U1234567", "EL ALAMI", "ZAINEB",
                null, "زينب", ControleArabe.DESACCORD, true));

        CinRectoResponse r = service.lire(png);

        assertThat(r.alertes()).contains(CinRectoServiceImpl.ARABE_CORRIGE, CinRectoServiceImpl.ARABE_NON_CONFIRME)
                .noneMatch(a -> a.contains("ZAINEB") || a.contains("زينب"));
    }

    @Test
    void paddleocr_en_panne_pendant_la_lecture_tesseract_prend_le_relais() {
        when(paddle.disponible()).thenReturn(true);
        when(paddle.lire(any(), any())).thenThrow(new MoteurOcrException("panne simulee", null));
        when(arabe.disponible()).thenReturn(true);
        when(tesseract.lire(any())).thenReturn(FRANCAIS);

        CinRectoResponse r = service.lire(png);

        assertThat(r.cin()).isEqualTo("U1234567");
        assertThat(r.nom()).isEqualTo("EL ALAMI");
        assertThat(r.alertes()).contains(CinRectoServiceImpl.SECOURS)
                .doesNotContain(CinRectoServiceImpl.ARABE_NON_CONFIRME);
        verify(arabe, never()).completer(any(), any(), any());
    }

    @Test
    void les_deux_moteurs_en_panne_l_erreur_remonte() {
        when(paddle.disponible()).thenReturn(true);
        when(paddle.lire(any(), any())).thenThrow(new MoteurOcrException("panne simulee", null));
        when(tesseract.lire(any())).thenThrow(new MoteurOcrException("panne simulee", null));

        assertThatThrownBy(() -> service.lire(png)).isInstanceOf(MoteurOcrException.class);
    }

    @Test
    void budget_de_temps_depasse_ce_qui_est_lu_est_rendu_avec_une_alerte() {
        when(paddle.disponible()).thenReturn(true);
        when(paddle.lire(any(), any())).thenAnswer(i -> {
            Thread.sleep(80); // budget du test : 50 ms
            assertThat(i.getArgument(1, BudgetTemps.class).epuise()).isTrue();
            return FRANCAIS;
        });

        CinRectoResponse r = service.lire(png);

        assertThat(r.nom()).isEqualTo("EL ALAMI");
        assertThat(r.alertes()).contains(CinRectoServiceImpl.BUDGET_DEPASSE);
    }
}
