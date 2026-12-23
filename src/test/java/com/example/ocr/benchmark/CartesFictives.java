package com.example.ocr.benchmark;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.util.List;
import java.util.Random;
import com.example.ocr.mrz.MrzFictive;

/** Dessine des CIN entierement FICTIVES (recto et verso), marquees SPECIMEN. Aucune vraie donnee. */
final class CartesFictives {

    private static final int W = 1120;
    private static final int H = 630;
    private static final String[] POLICES = { "Arial", "Tahoma", "Times New Roman" };

    record Personne(String cin, String prenom, String nom, String prenomArabe, String nomArabe) {
    }

    /** Noms inventes par combinaison de prenoms et de noms courants, plus des noms choisis hors de la liste. */
    static final List<Personne> PERSONNES = List.of(
            p("U167173", "SANAE", "GUESSOUS", "سناء", "كسوس"),
            p("EI959893", "ABDELKARIM", "AZIZI", "عبد الكريم", "العزيزي"),
            p("JZ839408", "JAMILA", "EL AMRI", "جميلة", "العمري"),
            p("S843959", "FOUAD", "MEKOUAR", "فؤاد", "مكوار"),
            p("BK204817", "KARIMA", "BOUSFIHA", "كريمة", "بوسفيحة"),
            p("AD731562", "LAHCEN", "TALBI", "لحسن", "الطالبي"),
            p("C518290", "MALIKA", "AMRAOUI", "مليكة", "العمراوي"),
            p("GN640725", "FARID", "MARZOUK", "فريد", "مرزوق"),
            p("LB372948", "HAFSA", "BOUHLAL", "حفصة", "بوهلال"),
            p("D905316", "JAOUAD", "EL KHATIB", "جواد", "الخطيب"),
            p("QA481653", "LATIFA", "RAISS", "لطيفة", "الرايس"),
            p("XR267094", "MUSTAPHA", "MANSOUR", "مصطفى", "منصور"),
            p("P739481", "NOURA", "ZOUITEN", "نورة", "زويتن"),
            p("TK150862", "ANASS", "ADNANI", "أنس", "العدناني"),
            p("WB893247", "MAJDA", "KHALDI", "ماجدة", "الخالدي"),
            p("M426790", "BILAL", "HADDADI", "بلال", "الحدادي"),
            p("ZT318574", "KENZA", "SBAI", "كنزة", "السباعي"),
            p("FC702139", "KAMIL", "KARAMI", "كامل", "الكرامي"),
            p("R964205", "GHALI", "BEKKALI", "غالي", "البقالي"),
            p("HA587316", "JALIL", "SERGHINI", "جليل", "السرغيني"),
            p("KB240968", "JIHANE", "EL HILALI", "جهان", "الهيلالي"),
            p("V813572", "RAYANE", "TOUZANI", "ريان", "التوزاني"),
            p("SL659041", "NAWFAL", "DERKAOUI", "نوفل", "الدرقاوي"),
            p("JB378126", "SALWA", "TAGHZOUTI", "سلوى", "التغزوتي"),
            p("N520984", "ZOUHAIR", "MESBAHI", "زهير", "المصباحي"),
            p("EE146739", "BOUTAINA", "SEMLALI", "بثينة", "السملالي"));

    private CartesFictives() {
    }

    private static Personne p(String cin, String prenom, String nom, String prenomArabe, String nomArabe) {
        return new Personne(cin, prenom, nom, prenomArabe, nomArabe);
    }

    static BufferedImage recto(Personne p, int numero) {
        String police = POLICES[numero % POLICES.length];
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = pinceau(img, new Color(236, 243, 236));
        fond(g);
        g.setColor(new Color(243, 205, 216));
        g.fillRect(0, 0, W, 82);
        g.setColor(new Color(150, 150, 155));
        g.fillRoundRect(80, 130, 270, 330, 30, 30);
        g.setColor(new Color(90, 85, 80));
        g.fillOval(160, 180, 110, 140);
        g.fillRoundRect(120, 320, 190, 140, 60, 60);
        g.setColor(new Color(25, 25, 30));
        texte(g, "Times New Roman", Font.BOLD, 28, "ROYAUME DU MAROC", 60, 32);
        texte(g, "Arial", Font.PLAIN, 18, "CARTE NATIONALE D'IDENTITE", 60, 62);
        aDroite(g, police, Font.BOLD, 26, "المملكة المغربية", 32);
        aDroite(g, police, Font.PLAIN, 22, "البطاقة الوطنية للتعريف", 64);
        texte(g, "Arial", Font.BOLD, 24, p.prenom(), 370, 140);
        texte(g, "Arial", Font.BOLD, 24, p.nom(), 370, 200);
        aDroite(g, police, Font.BOLD, 26, p.prenomArabe(), 120);
        aDroite(g, police, Font.BOLD, 26, p.nomArabe(), 182);
        texte(g, "Arial", Font.PLAIN, 16, "Né le", 362, 232);
        texte(g, "Arial", Font.BOLD, 22, "15.01.1990", 571, 236);
        aDroite(g, police, Font.PLAIN, 20, "مزداد بتاريخ", 240);
        aDroite(g, police, Font.BOLD, 22, "ب الرباط", 275);
        texte(g, "Arial", Font.BOLD, 22, "à RABAT", 366, 300);
        texte(g, "Arial", Font.PLAIN, 16, "N°", 90, 505);
        texte(g, "Arial", Font.BOLD, 30, p.cin(), 150, 507);
        texte(g, "Arial", Font.PLAIN, 16, "Valable jusqu'au", 560, 515);
        texte(g, "Arial", Font.BOLD, 20, "20.06.2032", 700, 517);
        aDroite(g, police, Font.PLAIN, 18, "صالحة إلى غاية", 515);
        specimen(g, H / 2 + 20);
        g.dispose();
        return img;
    }

