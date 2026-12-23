package com.example.ocr.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Slf4j
@Component
public class LimiteurLectures extends OncePerRequestFilter {

    private static final String REPONSE_OCCUPE = "{\"type\":\"about:blank\",\"title\":\"Service occupe\",\"status\":503,"
            + "\"detail\":\"Trop de lectures en cours : reessayez dans quelques secondes.\"}";

    private final Semaphore places;
    private final long attenteMs;

    public LimiteurLectures(@Value("${ocr.lectures-simultanees:4}") int lecturesSimultanees,
                            @Value("${ocr.attente-ms:2000}") long attenteMs) {
        this.places = new Semaphore(lecturesSimultanees, true);
        this.attenteMs = attenteMs;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String chemin = request.getRequestURI();
        return !("POST".equalsIgnoreCase(request.getMethod())
                && (chemin.startsWith("/cin") || chemin.startsWith("/documents")));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!reserver()) {
            log.warn("Lecture refusee : trop de lectures en cours");
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setHeader("Retry-After", "2");
            response.setContentType("application/problem+json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write(REPONSE_OCCUPE);
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            places.release();
        }
    }

    private boolean reserver() {
        try {
            return places.tryAcquire(attenteMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}