package com.example.ocr.engine;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.config.OcrProperties;
import com.example.ocr.recto.MotLu;
import net.sourceforge.tess4j.ITessAPI.TessPageIteratorLevel;
import net.sourceforge.tess4j.ITessAPI.TessPageSegMode;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.springframework.stereotype.Component;


@Slf4j
@Component
public class Tess4jEngine implements OcrEngine, MoteurTexte {

    /** Seuls caracteres possibles dans une MRZ. */
    static final String CARACTERES_MRZ = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789<";

    private final OcrProperties proprietes;

    public Tess4jEngine(OcrProperties proprietes) {
        this.proprietes = proprietes;
        Path modele = Path.of(proprietes.tessdata(), proprietes.langue() + ".traineddata");
        if (!Files.isRegularFile(modele)) {
            // Arret au demarrage plutot qu'une erreur a la premiere carte lue.
            throw new IllegalStateException("Modele Tesseract introuvable : " + modele
                    + " (verifier ocr.tessdata / variable OCR_TESSDATA)");
        }
        log.info("Moteur OCR pret : tessdata={}, langue={}", proprietes.tessdata(), proprietes.langue());
        
    }

    @Override
    public String lire(BufferedImage image) {
        Tesseract tesseract = new Tesseract();
        tesseract.setDatapath(proprietes.tessdata());
        tesseract.setLanguage(proprietes.langue());
        // Bloc de texte uniforme : les 3 lignes de la MRZ.
        tesseract.setPageSegMode(TessPageSegMode.PSM_SINGLE_BLOCK);
        tesseract.setVariable("tessedit_char_whitelist", CARACTERES_MRZ);
        // Pas de dictionnaire : la MRZ n'est pas du texte en anglais.
        tesseract.setVariable("load_system_dawg", "0");
        tesseract.setVariable("load_freq_dawg", "0");
        try {
            return tesseract.doOCR(image);
        } catch (TesseractException | RuntimeException e) {
            throw new MoteurOcrException("Le moteur OCR n'a pas pu lire l'image", e);
        }
    }

    @Override
    public String lireLigne(BufferedImage image, String langue) {
        Tesseract tesseract = texteLibre(langue, TessPageSegMode.PSM_SINGLE_LINE);
        try {
            return tesseract.doOCR(image);
        } catch (TesseractException | RuntimeException e) {
            throw new MoteurOcrException("Le moteur OCR n'a pas pu lire la ligne", e);
        }
    }

    @Override
    public List<MotLu> lireMots(BufferedImage image, String langue) {
        Tesseract tesseract = texteLibre(langue, TessPageSegMode.PSM_SPARSE_TEXT);
        try {
            return tesseract.getWords(image, TessPageIteratorLevel.RIL_WORD).stream()
                    .filter(w -> w.getText() != null && !w.getText().isBlank())
                    .map(w -> new MotLu(w.getText().trim(), w.getBoundingBox().x, w.getBoundingBox().y,
                            w.getBoundingBox().width, w.getBoundingBox().height))
                    .toList();
        } catch (RuntimeException e) {
            throw new MoteurOcrException("Le moteur OCR n'a pas pu lire les mots", e);
        }
    }

    @Override
    public boolean langueDisponible(String langue) {
        return Files.isRegularFile(Path.of(proprietes.tessdata(), langue + ".traineddata"));
    }

    /** Texte libre (recto) : pas de liste de caracteres, pas de dictionnaire. */
    private Tesseract texteLibre(String langue, int modeSegmentation) {
        Tesseract tesseract = new Tesseract();
        tesseract.setDatapath(proprietes.tessdata());
        tesseract.setLanguage(langue);
        tesseract.setPageSegMode(modeSegmentation);
        tesseract.setVariable("load_system_dawg", "0");
        tesseract.setVariable("load_freq_dawg", "0");
        return tesseract;
    }
}