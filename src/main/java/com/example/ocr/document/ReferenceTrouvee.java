package com.example.ocr.document;

import io.swagger.v3.oas.annotations.media.Schema;

public record ReferenceTrouvee(
        TypeReference type,
        @Schema(description = "Etiquette demandee (type CHAMP) ou format du code-barres", example = "N° facture")
        String libelle,
        @Schema(description = "Valeur mise en forme", example = "+212612345678") String valeur,
        @Schema(description = "Valeur telle qu'ecrite dans le document", example = "06 12 34 56 78") String texteLu,
        @Schema(description = "Page (a partir de 1), vide si le format n'a pas de pages") Integer page,
        SourceTexte source,
        Fiabilite fiabilite) {
}
