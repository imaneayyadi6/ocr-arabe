package com.example.ocr.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import javax.imageio.ImageIO;
import com.example.ocr.config.OcrProperties;
import com.example.ocr.engine.MoteurOcrException;
import com.example.ocr.engine.OcrEngine;
import com.example.ocr.image.FichierNonLisibleException;
import com.example.ocr.mrz.AlerteMrz;
import org.junit.jupiter.api.Test;

import static com.example.ocr.mrz.MrzFictive.mrz;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Regles de decision du service, testees avec un faux moteur OCR qui renvoie
 * des textes choisis
 * (Tesseract n'est pas necessaire). Toutes les donnees sont fictives.
 */
class CinOcrServiceImplTest {

    private static final OcrProperties PROPRIETES = new OcrProperties("tessdata", "eng", 6000);

    private static final String BONNE = mrz("AB123456", "EL IDRISSI", "MOHAMED");
    /**
     * Meme carte, nom mal lu (Q au lieu de O) : les chiffres de controle restent
     * bons.
     */
    private static final String NOM_MAL_LU = mrz("AB123456", "EL IDRISSQ", "MOHAMED");
    private static final String BRUIT = "texte sans aucune MRZ";

    /**
     * Faux moteur : renvoie les textes dans l'ordre (puis du bruit) et compte les
     * appels.
     */
    private static final class FauxMoteur implements OcrEngine {
        private final Deque<String> textes;
        private final long attenteMs;
        int appels;

        FauxMoteur(long attenteMs, String... textes) {
            this.textes = new ArrayDeque<>(List.of(textes));
            this.attenteMs = attenteMs;
        }

        FauxMoteur(String... textes) {
            this(0, textes);
        }

        @Override
        public String lire(BufferedImage image) {
            appels++;
            if (attenteMs > 0) {
                try {
                    Thread.sleep(attenteMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return textes.isEmpty() ? BRUIT : textes.poll();
        }
    }

    private static byte[] photo() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(800, 500, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    @Test
    void deux_lectures_identiques_confirment_la_cin_et_arretent_la_boucle() throws IOException {
        FauxMoteur moteur = new FauxMoteur(BONNE, BONNE, BONNE);

        LectureCin l = new CinOcrServiceImpl(moteur, PROPRIETES).lire(photo());

        assertThat(l.statut()).isEqualTo(StatutLecture.CIN_CONFIRMEE);
        assertThat(l.cin()).isEqualTo("AB123456");
        assertThat(l.nom()).isEqualTo("EL IDRISSI");
        assertThat(l.prenom()).isEqualTo("MOHAMED");
        assertThat(moteur.appels).isEqualTo(2);
    }

    @Test
    void les_variantes_illisibles_sont_ignorees() throws IOException {
        FauxMoteur moteur = new FauxMoteur(BRUIT, BONNE, BRUIT, BONNE);

        LectureCin l = new CinOcrServiceImpl(moteur, PROPRIETES).lire(photo());

        assertThat(l.statut()).isEqualTo(StatutLecture.CIN_CONFIRMEE);
        assertThat(l.cin()).isEqualTo("AB123456");
        assertThat(moteur.appels).isEqualTo(4);
    }

    @Test
    void en_cas_de_desaccord_sur_le_nom_la_lecture_majoritaire_lemporte() throws IOException {
        FauxMoteur moteur = new FauxMoteur(NOM_MAL_LU, BONNE, BONNE);

        LectureCin l = new CinOcrServiceImpl(moteur, PROPRIETES).lire(photo());

        assertThat(l.statut()).isEqualTo(StatutLecture.CIN_CONFIRMEE);
        assertThat(l.nom()).isEqualTo("EL IDRISSI");
        assertThat(moteur.appels).isEqualTo(3);
    }

    @Test
    void le_nom_et_le_prenom_sont_toujours_a_relire_meme_quand_la_cin_est_sure() throws IOException {
        // Meme erreur repetee sur deux variantes : la concordance ne prouve pas que le
        // nom est juste.
        FauxMoteur moteur = new FauxMoteur(NOM_MAL_LU, NOM_MAL_LU);

        LectureCin l = new CinOcrServiceImpl(moteur, PROPRIETES).lire(photo());

        assertThat(l.statut()).isEqualTo(StatutLecture.CIN_CONFIRMEE);
        assertThat(l.cin()).isEqualTo("AB123456");
        assertThat(l.alertes()).containsExactly(CinOcrServiceImpl.NOMS_A_RELIRE);
    }

    @Test
    void une_seule_lecture_valide_suffit_pour_confirmer_la_cin() throws IOException {
        FauxMoteur moteur = new FauxMoteur(BONNE);

        LectureCin l = new CinOcrServiceImpl(moteur, PROPRIETES).lire(photo());

        assertThat(l.statut()).isEqualTo(StatutLecture.CIN_CONFIRMEE);
        assertThat(l.cin()).isEqualTo("AB123456");
        assertThat(l.alertes()).containsExactly(CinOcrServiceImpl.NOMS_A_RELIRE);
    }

    @Test
    void une_mrz_aux_controles_faux_nest_jamais_presentee_comme_sure() throws IOException {
        // Dernier caractere de la ligne 2 (controle global) modifie : la CIN ne peut
        // plus etre garantie.
        String fausse = BONNE.substring(0, 60) + (BONNE.charAt(60) == '0' ? '1' : '0') + BONNE.substring(61);
        FauxMoteur moteur = new FauxMoteur(fausse, fausse, fausse, fausse, fausse, fausse, fausse, fausse, fausse,
                fausse);

        LectureCin l = new CinOcrServiceImpl(moteur, PROPRIETES).lire(photo());

        assertThat(l.statut()).isEqualTo(StatutLecture.A_VERIFIER);
        assertThat(l.alertes()).contains(AlerteMrz.CONTROLE_GLOBAL.libelle(), CinOcrServiceImpl.NOMS_A_RELIRE);
    }

    @Test
    void aucune_mrz_trouvee_donne_une_lecture_illisible() throws IOException {
        FauxMoteur moteur = new FauxMoteur();

        LectureCin l = new CinOcrServiceImpl(moteur, PROPRIETES).lire(photo());

        assertThat(l.statut()).isEqualTo(StatutLecture.ILLISIBLE);
        assertThat(l.cin()).isNull();
        assertThat(l.alertes()).contains(AlerteMrz.MRZ_INTROUVABLE.libelle());
        assertThat(moteur.appels).isGreaterThan(2);
    }

    @Test
    void le_budget_de_temps_arrete_les_lectures() throws IOException {
        FauxMoteur moteur = new FauxMoteur(120);
        OcrProperties budgetCourt = new OcrProperties("tessdata", "eng", 200);

        LectureCin l = new CinOcrServiceImpl(moteur, budgetCourt).lire(photo());

        assertThat(moteur.appels).isBetween(1, 3);
        assertThat(l.statut()).isEqualTo(StatutLecture.ILLISIBLE);
        assertThat(l.alertes()).contains(CinOcrServiceImpl.BUDGET_DEPASSE);
    }

    @Test
    void un_fichier_refuse_ne_va_jamais_jusquau_moteur() {
        FauxMoteur moteur = new FauxMoteur(BONNE);
        byte[] texte = "pas une image du tout, juste du texte".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> new CinOcrServiceImpl(moteur, PROPRIETES).lire(texte))
                .isInstanceOf(FichierNonLisibleException.class);
        assertThat(moteur.appels).isEqualTo(0);
    }

    @Test
    void une_panne_du_moteur_remonte_telle_quelle() {
        OcrEngine enPanne = image -> {
            throw new MoteurOcrException("panne simulee", new RuntimeException());
        };

        assertThatThrownBy(() -> new CinOcrServiceImpl(enPanne, PROPRIETES).lire(photo()))
                .isInstanceOf(MoteurOcrException.class);
    }
}