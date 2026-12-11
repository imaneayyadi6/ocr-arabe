package com.example.ocr.service;

import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Textes fictifs, tels que Tesseract peut les rendre. */
class DetecteurVersoTest {

    @Test
    void reconnait_une_mrz_par_son_debut() {
        assertThat(DetecteurVerso.contientMrz("bruit\nIDMARAB1234567\nautre")).isTrue();
    }

    @Test
    void reconnait_une_mrz_par_ses_chevrons_meme_coupee_en_morceaux() {
        String texte = "9001011M3001017MAR <<<<<\n<<<<<<6\nEL<IDRISSI<<MOHAMED <<<<";
        assertThat(DetecteurVerso.contientMrz(texte)).isTrue();
    }

    @Test
    void compte_les_guillemets_comme_des_chevrons() {
        assertThat(DetecteurVerso.contientMrz("EL«IDRISSI««««MOHAMED«")).isTrue();
    }

    @Test
    void un_recto_ne_ressemble_pas_a_une_mrz() {
        String texte = "ROYAUME DU MAROC\nCARTE NATIONALE D'IDENTITE\nMOHAMED\nEL IDRISSI\nNe le 01.01.1990";
        assertThat(DetecteurVerso.contientMrz(texte)).isFalse();
    }

    @Test
    void quelques_chevrons_isoles_ne_suffisent_pas() {
        assertThat(DetecteurVerso.contientMrz("ADRESSE < RUE << 12")).isFalse();
    }

    @Test
    void reduit_une_grande_photo_sans_la_deformer() {
        BufferedImage grande = new BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB);
        BufferedImage petite = DetecteurVerso.reduire(grande, DetecteurVerso.COTE_MAX);
        assertThat(petite.getWidth()).isEqualTo(1600);
        assertThat(petite.getHeight()).isEqualTo(1200);
    }
}