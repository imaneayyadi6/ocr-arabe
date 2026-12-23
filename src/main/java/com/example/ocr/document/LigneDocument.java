package com.example.ocr.document;

/**
 * Une ligne d'un document.
 *
 * @param texte  les cellules (tableau, colonnes) sont separees par une tabulation
 * @param page   numero de page a partir de 1 ; null si le format n'a pas de pages (Word, EPUB...)
 */
public record LigneDocument(String texte, SourceTexte source, Integer page) {
}
