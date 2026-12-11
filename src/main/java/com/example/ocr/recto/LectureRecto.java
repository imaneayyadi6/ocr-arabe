package com.example.ocr.recto;

/**
 * Champs lus au recto de la CIN. Chaque champ peut etre null s'il n'a pas pu etre lu.
 * Le nom et le prenom en arabe ne sont lus que par PaddleOCR-VL.
 * Rien n'est verifiable au recto (pas de chiffre de controle) : tout est a relire par l'agent.
 *
 * @param controleArabe   resultat du controle croise des noms en arabe
 * @param nomSecondAvis    le nom en francais relu par le modele latin de PaddleOCR, s'il differe de
 *                         {@code nom} (null s'ils sont d'accord ou sans second avis) : a verifier
 * @param prenomSecondAvis pareil pour le prenom
 */
public record LectureRecto(String cin, String nom, String prenom, String nomArabe, String prenomArabe,
        ControleArabe controleArabe, String nomSecondAvis, String prenomSecondAvis) {

    public LectureRecto(String cin, String nom, String prenom, String nomArabe, String prenomArabe,
            ControleArabe controleArabe) {
        this(cin, nom, prenom, nomArabe, prenomArabe, controleArabe, null, null);
    }

    public LectureRecto(String cin, String nom, String prenom, String nomArabe, String prenomArabe) {
        this(cin, nom, prenom, nomArabe, prenomArabe, ControleArabe.NON_CONTROLE);
    }

    public LectureRecto(String cin, String nom, String prenom) {
        this(cin, nom, prenom, null, null);
    }

    public boolean vide() {
        return cin == null && nom == null && prenom == null && nomArabe == null && prenomArabe == null;
    }

    /** Meme lecture, avec les seconds avis sur le nom et le prenom en francais. */
    LectureRecto avecSecondsAvis(String nomSecondAvis, String prenomSecondAvis) {
        return new LectureRecto(cin, nom, prenom, nomArabe, prenomArabe, controleArabe, nomSecondAvis, prenomSecondAvis);
    }
}
