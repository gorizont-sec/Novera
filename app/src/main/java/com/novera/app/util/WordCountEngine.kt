package com.novera.app.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.Character

/**
 * Mesin hitung kata 4 mode (tahap 2 perombakan).
 *
 * Murni Kotlin (tanpa Android) supaya bisa diuji di JVM lewat `WordCountEngineTest`.
 *
 * - [Mode.LITERAL]: jumlah karakter. Pilihan [countSpaces] menentukan spasi ikut dihitung
 *   atau tidak; baris baru ikut dihitung sebagai satu karakter.
 * - [Mode.CJK]: jumlah karakter Asia Timur (Hanzi/Kanji, Hiragana, Katakana, Hangul) —
 *   masing-masing karakter bermakna dihitung satu unit, bukan satu "kata".
 * - [Mode.WORDS]: token kata untuk aksara ber-spasi (Latin, Sirilik, Arab, dst.).
 *   Angka murni, tanda baca, dan emoji TIDAK dihitung sebagai kata.
 * - [Mode.ALL]: gabungan unit konten = kata non-CJK + karakter CJK.
 *
 * Hitungan emoji/karakter di luar BMP dilakukan per code point, bukan per `Char`,
 * supaya satu emoji tidak terhitung dua karakter.
 */
object WordCountEngine {

    enum class Mode { LITERAL, CJK, WORDS, ALL }

    data class Stats(
        val charsWithSpaces: Int = 0,
        val charsNoSpaces: Int = 0,
        val cjkChars: Int = 0,
        val wordTokens: Int = 0
    ) {
        /** Mode "Semua": kata non-CJK + karakter CJK. */
        val allUnits: Int get() = wordTokens + cjkChars
    }

    fun label(mode: Mode): String = when (mode) {
        Mode.LITERAL -> "Literal"
        Mode.CJK -> "CJK"
        Mode.WORDS -> "Kata-kata"
        Mode.ALL -> "Semua"
    }

    /** Karakter Asia Timur yang dihitung per karakter bermakna. */
    fun isCjk(cp: Int): Boolean = when {
        cp in 0x3040..0x309F -> true                      // Hiragana
        cp in 0x30A0..0x30FF -> true                      // Katakana
        cp in 0x31F0..0x31FF -> true                      // Katakana fonetik
        cp in 0xFF66..0xFF9D -> true                      // Katakana lebar setengah
        cp in 0x3400..0x4DBF -> true                      // Hanzi ekstensi A
        cp in 0x4E00..0x9FFF -> true                      // Hanzi/Kanji dasar
        cp in 0xF900..0xFAFF -> true                      // Hanzi kompatibilitas
        cp in 0x1100..0x11FF -> true                      // Hangul Jamo
        cp in 0x3130..0x318F -> true                      // Hangul kompatibilitas
        cp in 0xAC00..0xD7AF -> true                      // Hangul suku kata
        cp in 0x20000..0x2FA1F -> true                    // Hanzi ekstensi B+
        else -> false
    }

    private fun isSpace(cp: Int) = Character.isWhitespace(cp) || Character.isSpaceChar(cp)

    /** Satu lintasan menghitung semua bahan keempat mode sekaligus. */
    fun stats(text: String): Stats {
        var withSpaces = 0
        var noSpaces = 0
        var cjk = 0
        var words = 0
        var tokenHasLetter = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            withSpaces++
            if (isSpace(cp)) {
                if (tokenHasLetter) { words++; tokenHasLetter = false }
                continue
            }
            noSpaces++
            if (isCjk(cp)) cjk++
            else if (Character.isLetter(cp)) tokenHasLetter = true
        }
        if (tokenHasLetter) words++
        return Stats(withSpaces, noSpaces, cjk, words)
    }

    fun count(stats: Stats, mode: Mode, countSpaces: Boolean = true): Int = when (mode) {
        Mode.LITERAL -> if (countSpaces) stats.charsWithSpaces else stats.charsNoSpaces
        Mode.CJK -> stats.cjkChars
        Mode.WORDS -> stats.wordTokens
        Mode.ALL -> stats.allUnits
    }

    fun count(text: String, mode: Mode = Mode.WORDS, countSpaces: Boolean = true): Int =
        count(stats(text), mode, countSpaces)

    // ---------- pembungkus background thread ----------
    // Analisis teks besar tidak boleh berjalan di thread UI. `Dispatchers.Default`
    // memakai pool thread khusus CPU sehingga UI tetap responsif (tidak ada ANR).
    suspend fun statsAsync(text: String): Stats = withContext(Dispatchers.Default) { stats(text) }

    suspend fun countAsync(text: String, mode: Mode = Mode.WORDS, countSpaces: Boolean = true): Int =
        withContext(Dispatchers.Default) { count(text, mode, countSpaces) }
}
