package com.example.ocr.recto;

import java.awt.image.BufferedImage;
import java.util.List;
import com.example.ocr.engine.BudgetTemps;
import com.example.ocr.paddle.ModelesPaddle;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Le recto s'arrete quand le temps est ecoule (OCR_BUDGET_MS). */
class BudgetRectoTest {

    private static final BufferedImage PHOTO = new BufferedImage(40, 25, BufferedImage.TYPE_INT_RGB);

    private final ModelesPaddle modeles = mock(ModelesPaddle.class);

    @Test
    void les_relectures_sont_abandonnees_apres_la_premiere() {
        BudgetTemps budget = BudgetTemps.de(30);
        when(modeles.nettete(any())).thenReturn(100.0);
        when(modeles.lireBlocs(any(), any())).thenAnswer(i -> {
            Thread.sleep(60);
            return List.of();
        });

        new LecteurRectoPaddle(modeles).lire(PHOTO, budget);

        verify(modeles, times(1)).lireBlocs(any(), any());
        assertThat(budget.depasse()).isTrue();
    }

    @Test
    void avec_du_temps_les_trois_lectures_sont_faites() {
        BudgetTemps budget = BudgetTemps.illimite();
        when(modeles.nettete(any())).thenReturn(100.0);
        when(modeles.lireBlocs(any(), any())).thenReturn(List.of());

        new LecteurRectoPaddle(modeles).lire(PHOTO, budget);

        verify(modeles, times(3)).lireBlocs(any(), any());
        assertThat(budget.depasse()).isFalse();
    }

    @Test
    void temps_ecoule_les_noms_en_arabe_ne_sont_pas_lus_et_le_francais_reste() throws InterruptedException {
        BudgetTemps budget = BudgetTemps.de(1);
        Thread.sleep(5);
        LectureRecto francais = new LectureRecto("AB123456", "EL ALAMI", "ZAINEB");

        assertThat(new LecteurNomsArabes(modeles, NomsConnus.AUCUN).completer(PHOTO, francais, budget))
                .isEqualTo(francais);
        verifyNoInteractions(modeles);
    }
}
