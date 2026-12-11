package com.example.ocr.recto;

/** Resultat du controle des noms en arabe : confrontes aux noms en francais de la carte. */
public enum ControleArabe {
    /** Pas de nom en francais pour verifier (ou lecteur sans arabe) : a relire. */
    NON_CONTROLE,
    /** PaddleOCR-VL et le modele arabe lisent la meme chose, qui se prononce comme le nom francais. */
    CONFIRME,
    /** Un seul des deux modeles lit un nom qui se prononce comme le nom francais : c'est lui qui est garde. */
    DEPARTAGE_PAR_LATIN,
    /**
     * La lecture differait d'une lettre (point, hamza...) d'un nom de la liste des noms connus qui se
     * prononce comme le nom francais : c'est ce nom qui est garde (voir {@link NomsConnus}).
     */
    CORRIGE_PAR_LISTE,
    /** Aucune lecture ne correspond au nom francais (illisible, coupee...) : champ vide, l'agent le saisit. */
    DESACCORD
}
