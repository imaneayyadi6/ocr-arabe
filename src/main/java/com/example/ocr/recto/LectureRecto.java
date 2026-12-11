package com.example.ocr.recto;

/**
 * Champs lus au recto de la CIN (en francais). Chaque champ peut etre null s'il n'a pas pu etre lu.
 * Rien n'est verifiable au recto (pas de chiffre de controle) : tout est a relire par l'agent.
 */
public record LectureRecto(String cin, String nom, String prenom) {

    public boolean vide() {
        return cin == null && nom == null && prenom == null;
    }
}