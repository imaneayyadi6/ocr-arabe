package com.example.ocr.image;

/**
 * Format d'un fichier recu, reconnu par ses premiers octets (signature).
 *
 * <p>
 * On ne fait pas confiance a l'extension ni au Content-Type envoyes par le
 * navigateur :
 * seule la signature du fichier compte.
 */
public enum FormatImage {

    JPEG(true),
    PNG(true),
    BMP(true),
    TIFF(true),
    WEBP(true),
    PDF(true),
    /**
     * Photo iPhone : non lisible en Java pur, l'agent doit envoyer une photo JPEG.
     */
    HEIC(false),
    INCONNU(false);

    private final boolean accepte;

    FormatImage(boolean accepte) {
        this.accepte = accepte;
    }

    public boolean accepte() {
        return accepte;
    }

    public static FormatImage detecter(byte[] c) {
        if (c == null || c.length < 12) {
            return INCONNU;
        }
        if (u(c, 0) == 0xFF && u(c, 1) == 0xD8 && u(c, 2) == 0xFF) {
            return JPEG;
        }
        if (u(c, 0) == 0x89 && texte(c, 1, "PNG")) {
            return PNG;
        }
        if (texte(c, 0, "%PDF")) {
            return PDF;
        }
        if (texte(c, 0, "BM")) {
            return BMP;
        }
        if ((texte(c, 0, "II") && u(c, 2) == 0x2A && u(c, 3) == 0x00)
                || (texte(c, 0, "MM") && u(c, 2) == 0x00 && u(c, 3) == 0x2A)) {
            return TIFF;
        }
        if (texte(c, 0, "RIFF") && texte(c, 8, "WEBP")) {
            return WEBP;
        }
        if (texte(c, 4, "ftyp") && (texte(c, 8, "heic") || texte(c, 8, "heix")
                || texte(c, 8, "hevc") || texte(c, 8, "mif1") || texte(c, 8, "msf1"))) {
            return HEIC;
        }
        return INCONNU;
    }

    private static int u(byte[] c, int i) {
        return c[i] & 0xFF;
    }

    private static boolean texte(byte[] c, int debut, String attendu) {
        if (c.length < debut + attendu.length()) {
            return false;
        }
        for (int i = 0; i < attendu.length(); i++) {
            if (c[debut + i] != (byte) attendu.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}