package com.novera.app.util

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import com.novera.app.util.WordCountEngine.Mode
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tes JVM murni mesin hitung kata 4 mode (dijalankan CI bersama tes lain). */
class WordCountEngineTest {


    @Test fun stats_countsLatinWordsSpacesAndChars() {
        val s = WordCountEngine.stats("Halo dunia")
        assertEquals(10, s.charsWithSpaces)   // 10 karakter termasuk spasi
        assertEquals(9, s.charsNoSpaces)
        assertEquals(2, s.wordTokens)
        assertEquals(0, s.cjkChars)
        assertEquals(2, s.allUnits)
    }

    @Test fun modeLiteral_respectsCountSpacesOption() {
        val text = "Satu dua\n"
        // "Satu dua\n" = 9 karakter, 7 di antaranya bukan spasi.
        assertEquals(9, WordCountEngine.count(text, Mode.LITERAL, countSpaces = true))
        assertEquals(7, WordCountEngine.count(text, Mode.LITERAL, countSpaces = false))
    }

    @Test fun numbersAndPunctuation_areNotWords() {
        val text = "123 --- !!!"
        assertEquals(0, WordCountEngine.count(text, Mode.WORDS))
        assertEquals(9, WordCountEngine.count(text, Mode.LITERAL, countSpaces = false))
        assertEquals(0, WordCountEngine.count("", Mode.WORDS))
        assertEquals(0, WordCountEngine.count("   \n   ", Mode.WORDS))
    }

    @Test fun modeCjk_countsEachCharacter_andNoLatinWords() {
        val text = "私は日本語を書きます"
        val s = WordCountEngine.stats(text)
        assertEquals(10, s.cjkChars)
        assertEquals(0, s.wordTokens)
        assertEquals(10, WordCountEngine.count(text, Mode.CJK))
        assertEquals(10, WordCountEngine.count(text, Mode.ALL))
    }

    @Test fun modeCjk_coversHangulAndKatakana() {
        assertEquals(2, WordCountEngine.count("カナ", Mode.CJK))
        assertEquals(2, WordCountEngine.count("한국", Mode.CJK))
        assertEquals(2, WordCountEngine.count("漢字", Mode.CJK))
    }

    @Test fun mixedText_allModeAddsWordsAndCjk() {
        val text = "Aku menulis 漢字 dan カナ"
        val s = WordCountEngine.stats(text)
        assertEquals(3, s.wordTokens)     // Aku, menulis, dan
        assertEquals(4, s.cjkChars)       // 漢字 + カナ
        assertEquals(7, WordCountEngine.count(text, Mode.ALL))
        assertEquals(3, WordCountEngine.count(text, Mode.WORDS))
        assertEquals(4, WordCountEngine.count(text, Mode.CJK))
    }

    @Test fun emojiIsCountedAsOneCodePoint() {
        assertEquals(1, WordCountEngine.count("😀", Mode.LITERAL))
        assertEquals(0, WordCountEngine.count("😀 🎉", Mode.WORDS))
    }

    @Test fun cyrillicAndArabic_tokensAreWords() {
        assertEquals(3, WordCountEngine.count("Это русский текст", Mode.WORDS))
        assertEquals(3, WordCountEngine.count("هذا نص عربي", Mode.WORDS))
        assertEquals(0, WordCountEngine.count("Это русский текст", Mode.CJK))
    }

    @Test fun modeLabels_matchPicker() {
        assertEquals("Literal", WordCountEngine.label(Mode.LITERAL))
        assertEquals("CJK", WordCountEngine.label(Mode.CJK))
        assertEquals("Kata-kata", WordCountEngine.label(Mode.WORDS))
        assertEquals("Semua", WordCountEngine.label(Mode.ALL))
    }

    @Test fun asyncCount_runsOnBackgroundDispatcher() = runBlocking {
        val mixed = "Satu dua tiga 漢字"
        assertEquals(3, WordCountEngine.countAsync(mixed, Mode.WORDS))
        assertEquals(2, WordCountEngine.countAsync(mixed, Mode.CJK))
        assertEquals(5, WordCountEngine.countAsync(mixed, Mode.ALL))
        assertTrue(WordCountEngine.statsAsync(mixed).charsWithSpaces > 0)
    }
}
