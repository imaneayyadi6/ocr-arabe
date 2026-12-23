package com.example.ocr.document;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/** Transforme le XHTML rendu par Tika en lignes ; une ligne de tableau donne une ligne, cellules separees par une tabulation. */
final class TexteParLignes extends DefaultHandler {

    private static final Set<String> BLOCS = Set.of("p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "dt", "dd",
            "br", "pre", "blockquote", "table");
    private static final Set<String> IGNORES = Set.of("head", "style", "script");

    /** Texte trop long : la lecture est arretee, ce qui est deja lu est garde. */
    static final class TexteTropLong extends SAXException {
        private static final long serialVersionUID = 1L;
    }

    private final int caracteresMax;
    private final List<LigneDocument> lignes = new ArrayList<>();
    private final StringBuilder ligne = new StringBuilder();
    private int total;
    private int tableau;
    private int ignore;

    TexteParLignes(int caracteresMax) {
        this.caracteresMax = caracteresMax;
    }

    List<LigneDocument> lignes() {
        finDeLigne();
        return lignes;
    }

    @Override
    public void startElement(String uri, String nom, String q, Attributes a) {
        if (IGNORES.contains(nom)) {
            ignore++;
        } else if (nom.equals("tr")) {
            if (tableau++ == 0) {
                finDeLigne();
            }
        } else if (BLOCS.contains(nom)) {
            separer();
        }
    }

    @Override
    public void endElement(String uri, String nom, String q) {
        if (IGNORES.contains(nom)) {
            ignore--;
        } else if (nom.equals("tr")) {
            if (--tableau == 0) {
                finDeLigne();
            }
        } else if (nom.equals("td") || nom.equals("th")) {
            ligne.append('\t');
        } else if (BLOCS.contains(nom)) {
            separer();
        }
    }

    // dans une cellule, un paragraphe ne coupe pas la ligne du tableau
    private void separer() {
        if (tableau > 0) {
            ligne.append(' ');
        } else {
            finDeLigne();
        }
    }

    @Override
    public void characters(char[] c, int debut, int n) throws SAXException {
        if (ignore > 0) {
            return;
        }
        total += n;
        if (total > caracteresMax) {
            throw new TexteTropLong();
        }
        for (int i = debut; i < debut + n; i++) {
            if (c[i] == '\n' || c[i] == '\r') {
                separer();
            } else {
                ligne.append(c[i]);
            }
        }
    }

    @Override
    public void ignorableWhitespace(char[] c, int debut, int n) throws SAXException {
        characters(c, debut, n);
    }

    private void finDeLigne() {
        if (!ligne.toString().isBlank()) {
            lignes.add(new LigneDocument(ligne.toString().stripTrailing(), SourceTexte.TEXTE, null));
        }
        ligne.setLength(0);
    }
}
