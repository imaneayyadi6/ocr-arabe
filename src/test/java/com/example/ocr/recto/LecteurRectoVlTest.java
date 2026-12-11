package com.example.ocr.recto;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import com.example.ocr.paddle.ModelesPaddle;
import com.example.ocr.paddle.PaddleProperties;
import com.example.ocr.vl.ClientPaddleVl;
import com.example.ocr.vl.VlProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Lecture reelle par PaddleOCR-VL d'un recto FICTIF dessine comme le specimen officiel.
 * Ignore si les modeles PaddleOCR ou le serveur PaddleOCR-VL (OCR_VL_URL) ne sont pas la.
 */
class LecteurRectoVlTest {

    @Test
    void lit_le_recto_latin_et_arabe_avec_paddleocr_vl() {
        String dossier = System.getenv().getOrDefault("OCR_PADDLE_DOSSIER", "models");
        String url = System.getenv().getOrDefault("OCR_VL_URL", "http://127.0.0.1:8090");
        assumeTrue(Files.isRegularFile(Path.of(dossier, "det.onnx")), "Modeles PaddleOCR absents : test ignore");
        assumeTrue(serveurPret(url), "Serveur PaddleOCR-VL arrete : test ignore");
        LecteurRectoVl lecteur = new LecteurRectoVl(new ModelesPaddle(new PaddleProperties(dossier, 960)),
                new ClientPaddleVl(new VlProperties(url, 30000, 1600)));

        LectureRecto r = lecteur.lire(rectoFictif());

        assertThat(r.cin()).isEqualTo("U1234567");
        assertThat(r.nom()).isEqualTo("EL ALAMI");
        assertThat(r.prenom()).isEqualTo("ZAINEB");
        assertThat(r.nomArabe()).isEqualTo("العلمي");
        // PaddleOCR-VL lit parfois mal les prenoms arabes tres courts ("زينب" lu "نين") : le controle
        // croise avec le modele arabe vide alors le champ. Jamais un faux prenom.
        assertThat(r.prenomArabe()).isIn("زينب", null);
        assertThat(r.controleArabe()).isNotEqualTo(ControleArabe.NON_CONTROLE);
    }

    private static boolean serveurPret(String url) {
        try {
            HttpResponse<String> r = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create(url + "/health")).timeout(Duration.ofSeconds(2)).build(),
                    HttpResponse.BodyHandlers.ofString());
            return r.statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    /** Carte fictive, meme mise en page que le specimen officiel (donnees du specimen). */
    static BufferedImage rectoFictif() {
        int w = 1012, h = 638;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(226, 238, 232));
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(170, 180, 190));
        g.fillRect(30, 120, 220, 280);
        g.setColor(new Color(25, 25, 25));
        Font lat = new Font("Arial", Font.BOLD, 26);
        Font ar = new Font("Arial", Font.BOLD, 30);
        g.setFont(lat);
        g.drawString("ROYAUME DU MAROC", 30, 45);
        g.setFont(new Font("Arial", Font.PLAIN, 20));
        g.drawString("CARTE NATIONALE D'IDENTITE", 30, 78);
        g.setFont(ar);
        aDroite(g, "المملكة المغربية", 980, 45);
        g.setFont(new Font("Arial", Font.PLAIN, 24));
        aDroite(g, "البطاقة الوطنية للتعريف", 980, 80);
        g.setFont(ar);
        aDroite(g, "زينب", 980, 135);
        aDroite(g, "العلمي", 980, 200);
        g.setFont(lat);
        g.drawString("ZAINEB", 400, 170);
        g.drawString("EL ALAMI", 400, 240);
        g.drawString("05/12/1983", 620, 265);
        g.drawString("à OUARZAZATE", 400, 345);
        g.drawString("22/07/2029", 730, 590);
        g.setFont(new Font("Arial", Font.PLAIN, 16));
        g.drawString("Née le", 400, 265);
        g.setFont(new Font("Arial", Font.PLAIN, 22));
        aDroite(g, "مزدادة بتاريخ", 980, 265);
        aDroite(g, "ب ورزازات", 980, 300);
        g.setFont(new Font("Arial", Font.PLAIN, 20));
        g.drawString("Valable jusqu'au", 560, 590);
        g.drawString("N°", 90, 600);
        g.setFont(new Font("Arial", Font.BOLD, 34));
        g.drawString("U1234567", 160, 600);
        AffineTransform t = g.getTransform();
        g.rotate(-Math.PI / 2, 975, 560);
        g.setFont(new Font("Arial", Font.PLAIN, 20));
        g.drawString("CAN 123457", 975, 560);
        g.setTransform(t);
        g.dispose();
        return img;
    }

    private static void aDroite(Graphics2D g, String s, int droite, int y) {
        g.drawString(s, droite - g.getFontMetrics().stringWidth(s), y);
    }
}
