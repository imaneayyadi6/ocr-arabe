package com.example.ocr.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Toutes les valeurs sont fictives (l'IBAN MA est l'exemple public du registre SWIFT). */
class ExtracteurReferencesTest {

    private static List<ReferenceTrouvee> lire(TypeReference type, boolean tableur, String... lignes) {
        return ExtracteurReferences.extraire(doc(tableur, lignes), EnumSet.of(type), List.of());
    }

    private static ContenuDocument doc(boolean tableur, String... lignes) {
        return new ContenuDocument(1, tableur, Arrays.stream(lignes)
                .map(l -> new LigneDocument(l, SourceTexte.TEXTE, 1)).toList(), List.of(), List.of());
    }

    private static List<String> valeurs(TypeReference type, String... lignes) {
        return lire(type, false, lignes).stream().map(ReferenceTrouvee::valeur).toList();
    }

    private static List<String> champ(String champ, String... lignes) {
        return ExtracteurReferences.extraire(doc(false, lignes), EnumSet.noneOf(TypeReference.class), List.of(champ))
                .stream().map(ReferenceTrouvee::valeur).toList();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Tél : 0612345678 | +212612345678",
            "GSM 06 12 34 56 78 (bureau) | +212612345678",
            "05.22.11.22.33 | +212522112233",
            "0522-112233 | +212522112233",
            "+212 6 12 34 56 78 | +212612345678",
            "+212 (0)6 12 34 56 78 | +212612345678",
            "(+212) 522 11 22 33 | +212522112233",
            "00212612345678 | +212612345678",
            "+33 1 23 45 67 89 | +33123456789" })
    void telephones(String ligne, String attendu) {
        assertThat(valeurs(TypeReference.TELEPHONE, ligne)).containsExactly(attendu);
    }

    @Test
    void deux_telephones_sur_une_ligne() {
        assertThat(valeurs(TypeReference.TELEPHONE, "0522112233 / 0661223344")).containsExactly("+212522112233",
                "+212661223344");
    }

    @ParameterizedTest
    @ValueSource(strings = { "Facture 2026061234567899", "REF0612345678", "007810000012345678901234",
            "12/06/2026", "061234567", "001234567000089" })
    void pas_des_telephones(String ligne) {
        assertThat(valeurs(TypeReference.TELEPHONE, ligne)).isEmpty();
    }

    @Test
    void zero_perdu_seulement_dans_un_tableur() {
        assertThat(lire(TypeReference.TELEPHONE, true, "Client A\t612345678\t100")).singleElement()
                .extracting(ReferenceTrouvee::valeur).isEqualTo("+212612345678");
        assertThat(valeurs(TypeReference.TELEPHONE, "Client A\t612345678\t100")).isEmpty();
    }

    @Test
    void iban_et_rib_avec_leur_cle() {
        assertThat(lire(TypeReference.IBAN, false, "IBAN MA64 0115 1900 0001 2050 0053 4921 BIC BCMAMAMC"))
                .singleElement().satisfies(r -> {
                    assertThat(r.valeur()).isEqualTo("MA64011519000001205000534921");
                    assertThat(r.fiabilite()).isEqualTo(Fiabilite.VERIFIE);
                });
        assertThat(lire(TypeReference.IBAN, false, "IBAN MA64 0115 1900 0001 2050 0053 4927")).singleElement()
                .extracting(ReferenceTrouvee::fiabilite).isEqualTo(Fiabilite.CLE_INVALIDE);
        assertThat(lire(TypeReference.RIB, false, "RIB : 011 519 0000012050005349 21")).singleElement()
                .extracting(ReferenceTrouvee::fiabilite).isEqualTo(Fiabilite.VERIFIE);
    }

    @Test
    void ice_email_cin_date_montant() {
        assertThat(valeurs(TypeReference.ICE, "ICE : 001234567000089")).containsExactly("001234567000089");
        assertThat(valeurs(TypeReference.EMAIL, "Mail: Contact@Exemple.ma.")).containsExactly("contact@exemple.ma");
        assertThat(valeurs(TypeReference.CIN, "CIN n° AB123456")).containsExactly("AB123456");
        assertThat(valeurs(TypeReference.CIN, "Titulaire de la CIN A123456")).containsExactly("A123456");
        assertThat(valeurs(TypeReference.CIN, "Commande AB123456")).isEmpty();
        assertThat(valeurs(TypeReference.DATE, "le 12/03/2026, puis 1er août 2026 et 2026-12-31 ; 45/13/2026"))
                .containsExactlyInAnyOrder("2026-03-12", "2026-08-01", "2026-12-31");
        assertThat(valeurs(TypeReference.MONTANT, "Total 1 234,56 DH ou 1.500,00 MAD ou 99 €")).containsExactly(
                "1234.56 MAD", "1500.00 MAD", "99 EUR");
    }

    @Test
    void champ_a_cote_de_l_etiquette() {
        assertThat(champ("N° facture", "Numéro de facture : FA-2026/001 du 12/03/2026")).containsExactly("FA-2026/001");
        assertThat(champ("N° facture", "N°Facture: FA-7 Date : 12/03/2026")).containsExactly("FA-7");
        assertThat(champ("facture n°", "FACTURE Nº 42")).containsExactly("42");
        assertThat(champ("Nom du client", "Nom du client : Société Alpha Ville : Rabat")).containsExactly("Société Alpha");
        assertThat(champ("Référence", "En référence à votre courrier", "Référence : RX-55")).containsExactly("RX-55");
        assertThat(champ("Matricule", "aucune mention ici")).isEmpty();
    }

    @Test
    void mots_colles_par_l_ocr() {
        assertThat(champ("Total TTC", "TotalTTC\t1500,00DH")).containsExactly("1500,00DH");
        assertThat(champ("N° facture", "FactureN°FA-2026-0417\tDate:12/03/2026")).containsExactly("FA-2026-0417");
        assertThat(champ("N° facture", "Facture N° FA-2026-0417")).containsExactly("FA-2026-0417");
        assertThat(valeurs(TypeReference.EMAIL, "Tel.0522112233-contact@exemple.ma")).containsExactly("contact@exemple.ma");
        assertThat(valeurs(TypeReference.EMAIL, "0612345678@exemple.ma")).containsExactly("0612345678@exemple.ma");
    }

    @Test
    void champ_dans_un_tableau() {
        assertThat(champ("Référence", "Référence\tRX-55")).containsExactly("RX-55");
        assertThat(champ("N° facture", "N° facture\tDate\tClient", "FA-9\t12/03/2026\tAlpha")).containsExactly("FA-9");
        assertThat(champ("N° commande", "N° commande :", "CMD-31")).containsExactly("CMD-31");
    }
}
