package com.example.ocr.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class LimiteurLecturesTest {

    @Test
    void au_dela_des_places_la_lecture_est_refusee_en_503() throws Exception {
        LimiteurLectures limiteur = new LimiteurLectures(1, 10);
        MockHttpServletResponse seconde = new MockHttpServletResponse();
        MockHttpServletResponse premiere = new MockHttpServletResponse();

        limiteur.doFilter(new MockHttpServletRequest("POST", "/cin/auto"), premiere,
                (req, res) -> limiteur.doFilter(new MockHttpServletRequest("POST", "/cin/recto"), seconde, (a, b) -> { }));

        assertThat(premiere.getStatus()).isEqualTo(200);
        assertThat(seconde.getStatus()).isEqualTo(503);
        assertThat(seconde.getHeader("Retry-After")).isEqualTo("2");
    }

    @Test
    void la_place_est_rendue_apres_chaque_lecture() throws Exception {
        LimiteurLectures limiteur = new LimiteurLectures(1, 10);
        AtomicInteger lectures = new AtomicInteger();

        for (int i = 0; i < 3; i++) {
            limiteur.doFilter(new MockHttpServletRequest("POST", "/cin/auto"), new MockHttpServletResponse(),
                    (req, res) -> lectures.incrementAndGet());
        }

        assertThat(lectures.get()).isEqualTo(3);
    }

    @Test
    void les_autres_routes_ne_sont_pas_limitees() throws Exception {
        LimiteurLectures limiteur = new LimiteurLectures(0, 10);
        AtomicInteger appels = new AtomicInteger();

        limiteur.doFilter(new MockHttpServletRequest("GET", "/actuator/health"), new MockHttpServletResponse(),
                (req, res) -> appels.incrementAndGet());

        assertThat(appels.get()).isEqualTo(1);
    }
}