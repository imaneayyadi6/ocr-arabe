package com.example.ocr.document;

/** Ce que l'on sait chercher dans un document sans donner d'etiquette. */
public enum TypeReference {
    TELEPHONE, EMAIL, CODE_BARRES, IBAN, RIB, ICE, CIN, DATE, MONTANT,
    /** Valeur ecrite a cote d'une etiquette demandee ({@code champs=N° facture}). */
    CHAMP
}
