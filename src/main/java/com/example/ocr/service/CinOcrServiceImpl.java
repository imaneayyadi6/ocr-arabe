package com.example.ocr.service;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.config.OcrProperties;
import com.example.ocr.engine.OcrEngine;
import com.example.ocr.image.ImageLoader;
import com.example.ocr.image.ImagePreprocessor;
import com.example.ocr.mrz.AlerteMrz;
import com.example.ocr.mrz.MrzParser;
import com.example.ocr.mrz.MrzResult;
import org.springframework.stereotype.Service;

/**
 * Orchestration de la lecture : fichier -> image -> variantes -> Tesseract -> MRZ.
 *
 * <p>Regles :
 * <ul>
 *   <li>on lit les variantes dans l'ordre et on s'arrete des que deux lectures valides
 *       donnent exactement la meme CIN, le meme nom et le meme prenom ;</li>
 *   <li>une lecture est "valide" si les chiffres de controle sont bons : la CIN est alors sure ;</li>
 *   <li>le nom et le prenom n'ont pas de chiffre de controle : on garde la lecture valide
 *       la plus frequente, mais ils restent toujours "a relire" (Tesseract peut repeter
 *       la meme erreur sur toutes les variantes, par exemple O lu Q) ;</li>
 *   <li>on ne commence plus de nouvelle lecture une fois le budget de temps depasse.</li>
 * </ul>
 * Aucun fichier, image ou resultat n'est conserve, et rien de personnel n'est journalise.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CinOcrServiceImpl implements CinOcrService {

    static final String NOMS_A_RELIRE = "Nom et prenom a relire : ils ne sont pas proteges par un chiffre de controle";
    static final String BUDGET_DEPASSE = "Temps de lecture depasse : reprenez une photo plus nette si besoin";
    /** Nombre de lectures valides identiques a partir duquel on arrete de lire (gain de temps). */
    static final int CONCORDANCES_REQUISES = 2;

    private final OcrEngine moteur;
    private final OcrProperties proprietes;

    @Override
    public LectureCin lire(byte[] contenu) {
        long debut = System.nanoTime();
        long limite = debut + proprietes.budgetMs() * 1_000_000L;

        BufferedImage image = ImageLoader.charger(contenu);
        List<BufferedImage> variantes = ImagePreprocessor.variantes(image);

        Map<MrzResult, Integer> valides = new LinkedHashMap<>();
        MrzResult meilleure = null;
        int lues = 0;
        boolean budgetDepasse = false;

        for (BufferedImage variante : variantes) {
            if (lues > 0 && System.nanoTime() > limite) {
                budgetDepasse = true;
                break;
            }
            MrzResult r = MrzParser.parse(moteur.lire(variante));
            lues++;
            if (r.controlesOk() && !r.aVerifier()) {
                if (valides.merge(r, 1, Integer::sum) >= CONCORDANCES_REQUISES) {
                    break;
                }
            }
            if (meilleure == null || score(r) > score(meilleure)) {
                meilleure = r;
            }
        }

        long dureeMs = (System.nanoTime() - debut) / 1_000_000L;
        LectureCin lecture = valides.isEmpty()
                ? depuisMeilleure(meilleure, budgetDepasse, dureeMs)
                : depuisValides(valides, dureeMs);

        log.info("Lecture CIN : statut={}, variantes lues={}/{}, duree={} ms",
                lecture.statut(), lues, variantes.size(), dureeMs);
        return lecture;
    }

    /** Au moins une lecture valide : la CIN est sure ; on garde la lecture la plus frequente. */
    private static LectureCin depuisValides(Map<MrzResult, Integer> valides, long dureeMs) {
        Map.Entry<MrzResult, Integer> retenue = null;
        for (Map.Entry<MrzResult, Integer> e : valides.entrySet()) {
            // A egalite, la premiere lecture (variante la plus simple) l'emporte.
            if (retenue == null || e.getValue() > retenue.getValue()) {
                retenue = e;
            }
        }
        MrzResult r = retenue.getKey();
        return new LectureCin(r.cin(), r.nom(), r.prenom(), StatutLecture.CIN_CONFIRMEE,
                List.of(NOMS_A_RELIRE), dureeMs);
    }

    /** Aucune lecture valide : on renvoie ce qu'on a de mieux, tout est a verifier. */
    private static LectureCin depuisMeilleure(MrzResult meilleure, boolean budgetDepasse, long dureeMs) {
        MrzResult r = meilleure != null ? meilleure : MrzResult.introuvable();
        List<String> alertes = new ArrayList<>(r.alertes().stream().map(AlerteMrz::libelle).toList());
        if (r.nom() != null || r.prenom() != null) {
            alertes.add(NOMS_A_RELIRE);
        }
        if (budgetDepasse) {
            alertes.add(BUDGET_DEPASSE);
        }
        boolean vide = r.cin() == null && r.nom() == null && r.prenom() == null;
        return new LectureCin(r.cin(), r.nom(), r.prenom(),
                vide ? StatutLecture.ILLISIBLE : StatutLecture.A_VERIFIER, alertes, dureeMs);
    }

    /** Classement des lectures non valides : la plus complete et la moins alertee d'abord. */
    private static int score(MrzResult r) {
        int s = 0;
        if (r.mrzTrouvee()) s += 1;
        if (r.cin() != null) s += 2;
        if (r.nom() != null) s += 1;
        if (r.prenom() != null) s += 1;
        return s * 10 - r.alertes().size();
    }
}