package com.example.ocr.recto;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Nom arabe et nom en lettres latines de la carte : meme squelette de consonnes ? Prenoms et noms courants. */
class TranslitterationTest {

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({
            "زينب, ZAINEB",
            "مصطفى, MUSTAPHA",
            "مصطفى, MOUSTAFA",
            "نجاة, NAJAT",
            "حياة, HAYAT",
            "العلمي, EL ALAMI",
            "محمد, MOHAMMED",
            "محمد, MOHAMED",
            "فاطمة الزهراء, FATIMA EZZAHRA",
            "فاطمة الزهراء, FATIMA ZAHRA",
            "عبد الرحيم, ABDERRAHIM",
            "عبد الرحيم, ABDELRAHIM",
            "يوسف, YOUSSEF",
            "خديجة, KHADIJA",
            "الشرقاوي, CHERKAOUI",
            "الإدريسي, EL IDRISSI",
            "بنعلي, BENALI",
            "حسن, HASSAN",
            "عائشة, AICHA",
            "مولاي, MOULAY",
            "الغزالي, EL GHAZALI",
            "سعيد, SAID",
            "أمين, AMINE",
            "محمد علي, MOHAMED ALI",
            "رفيع, RAFIA",
            // "إي" / "أو" en tete de mot : une seule voyelle en francais
            "إيمان, IMANE",
            "إيناس, INES",
            "أوحدو, OUHADDOU",
            // alif ecrit OU, article ecrit L seul
            "أسامة, OUSSAMA",
            "إدريس, DRISS",
            "إبراهيم, BRAHIM",
            "إبراهيم, IBRAHIM",
            "أميمة, OUMAIMA",
            "العمراني, LAMRANI",
            "العروسي, LAAROUSSI",
            "اليوسي, LYOUSSI",
            // article non ecrit en francais
            "الوزاني, OUAZZANI",
            "الفيلالي, FILALI",
            "العلوي, ALAOUI",
            "السقلي, SKALLI",
            "التازي, TAZI",
            // C qui se prononce S, G pour ك
            "الناصري, NACIRI",
            "الكراوي, GUERRAOUI",
            "أيوب, AYOUB",
            "ليلى, LAILA",
            "سلمى, SALMA",
            "إلياس, ILYAS",
            "سكينة, SOUKAINA",
            "بنجلون, BENJELLOUN",
            "الحجي, EL HAJJI",
            "سعد, SAAD",
            "عبد الله, ABDELLAH",
            "مريم, MERIEM",
            "عمر, OMAR",
            // sans hamza, ou ي pour ى en fin de mot : meme nom
            "الادريسي, EL IDRISSI",
            "سلمي, SALMA",
    })
    void meme_nom(String arabe, String latin) {
        assertThat(Translitteration.correspond(arabe, latin)).isTrue();
    }

    @ParameterizedTest(name = "{0} != {1}")
    @CsvSource({
            // confusions de points vues avec PaddleOCR-VL sur زينب
            "نيثب, ZAINEB",
            "نين, ZAINEB",
            "رينب, ZAINEB",
            // autres noms
            "يونس, YOUSSEF",
            "أحمد, MOHAMMED",
            "كريم, HAKIM",
            // la ta marbuta s'ecrit toujours : un nom masculin n'est pas son feminin
            "نسيمة, NASSIM",
            "حكيمة, HAKIMI",
            "سعيدة, SAIDI",
            // lectures fausses vues sur les cartes de test : lettre confondue, en trop, manquante, mot coupe
            "كديجة, KHADIJA",
            "ابوب, AYOUB",
            "يلي, LAILA",
            "لي, LAILA",
            "للي, LAILA",
            "الادريسيي, EL IDRISSI",
            "حمد علي, MOHAMED ALI",
            "د علي, MOHAMED ALI",
            "ينب, ZAINEB",
    })
    void nom_different(String arabe, String latin) {
        assertThat(Translitteration.correspond(arabe, latin)).isFalse();
    }
}
