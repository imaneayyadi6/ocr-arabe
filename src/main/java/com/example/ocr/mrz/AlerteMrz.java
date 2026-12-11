package com.example.ocr.mrz;

/**
 * Anomalies relevees lors de la lecture de la MRZ.
 * Le libelle est destine a l'agent : il ne contient jamais de donnee personnelle.
 */
public enum AlerteMrz {

    MRZ_INTROUVABLE("Zone MRZ introuvable sur l'image"),
    CONTROLE_DOCUMENT("Chiffre de controle du numero de document incorrect"),
    CONTROLE_NAISSANCE("Chiffre de controle de la date de naissance incorrect"),
    CONTROLE_EXPIRATION("Chiffre de controle de la date d'expiration incorrect"),
    CONTROLE_GLOBAL("Chiffre de controle global incorrect"),
    CIN_NON_LUE("CIN non lue"),
    NOM_NON_LU("Nom non lu"),
    PRENOM_NON_LU("Prenom non lu");

    private final String libelle;

    AlerteMrz(String libelle) {
        this.libelle = libelle;
    }

    public String libelle() {
        return libelle;
    }
}