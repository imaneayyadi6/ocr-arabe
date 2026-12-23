package com.example.ocr.document;

import com.example.ocr.image.FichierNonLisibleException;
import com.example.ocr.image.FormatImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.tika.config.TikaConfig;
import org.apache.tika.exception.EncryptedDocumentException;
import org.apache.tika.exception.TikaException;
import org.apache.tika.extractor.EmbeddedDocumentExtractor;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.mime.MediaType;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.springframework.stereotype.Component;
import org.xml.sax.ContentHandler;
import org.xml.sax.SAXException;

/**
 * Texte et images des documents bureautiques et livres : Word, Excel, PowerPoint, OpenOffice, EPUB,
 * RTF, HTML, texte (Apache Tika). Les fichiers joints autres que des images sont ignores.
 */
@Component
public class LecteurBureautique {

    static final int CARACTERES_MAX = 5_000_000;
    static final int IMAGES_MAX = 20;
    private static final int OCTETS_IMAGE_MAX = 10_000_000;

    private final TikaConfig config = TikaConfig.getDefaultConfig();
    private final AutoDetectParser lecteur = new AutoDetectParser(config);

    record Resultat(List<LigneDocument> lignes, List<byte[]> images, boolean tronque, boolean imagesIgnorees) {
    }

    /** Type reel du fichier, d'apres son contenu ; le nom ne sert que si le contenu ne suffit pas (CSV). */
    public MediaType type(byte[] contenu, String nom) {
        try (TikaInputStream in = TikaInputStream.get(contenu)) {
            return config.getDetector().detect(in, metadonnees(nom));
        } catch (IOException | RuntimeException e) {
            return MediaType.OCTET_STREAM;
        }
    }

    static boolean accepte(MediaType type) {
        String s = type.getSubtype();
        return type.getType().equals("text") || type.getType().equals("application")
                && (s.equals("msword") || s.equals("rtf") || s.equals("epub+zip") || s.equals("xhtml+xml")
                        || s.equals("xml") || s.equals("x-tika-msoffice") || s.equals("x-tika-ooxml")
                        || s.startsWith("vnd.openxmlformats-officedocument.") || s.startsWith("vnd.ms-excel")
                        || s.startsWith("vnd.ms-word") || s.startsWith("vnd.ms-powerpoint")
                        || s.startsWith("vnd.oasis.opendocument."));
    }

    static boolean tableur(MediaType type) {
        String s = type.getSubtype();
        return s.contains("excel") || s.contains("spreadsheet") || s.equals("csv");
    }

    Resultat lire(byte[] contenu, String nom) {
        TexteParLignes texte = new TexteParLignes(CARACTERES_MAX);
        Images images = new Images();
        ParseContext contexte = new ParseContext();
        contexte.set(EmbeddedDocumentExtractor.class, images);
        boolean tronque = false;
        try (TikaInputStream in = TikaInputStream.get(contenu)) {
            lecteur.parse(in, texte, metadonnees(nom), contexte);
        } catch (EncryptedDocumentException e) {
            throw new FichierNonLisibleException("Document protege par mot de passe : envoyez-le sans protection.", e);
        } catch (IOException | SAXException | TikaException | RuntimeException e) {
            if (!tropLong(e)) {
                throw new FichierNonLisibleException("Document abime, protege ou illisible.", e);
            }
            tronque = true;
        }
        return new Resultat(texte.lignes(), images.contenus, tronque, images.ignorees);
    }

    private static boolean tropLong(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof TexteParLignes.TexteTropLong) {
                return true;
            }
        }
        return false;
    }

    private static Metadata metadonnees(String nom) {
        Metadata m = new Metadata();
        if (nom != null && !nom.isBlank()) {
            m.set(TikaCoreProperties.RESOURCE_NAME_KEY, nom);
        }
        return m;
    }

    /** Garde les images du document (codes-barres, pages scannees collees dans Word). */
    private static final class Images implements EmbeddedDocumentExtractor {

        private final List<byte[]> contenus = new ArrayList<>();
        private boolean ignorees;

        @Override
        public boolean shouldParseEmbedded(Metadata m) {
            return true;
        }

        @Override
        public void parseEmbedded(InputStream in, ContentHandler h, Metadata m, boolean html) throws IOException {
            byte[] c = in.readNBytes(OCTETS_IMAGE_MAX + 1);
            if (!FormatImage.detecter(c).accepte()
                    || FormatImage.detecter(c) == FormatImage.PDF) {
                return;
            }
            if (contenus.size() >= IMAGES_MAX || c.length > OCTETS_IMAGE_MAX) {
                ignorees = true;
                return;
            }
            contenus.add(c);
        }
    }
}
