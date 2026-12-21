package com.example.ocr.document;

import com.example.ocr.paddle.ModelesPaddle;
import com.example.ocr.recto.BlocTexte;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Lit une page scannee ou photographiee avec les modeles ONNX (texte latin et chiffres). */
@Component
@RequiredArgsConstructor
public class LecteurPage {

    /** Un vide plus large que ce nombre de hauteurs de ligne separe deux colonnes. */
    private static final double VIDE_COLONNE = 1.2;

    private final ModelesPaddle modeles;

    public boolean disponible() {
        return modeles.disponible();
    }

    public List<LigneDocument> lire(BufferedImage image, Integer page) {
        return enLignes(modeles.lirePage(image), page);
    }

    /** Regroupe les blocs de meme hauteur sur une ligne, de gauche a droite. */
    static List<LigneDocument> enLignes(List<BlocTexte> blocs, Integer page) {
        List<BlocTexte> tries = new ArrayList<>(blocs);
        tries.sort(Comparator.comparingInt(LecteurPage::milieu));
        List<List<BlocTexte>> lignes = new ArrayList<>();
        for (BlocTexte b : tries) {
            List<BlocTexte> derniere = lignes.isEmpty() ? null : lignes.getLast();
            if (derniere != null && memeLigne(derniere.getLast(), b)) {
                derniere.add(b);
            } else {
                lignes.add(new ArrayList<>(List.of(b)));
            }
        }
        List<LigneDocument> res = new ArrayList<>();
        for (List<BlocTexte> l : lignes) {
            l.sort(Comparator.comparingInt(BlocTexte::x1));
            StringBuilder texte = new StringBuilder(l.getFirst().texte());
            for (int i = 1; i < l.size(); i++) {
                BlocTexte avant = l.get(i - 1), b = l.get(i);
                int hauteur = Math.min(avant.y2() - avant.y1(), b.y2() - b.y1());
                texte.append(b.x1() - avant.x2() > VIDE_COLONNE * hauteur ? '\t' : ' ').append(b.texte());
            }
            res.add(new LigneDocument(texte.toString(), SourceTexte.OCR, page));
        }
        return res;
    }

    private static boolean memeLigne(BlocTexte a, BlocTexte b) {
        int hauteur = Math.min(a.y2() - a.y1(), b.y2() - b.y1());
        return Math.abs(milieu(a) - milieu(b)) < 0.5 * hauteur;
    }

    private static int milieu(BlocTexte b) {
        return (b.y1() + b.y2()) / 2;
    }
}
