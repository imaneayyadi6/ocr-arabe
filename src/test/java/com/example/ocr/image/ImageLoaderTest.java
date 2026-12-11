package com.example.ocr.image;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chargement des fichiers envoyes. Les images sont generees par le test :
 * aucune vraie carte.
 */
class ImageLoaderTest {

    private static BufferedImage carteFictive() {
        BufferedImage img = new BufferedImage(640, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.LIGHT_GRAY);
        g.fillRect(0, 0, 640, 400);
        g.setColor(Color.BLACK);
        g.drawString("SPECIMEN", 40, 360);
        g.dispose();
        return img;
    }

    private static byte[] encoder(BufferedImage img, String format) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(img, format, out)).isTrue();
        return out.toByteArray();
    }

    @Test
    void charge_une_image_png_jpeg_ou_bmp() throws IOException {
        for (String format : new String[] { "png", "jpg", "bmp" }) {
            BufferedImage img = ImageLoader.charger(encoder(carteFictive(), format));

            assertThat(img.getWidth()).isEqualTo(640);
            assertThat(img.getHeight()).isEqualTo(400);
        }
    }

    @Test
    void charge_la_premiere_page_dun_pdf() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDImageXObject carte = LosslessFactory.createFromImage(doc, carteFictive());
            try (PDPageContentStream contenu = new PDPageContentStream(doc, page)) {
                contenu.drawImage(carte, 50, 500, 320, 200);
            }
            doc.addPage(new PDPage(PDRectangle.A4));
            doc.save(out);
        }

        BufferedImage img = ImageLoader.charger(out.toByteArray());

        // A4 (595 x 842 points) rendu a 200 dpi.
        assertThat(img.getWidth()).isBetween(1640, 1660);
        assertThat(img.getHeight()).isBetween(2330, 2345);
    }

    @Test
    void refuse_le_heic_avec_un_message_clair() {
        byte[] heic = Arrays.copyOf("\0\0\0\u0018ftypheic".getBytes(StandardCharsets.ISO_8859_1), 64);

        assertThatThrownBy(() -> ImageLoader.charger(heic))
                .isInstanceOf(FichierNonLisibleException.class)
                .hasMessageContaining("HEIC");
    }

    @Test
    void refuse_un_fichier_qui_nest_pas_une_image() {
        byte[] texte = "Ceci n'est pas une image, juste du texte.".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> ImageLoader.charger(texte))
                .isInstanceOf(FichierNonLisibleException.class)
                .hasMessageContaining("Format non pris en charge");
    }

    @Test
    void refuse_une_image_abimee() throws IOException {
        byte[] png = encoder(carteFictive(), "png");
        byte[] abime = Arrays.copyOf(png, 40);

        assertThatThrownBy(() -> ImageLoader.charger(abime))
                .isInstanceOf(FichierNonLisibleException.class);
    }

    @Test
    void refuse_un_pdf_abime() {
        byte[] pdf = Arrays.copyOf("%PDF-1.7\nn'importe quoi".getBytes(StandardCharsets.ISO_8859_1), 64);

        assertThatThrownBy(() -> ImageLoader.charger(pdf))
                .isInstanceOf(FichierNonLisibleException.class)
                .hasMessageContaining("PDF");
    }

    @Test
    void refuse_une_image_trop_grande_avant_de_la_decoder() throws IOException {
        byte[] png = encoder(carteFictive(), "png");

        assertThatThrownBy(() -> ImageLoader.charger(png, 1_000))
                .isInstanceOf(FichierNonLisibleException.class)
                .hasMessageContaining("trop grande");
    }
}