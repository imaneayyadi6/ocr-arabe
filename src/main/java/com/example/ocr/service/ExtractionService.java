package com.example.ocr.service;

import com.example.ocr.document.ContenuDocument;
import com.example.ocr.document.ExtracteurReferences;
import com.example.ocr.document.Fiabilite;
import com.example.ocr.document.LecteurDocument;
import com.example.ocr.document.ReferenceTrouvee;
import com.example.ocr.document.SourceTexte;
import com.example.ocr.document.TypeReference;
import com.example.ocr.dto.response.ExtractionResponse;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** Extraction de references dans un document. Rien n'est conserve, aucune valeur n'est ecrite dans les logs. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExtractionService {

    static final String LU_PAR_OCR = "Certaines valeurs viennent d'une page scannee (source OCR) : relisez-les. "
            + "Le texte arabe des pages scannees n'est pas lu.";
    static final String CLE_FAUSSE = "Un IBAN ou un RIB a une cle de controle fausse : erreur de lecture ou de saisie";

    private final LecteurDocument lecteur;

    /** @param types vide : tous les types, sauf si des champs sont demandes (alors les champs seuls) */
    public ExtractionResponse extraire(byte[] contenu, String nom, Set<TypeReference> types, List<String> champs) {
        long debut = System.nanoTime();
        Set<TypeReference> voulus = EnumSet.noneOf(TypeReference.class);
        voulus.addAll(types);
        if (types.isEmpty() && champs.isEmpty()) {
            voulus.addAll(EnumSet.allOf(TypeReference.class));
        }
        voulus.remove(TypeReference.CHAMP);
        ContenuDocument doc = lecteur.lire(contenu, nom, voulus.contains(TypeReference.CODE_BARRES));
        List<ReferenceTrouvee> trouves = ExtracteurReferences.extraire(doc, voulus, champs);

        List<String> absents = new ArrayList<>();
        for (TypeReference t : types) {
            if (t != TypeReference.CHAMP && trouves.stream().noneMatch(r -> r.type() == t)) {
                absents.add(t.name());
            }
        }
        for (String c : champs) {
            if (trouves.stream().noneMatch(r -> r.type() == TypeReference.CHAMP && r.libelle().equals(c.strip()))) {
                absents.add(c.strip());
            }
        }
        List<String> alertes = new ArrayList<>(doc.alertes());
        if (doc.lignes().stream().anyMatch(l -> l.source() == SourceTexte.OCR)) {
            alertes.add(LU_PAR_OCR);
        }
        if (trouves.stream().anyMatch(r -> r.fiabilite() == Fiabilite.CLE_INVALIDE)) {
            alertes.add(CLE_FAUSSE);
        }
        long dureeMs = (System.nanoTime() - debut) / 1_000_000L;
        log.info("Extraction : {} lignes, {} valeurs trouvees, {} absentes, duree={} ms", doc.lignes().size(),
                trouves.size(), absents.size(), dureeMs);
        return new ExtractionResponse(doc.pages(), trouves, absents, alertes, dureeMs);
    }
}
