package com.example.ocr.document;

public enum Fiabilite {
    /** Cle de controle juste (IBAN, RIB, code-barres a cle). */
    VERIFIE,
    /** Forme correcte, mais rien ne permet de la controler. */
    A_CONFIRMER,
    /** La cle de controle est fausse : erreur de lecture ou de saisie. */
    CLE_INVALIDE
}
