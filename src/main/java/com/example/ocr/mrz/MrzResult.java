package com.example.ocr.mrz;

import java.util.List;

/**
 * Resultat de l'analyse d'un texte MRZ.
 *
 * @param cin         CIN extraite de la zone de donnees optionnelles, ou null
 * @param nom         nom (ligne 3, avant "<<"), ou null
 * @param prenom      prenom (ligne 3, apres "<<"), ou null
 * @param mrzTrouvee  vrai si 3 lignes MRZ ont ete reconnues
 * @param controlesOk vrai si les 4 chiffres de controle ICAO sont corrects
 * @param alertes     anomalies relevees (liste vide si aucune)
 */
public record MrzResult(
        String cin,
        String nom,
        String prenom,
        boolean mrzTrouvee,
        boolean controlesOk,
        List<AlerteMrz> alertes) {

    public MrzResult {
        alertes = List.copyOf(alertes);
    }

    /** Resultat renvoye quand aucune MRZ n'a pu etre reconnue. */
    public static MrzResult introuvable() {
        return new MrzResult(null, null, null, false, false, List.of(AlerteMrz.MRZ_INTROUVABLE));
    }

    /**
     * Vrai si l'agent doit verifier la saisie : controles en echec ou champ manquant.
     * Le nom et le prenom n'ont pas de chiffre de controle : leur fiabilite
     * est evaluee par le service (vote entre plusieurs lectures).
     */
    public boolean aVerifier() {
        return !controlesOk || cin == null || nom == null || prenom == null;
    }
}