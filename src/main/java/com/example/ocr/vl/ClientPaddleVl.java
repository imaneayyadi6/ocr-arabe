package com.example.ocr.vl;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import lombok.extern.slf4j.Slf4j;
import com.example.ocr.engine.MoteurOcrException;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Appelle le modele PaddleOCR-VL (Baidu) servi par llama-server, via son API compatible OpenAI
 * ({@code POST /v1/chat/completions}). Le modele recoit l'image et la tache {@code "OCR:"} et
 * renvoie tout le texte de la carte (latin et arabe), ligne par ligne.
 *
 * <p>Le serveur doit tourner sur ce poste : l'image de la carte ne doit jamais partir vers un
 * service externe. Rien de ce qui est lu n'est journalise.
 */
@Slf4j
@Component
public class ClientPaddleVl {

    static final String TACHE_OCR = "OCR:";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final long PAUSE_APRES_PANNE_NS = 30_000_000_000L;

    private final VlProperties proprietes;
    private final HttpClient http;
    private volatile long enPanneDepuis = System.nanoTime() - PAUSE_APRES_PANNE_NS - 1;

    public ClientPaddleVl(VlProperties proprietes) {
        this.proprietes = proprietes;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        if (!proprietes.active()) {
            log.info("PaddleOCR-VL desactive (ocr.vl.url vide) : recto lu par PaddleOCR classique");
            return;
        }
        if (!estLocal(proprietes.url())) {
            throw new IllegalStateException("ocr.vl.url doit pointer vers ce poste (localhost) : "
                    + "aucune image de CIN ne doit partir vers un service externe");
        }
        log.info("PaddleOCR-VL configure : {}", proprietes.url());
    }

    /** Configure, et pas en panne recente (apres une panne, on n'essaie plus pendant 30 s). */
    public boolean disponible() {
        return proprietes.active() && System.nanoTime() - enPanneDepuis > PAUSE_APRES_PANNE_NS;
    }

    private void signalerPanne() {
        enPanneDepuis = System.nanoTime();
        log.warn("PaddleOCR-VL injoignable sur {} : recto lu par PaddleOCR classique pendant 30 s "
                + "(llama-server est-il lance ?)", proprietes.url());
    }

    /**
     * Texte complet de l'image, tel que lu par le modele.
     *
     * @throws MoteurOcrException serveur arrete, trop lent ou reponse inattendue
     */
    public String lire(BufferedImage image) {
        String corps = JSON.writeValueAsString(Map.of(
                "temperature", 0,
                "max_tokens", 1024,
                "messages", List.of(Map.of("role", "user", "content", List.of(
                        Map.of("type", "image_url", "image_url", Map.of("url", enDataUrl(image))),
                        Map.of("type", "text", "text", TACHE_OCR))))));
        HttpRequest requete = HttpRequest.newBuilder(URI.create(base() + "/v1/chat/completions"))
                .timeout(Duration.ofMillis(proprietes.timeoutMs()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(corps))
                .build();
        try {
            HttpResponse<String> reponse = http.send(requete, HttpResponse.BodyHandlers.ofString());
            if (reponse.statusCode() != 200) {
                throw new MoteurOcrException("PaddleOCR-VL a repondu " + reponse.statusCode(), null);
            }
            return texte(reponse.body());
        } catch (IOException e) {
            signalerPanne();
            throw new MoteurOcrException("PaddleOCR-VL injoignable", e);
        } catch (JacksonException e) {
            throw new MoteurOcrException("Reponse PaddleOCR-VL illisible", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MoteurOcrException("Lecture PaddleOCR-VL interrompue", e);
        }
    }

    /** Contenu du message de l'assistant dans une reponse /v1/chat/completions. */
    static String texte(String reponseJson) {
        JsonNode contenu = JSON.readTree(reponseJson).path("choices").path(0).path("message").path("content");
        if (!contenu.isString()) {
            throw new MoteurOcrException("Reponse PaddleOCR-VL sans texte", null);
        }
        return contenu.asString();
    }

    private String enDataUrl(BufferedImage image) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(reduire(image, proprietes.coteMax()), "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            throw new MoteurOcrException("Image non encodable pour PaddleOCR-VL", e);
        }
    }

    static BufferedImage reduire(BufferedImage image, int coteMax) {
        int cote = Math.max(image.getWidth(), image.getHeight());
        boolean rgb = image.getType() == BufferedImage.TYPE_INT_RGB;
        if (cote <= coteMax && rgb) {
            return image;
        }
        double f = Math.min(1.0, (double) coteMax / cote);
        int w = Math.max(1, (int) Math.round(image.getWidth() * f));
        int h = Math.max(1, (int) Math.round(image.getHeight() * f));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(image, 0, 0, w, h, java.awt.Color.WHITE, null);
        g.dispose();
        return out;
    }

    private String base() {
        String u = proprietes.url().strip();
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    static boolean estLocal(String url) {
        try {
            String hote = URI.create(url.strip()).getHost();
            return hote != null && ("localhost".equalsIgnoreCase(hote) || InetAddress.getByName(hote).isLoopbackAddress());
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
    }
}
