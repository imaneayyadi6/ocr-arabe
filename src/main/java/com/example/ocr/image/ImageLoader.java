package com.example.ocr.image;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;


public final class ImageLoader {


    static final float DPI_PDF = 200f;

    static final long PIXELS_MAX = 40_000_000L;

    static {
        // Enregistre les lecteurs supplementaires (WEBP, TIFF de TwelveMonkeys) meme
        // depuis le jar Spring Boot.
        ImageIO.scanForPlugins();
    }

    private ImageLoader() {
    }

    public static BufferedImage charger(byte[] contenu) {
        return charger(contenu, PIXELS_MAX);
    }

    static BufferedImage charger(byte[] contenu, long pixelsMax) {
        FormatImage format = FormatImage.detecter(contenu);
        if (format == FormatImage.HEIC) {
            throw new FichierNonLisibleException(
                    "Format HEIC (photo iPhone) non pris en charge : envoyez la photo en JPEG.");
        }
        if (!format.accepte()) {
            throw new FichierNonLisibleException(
                    "Format non pris en charge : envoyez une image JPEG, PNG, BMP, TIFF, WEBP ou un PDF.");
        }
        return format == FormatImage.PDF ? premierePagePdf(contenu, pixelsMax) : image(contenu, pixelsMax);
    }

    private static BufferedImage image(byte[] contenu, long pixelsMax) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(contenu))) {
            Iterator<ImageReader> lecteurs = ImageIO.getImageReaders(in);
            if (!lecteurs.hasNext()) {
                throw new FichierNonLisibleException("Aucun lecteur disponible pour ce type d'image.");
            }
            ImageReader lecteur = lecteurs.next();
            try {
                lecteur.setInput(in, true, true);
                // On lit la taille dans l'en-tete AVANT de decoder les pixels.
                verifierTaille((long) lecteur.getWidth(0) * lecteur.getHeight(0), pixelsMax);
                BufferedImage img = lecteur.read(0);
                if (img == null) {
                    throw new FichierNonLisibleException("Image vide ou abimee.");
                }
                return OrientationExif.redresser(img, OrientationExif.lire(contenu));
            } finally {
                lecteur.dispose();
            }
        } catch (FichierNonLisibleException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new FichierNonLisibleException("Image abimee ou illisible.", e);
        }
    }

    private static BufferedImage premierePagePdf(byte[] contenu, long pixelsMax) {
        try (PDDocument pdf = Loader.loadPDF(contenu)) {
            if (pdf.getNumberOfPages() == 0) {
                throw new FichierNonLisibleException("Le PDF ne contient aucune page.");
            }
            var taille = pdf.getPage(0).getMediaBox();
            double echelle = DPI_PDF / 72.0;
            verifierTaille((long) (taille.getWidth() * echelle) * (long) (taille.getHeight() * echelle), pixelsMax);
            return new PDFRenderer(pdf).renderImageWithDPI(0, DPI_PDF, ImageType.GRAY);
        } catch (FichierNonLisibleException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // Inclut les PDF proteges par mot de passe.
            throw new FichierNonLisibleException("PDF abime, protege ou illisible.", e);
        }
    }

    private static void verifierTaille(long pixels, long pixelsMax) {
        if (pixels <= 0 || pixels > pixelsMax) {
            throw new FichierNonLisibleException("Image trop grande : reduisez la resolution de la photo.");
        }
    }
}