    static BufferedImage verso(Personne p) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = pinceau(img, new Color(238, 242, 236));
        fond(g);
        g.setColor(new Color(25, 25, 30));
        texte(g, "Arial", Font.PLAIN, 18, "Adresse : 1 RUE FICTIVE, RABAT", 60, 90);
        texte(g, "Arial", Font.PLAIN, 18, "Sexe : M", 60, 130);
        specimen(g, 250);
        g.setColor(new Color(20, 20, 20));
        String[] lignes = MrzFictive.mrz(p.cin(), p.nom(), p.prenom()).split("\n");
        for (int i = 0; i < lignes.length; i++) {
            // la MRZ est en OCR-B (sans empattement) ; Consolas en est proche, contrairement a Courier
            texte(g, "Consolas", Font.PLAIN, 60, lignes[i], 60, 450 + i * 65);
        }
        g.dispose();
        return img;
    }

    /** Photo grise et legerement floue. */
    static BufferedImage griseFloue(BufferedImage src) {
        BufferedImage gris = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = gris.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        BufferedImage rgb = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        g = rgb.createGraphics();
        g.drawImage(gris, 0, 0, null);
        g.dispose();
        return flou(rgb);
    }

    /** Photo prise de travers sur une table, un peu floue et bruitee. */
    static BufferedImage penchee(BufferedImage src, long graine) {
        int w = src.getWidth() + 200, h = src.getHeight() + 240;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = pinceau(img, new Color(120, 100, 80));
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.translate(w / 2.0, h / 2.0);
        g.rotate(Math.toRadians(6));
        g.drawImage(src, -src.getWidth() / 2, -src.getHeight() / 2, null);
        g.dispose();
        img = flou(img);
        Random hasard = new Random(graine);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = img.getRGB(x, y), n = (int) (hasard.nextGaussian() * 8) - 10;
                img.setRGB(x, y, Math.clamp(((c >> 16) & 255) + n, 0, 255) << 16
                        | Math.clamp(((c >> 8) & 255) + n, 0, 255) << 8 | Math.clamp((c & 255) + n, 0, 255));
            }
        }
        return img;
    }

    private static BufferedImage flou(BufferedImage src) {
        float[] k = { 1 / 16f, 2 / 16f, 1 / 16f, 2 / 16f, 4 / 16f, 2 / 16f, 1 / 16f, 2 / 16f, 1 / 16f };
        BufferedImage dst = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        new ConvolveOp(new Kernel(3, 3, k), ConvolveOp.EDGE_NO_OP, null).filter(src, dst);
        return dst;
    }

    private static Graphics2D pinceau(BufferedImage img, Color fond) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(fond);
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        return g;
    }

    /** Vagues fines, comme le motif de fond d'une carte. */
    private static void fond(Graphics2D g) {
        g.setColor(new Color(200, 215, 205, 120));
        for (int k = 0; k < 40; k++) {
            int px = 0, py = k * 16;
            for (int x = 0; x < W; x += 6) {
                int y = (int) (k * 16 + 7 * Math.sin((x + k * 13) / 23.0));
                g.drawLine(px, py, x, y);
                px = x;
                py = y;
            }
        }
    }

    private static void specimen(Graphics2D g, int y) {
        var t = g.getTransform();
        g.rotate(-0.32, W / 2.0, y);
        g.setFont(new Font("Arial", Font.BOLD, 64));
        g.setColor(new Color(200, 30, 30, 70));
        String m = "SPECIMEN - CARTE FICTIVE";
        g.drawString(m, (W - g.getFontMetrics().stringWidth(m)) / 2, y);
        g.setTransform(t);
    }

    private static void texte(Graphics2D g, String police, int style, int taille, String s, int x, int y) {
        g.setFont(new Font(police, style, taille));
        g.drawString(s, x, y);
    }

    private static void aDroite(Graphics2D g, String police, int style, int taille, String s, int y) {
        g.setFont(new Font(police, style, taille));
        g.drawString(s, 955 - g.getFontMetrics().stringWidth(s), y);
    }
}
