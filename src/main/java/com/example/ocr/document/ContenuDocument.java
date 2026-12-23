package com.example.ocr.document;

import java.util.List;

/**
 * Tout ce qui a ete lu dans un document.
 *
 * @param pages   nombre de pages, null si le format n'en a pas
 * @param tableur vrai pour Excel et equivalents (les numeros y perdent souvent leur premier zero)
 */
public record ContenuDocument(Integer pages, boolean tableur, List<LigneDocument> lignes,
        List<ReferenceTrouvee> codes, List<String> alertes) {
}
