package com.example.ocr.recto;

/**
 * Champs lus au recto de la CIN. Chaque champ peut etre null s'il n'a pas pu etre lu.
 * Le nom et le prenom en arabe sont lus par le modele arabe de PaddleOCR ({@link LecteurNomsArabes}).
 * Rien n'est verifiable au recto (pas de chiffre de controle) : tout est a relire par l'agent.
 *
 * @param controleArabe resultat du controle des noms en arabe (confrontes aux noms en francais)
 */
public record LectureRecto(String cin, String nom, String prenom, String nomArabe, String prenomArabe,
        ControleArabe controleArabe) {

    public LectureRecto(String cin, String nom, String prenom, String nomArabe, String prenomArabe) {
        this(cin, nom, prenom, nomArabe, prenomArabe, ControleArabe.NON_CONTROLE);
    }

    public LectureRecto(String cin, String nom, String prenom) {
        this(cin, nom, prenom, null, null);
    }

    public boolean vide() {
        return cin == null && nom == null && prenom == null && nomArabe == null && prenomArabe == null;
    }
}
