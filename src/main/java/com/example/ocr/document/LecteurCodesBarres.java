package com.example.ocr.document;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.GenericMultipleBarcodeReader;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Codes-barres et QR codes d'une image (ZXing, Java pur). */
@Component
public class LecteurCodesBarres {

    private static final Set<BarcodeFormat> FORMATS = EnumSet.of(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX,
            BarcodeFormat.PDF_417, BarcodeFormat.AZTEC, BarcodeFormat.CODE_128, BarcodeFormat.CODE_39,
            BarcodeFormat.CODE_93, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.ITF);
    /** Sans cle de controle obligatoire : une erreur de lecture peut passer. */
    private static final Set<BarcodeFormat> SANS_CLE = EnumSet.of(BarcodeFormat.CODE_39, BarcodeFormat.ITF);

    public List<ReferenceTrouvee> lire(BufferedImage image, Integer page) {
        Map<String, ReferenceTrouvee> codes = new LinkedHashMap<>();
        int l = image.getWidth(), h = image.getHeight();
        int[] pixels = image.getRGB(0, 0, l, h, null, 0, l);
        decoder(pixels, l, h, page, codes);
        // un code-barres vertical n'est pas vu : on relit la page tournee d'un quart de tour
        decoder(quartDeTour(pixels, l, h), h, l, page, codes);
        return List.copyOf(codes.values());
    }

    private static void decoder(int[] pixels, int l, int h, Integer page, Map<String, ReferenceTrouvee> codes) {
        Map<DecodeHintType, Object> options = new EnumMap<>(DecodeHintType.class);
        options.put(DecodeHintType.POSSIBLE_FORMATS, FORMATS);
        options.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        try {
            Result[] lus = new GenericMultipleBarcodeReader(new MultiFormatReader())
                    .decodeMultiple(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(l, h, pixels))), options);
            for (Result r : lus) {
                String valeur = r.getText();
                if (valeur == null || valeur.isBlank()) {
                    continue;
                }
                BarcodeFormat f = r.getBarcodeFormat();
                codes.putIfAbsent(f + "|" + valeur, new ReferenceTrouvee(TypeReference.CODE_BARRES, f.name(), valeur,
                        valeur, page, SourceTexte.CODE_BARRES,
                        SANS_CLE.contains(f) ? Fiabilite.A_CONFIRMER : Fiabilite.VERIFIE));
            }
        } catch (NotFoundException e) {
            // pas de code-barres : cas le plus courant
        }
    }

    private static int[] quartDeTour(int[] p, int l, int h) {
        int[] r = new int[p.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < l; x++) {
                r[x * h + (h - 1 - y)] = p[y * l + x];
            }
        }
        return r;
    }
}
