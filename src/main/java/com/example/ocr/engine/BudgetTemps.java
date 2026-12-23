package com.example.ocr.engine;

/**
 * Temps maximum d'une lecture. On ne coupe pas un calcul en cours : avant chaque etape facultative
 * (nouvelle lecture, ligne suivante), le code demande {@link #epuise()} et s'arrete la si le temps est
 * passe. Un objet par requete.
 */
public final class BudgetTemps {

    private final long debut = System.nanoTime();
    private final long dureeNanos;
    private boolean depasse;

    private BudgetTemps(long dureeNanos) {
        this.dureeNanos = dureeNanos;
    }

    public static BudgetTemps de(long millisecondes) {
        return new BudgetTemps(millisecondes * 1_000_000L);
    }

    public static BudgetTemps illimite() {
        return new BudgetTemps(Long.MAX_VALUE);
    }

    /** A appeler seulement s'il reste une etape a faire : vrai, elle est abandonnee (voir {@link #depasse()}). */
    public boolean epuise() {
        if (!depasse && System.nanoTime() - debut > dureeNanos) {
            depasse = true;
        }
        return depasse;
    }

    /** Vrai si au moins une etape a ete abandonnee faute de temps. */
    public boolean depasse() {
        return depasse;
    }
}
