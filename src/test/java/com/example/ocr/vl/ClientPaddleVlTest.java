package com.example.ocr.vl;

import java.awt.image.BufferedImage;
import com.example.ocr.engine.MoteurOcrException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientPaddleVlTest {

    @Test
    void lit_le_texte_d_une_reponse_chat_completions() {
        String json = """
                {"choices":[{"index":0,"message":{"role":"assistant","content":"زينب"}}]}""";

        assertThat(ClientPaddleVl.texte(json)).isEqualTo("زينب");
    }

    @Test
    void une_reponse_sans_texte_est_une_panne_du_moteur() {
        assertThatThrownBy(() -> ClientPaddleVl.texte("{\"choices\":[]}")).isInstanceOf(MoteurOcrException.class);
    }

    @Test
    void refuse_un_serveur_qui_n_est_pas_sur_ce_poste() {
        assertThat(ClientPaddleVl.estLocal("http://127.0.0.1:8090")).isTrue();
        assertThat(ClientPaddleVl.estLocal("http://localhost:8090/")).isTrue();
        assertThat(ClientPaddleVl.estLocal("https://api.example.com/v1")).isFalse();
        assertThat(ClientPaddleVl.estLocal("pas une url")).isFalse();

        assertThatThrownBy(() -> new ClientPaddleVl(new VlProperties("https://api.example.com", 1000, 1600)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void sans_url_paddleocr_vl_est_desactive() {
        assertThat(new ClientPaddleVl(new VlProperties("", 1000, 1600)).disponible()).isFalse();
        assertThat(new ClientPaddleVl(new VlProperties("http://127.0.0.1:8090", 1000, 1600)).disponible()).isTrue();
    }

    @Test
    void un_serveur_arrete_met_paddleocr_vl_en_pause() {
        // port 9 (discard) : rien n'y ecoute en local
        ClientPaddleVl client = new ClientPaddleVl(new VlProperties("http://127.0.0.1:9", 3000, 1600));

        assertThatThrownBy(() -> client.lire(new BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB)))
                .isInstanceOf(MoteurOcrException.class);
        assertThat(client.disponible()).isFalse();
    }

    @Test
    void reduit_les_grandes_photos_sans_les_deformer() {
        BufferedImage grande = new BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB);

        BufferedImage r = ClientPaddleVl.reduire(grande, 1600);

        assertThat(r.getWidth()).isEqualTo(1600);
        assertThat(r.getHeight()).isEqualTo(1200);
        assertThat(ClientPaddleVl.reduire(r, 1600)).isSameAs(r);
    }
}
