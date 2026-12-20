package com.novera.app.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.Character
import kotlin.math.roundToInt

/**
 * Language Analytics Engine offline (tahap 2 perombakan).
 *
 * Tiga tahap, tanpa jaringan dan tanpa library eksternal:
 *  1. **Aksara (Unicode ranges)** — akurat dan instan untuk tulisan non-Latin
 *     (Jepang, Mandarin, Korea, Sirilik, Arab, Thai, Devanagari, Yunani, Ibrani,
 *     Bengali, Tamil, Myanmar, Khmer).
 *  2. **Bahasa beraksara Latin** — gabungan stopword + diakritik khas + heuristik
 *     partikel romaji. Indonesia dibedakan dari Melayu lewat kata fungsi khas.
 *  3. **Segmentasi per kalimat** — teks campuran (narasi Indonesia + dialog Jepang +
 *     istilah Rusia) dihitung proporsional per bahasa, bukan dilabeli satu bahasa.
 *
 * Token netral (angka, URL, emoji, tanda baca) dikumpulkan di [Analysis.neutralChars]
 * agar tidak merusak persentase.
 *
 * Semua fungsi murni Kotlin → diuji di JVM (`LanguageAnalyticsTest`). Untuk teks besar
 * pakai [analyzeAsync] / [detectAsync] yang berjalan di `Dispatchers.Default`.
 */
object LanguageEngine {

    enum class Script {
        LATIN, CYRILLIC, ARABIC, HAN, HIRAGANA, KATAKANA, HANGUL,
        THAI, DEVANAGARI, GREEK, HEBREW, BENGALI, TAMIL, MYANMAR, KHMER, OTHER
    }

    enum class Context { DIALOG, NARRATIVE, MONOLOG, TITLE }

    data class LanguageShare(
        val code: String,
        val label: String,
        val units: Int,
        val chars: Int,
        val percent: Double,
        val contexts: Map<Context, Int>
    )

    data class Analysis(
        val languages: List<LanguageShare>,
        val dominantCode: String?,
        val dominantLabel: String?,
        val totalUnits: Int,
        val totalChars: Int,
        val neutralChars: Int,
        val scripts: Map<Script, Int>
    ) {
        val isEmpty: Boolean get() = languages.isEmpty()
    }

    fun contextLabel(context: Context): String = when (context) {
        Context.DIALOG -> "Dialog"
        Context.NARRATIVE -> "Narasi"
        Context.MONOLOG -> "Monolog"
        Context.TITLE -> "Judul & Catatan"
    }

    fun label(code: String): String = LABELS[code] ?: "Tidak diketahui"

    // ------------------------------------------------------------------ aksara

    fun scriptOf(cp: Int): Script? {
        // Angka, spasi, tanda baca, dan emoji selalu netral (tidak masuk hitungan bahasa).
        if (!Character.isLetter(cp)) return null
        return when {
        cp in 0x41..0x5A || cp in 0x61..0x7A -> Script.LATIN
        cp in 0xC0..0x24F || cp in 0x1E00..0x1EFF -> Script.LATIN
        cp in 0x0400..0x052F -> Script.CYRILLIC
        cp in 0x0600..0x06FF || cp in 0x0750..0x077F ||
            cp in 0xFB50..0xFDFF || cp in 0xFE70..0xFEFF -> Script.ARABIC
        cp in 0x3040..0x309F -> Script.HIRAGANA
        cp in 0x30A0..0x30FF || cp in 0x31F0..0x31FF || cp in 0xFF66..0xFF9D -> Script.KATAKANA
        cp in 0x3400..0x4DBF || cp in 0x4E00..0x9FFF ||
            cp in 0xF900..0xFAFF || cp in 0x20000..0x2FA1F -> Script.HAN
        cp in 0x1100..0x11FF || cp in 0x3130..0x318F || cp in 0xAC00..0xD7AF -> Script.HANGUL
        cp in 0x0E00..0x0E7F -> Script.THAI
        cp in 0x0900..0x097F -> Script.DEVANAGARI
        cp in 0x0370..0x03FF || cp in 0x1F00..0x1FFF -> Script.GREEK
        cp in 0x0590..0x05FF -> Script.HEBREW
        cp in 0x0980..0x09FF -> Script.BENGALI
        cp in 0x0B80..0x0BFF -> Script.TAMIL
        cp in 0x1000..0x109F -> Script.MYANMAR
        cp in 0x1780..0x17FF -> Script.KHMER
        else -> Script.OTHER
        }
    }

    /** Jumlah karakter huruf per aksara. Token netral tidak masuk hitungan. */
    fun scriptCounts(text: String): Map<Script, Int> {
        val out = LinkedHashMap<Script, Int>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            val s = scriptOf(cp) ?: continue
            out[s] = (out[s] ?: 0) + 1
        }
        return out
    }

    // ------------------------------------------------------------- deteksi bahasa

    /** Kode bahasa utama satu potongan teks; `null` bila tidak ada huruf sama sekali. */
    fun detect(text: String): String? = detectWithScore(text)?.first

    /** Deteksi + skor keyakinan (0..1) untuk ditampilkan/diuji. */
    fun detectWithScore(text: String): Pair<String, Double>? {
        val scripts = scriptCounts(text)
        if (scripts.isEmpty()) return null
        val kana = (scripts[Script.HIRAGANA] ?: 0) + (scripts[Script.KATAKANA] ?: 0)
        val han = scripts[Script.HAN] ?: 0
        val hangul = scripts[Script.HANGUL] ?: 0
        val latin = scripts[Script.LATIN] ?: 0
        val other = scripts.filterKeys { it != Script.LATIN }.toList().maxByOrNull { it.second }

        // Kana adalah penanda paling kuat: teks ber-kana selalu Jepang, walau didominasi Kanji.
        if (kana > 0) {
            val confidence = (kana + han).toDouble() / scripts.values.sum().coerceAtLeast(1)
            return "ja" to confidence.coerceIn(0.5, 1.0)
        }
        if (hangul > 0 && hangul >= (other?.second ?: 0)) return "ko" to 0.95
        if (han > latin && han > 0 && (other?.first == Script.HAN)) return "zh" to 0.9

        if (latin > 0 && latin >= (other?.second ?: 0)) {
            val latinHit = detectLatin(text)
            val code = latinHit.first
            val confidence = if (latinHit.third == 0) 0.0
                else (latinHit.second.toDouble() / latinHit.third).coerceIn(0.0, 1.0)
            return code to maxOf(confidence, if (latinHit.second > 0) 0.4 else 0.0)
        }
        return when (other?.first) {
            Script.CYRILLIC -> cyrillicCode(text) to 0.95
            Script.ARABIC -> arabicCode(text) to 0.95
            Script.THAI -> "th" to 0.98
            Script.DEVANAGARI -> "hi" to 0.98
            Script.GREEK -> "el" to 0.98
            Script.HEBREW -> "he" to 0.98
            Script.BENGALI -> "bn" to 0.98
            Script.TAMIL -> "ta" to 0.98
            Script.MYANMAR -> "my" to 0.98
            Script.KHMER -> "km" to 0.98
            Script.HAN -> "zh" to 0.9
            Script.HANGUL -> "ko" to 0.95
            Script.HIRAGANA, Script.KATAKANA -> "ja" to 0.95
            Script.LATIN -> detectLatin(text).let { (code, score, total) ->
                if (score == 0) "und" to 0.0
                else code to (score.toDouble() / total.coerceAtLeast(1)).coerceIn(0.4, 1.0)
            }
            Script.OTHER, null -> "und" to 0.0
        }
    }

    private fun cyrillicCode(text: String): String = when {
        text.any { it in "їєґі" } -> "uk"
        text.any { it in "ъ" } && text.any { it in "щ" } && !text.contains("ы") -> "bg"
        else -> "ru"
    }

    private fun arabicCode(text: String): String = when {
        text.any { it in "پچژگ" } -> "fa"
        text.any { it in "ٹڈڑںےہ" } -> "ur"
        else -> "ar"
    }

    /** Tahap 2: stopword + diakritik khas + heuristik partikel romaji. */
    private fun detectLatin(text: String): Triple<String, Int, Int> {
        val lower = text.lowercase()
        val tokens = lower.split(Regex("[^\\p{L}\\p{M}]+")).filter { it.isNotBlank() }
        val scores = HashMap<String, Int>()
        val accentHit = HashMap<String, Boolean>()
        fun add(code: String, pts: Int) { scores[code] = (scores[code] ?: 0) + pts }

        for (token in tokens) {
            for ((code, words) in STOPWORDS) if (token in words) add(code, 2)
            // Diakritik khas dihitung SEKALI per bahasa, bukan per kata, supaya satu
            // bahasa berdiakritik kuat tidak menang hanya karena banyak katanya.
            for ((code, chars) in ACCENTS) {
                if (accentHit.putIfAbsent(code, true) == null && chars.any { token.contains(it) })
                    add(code, 4)
            }
            if (token.length >= 5 && token.endsWith("nya")) add("id", 2)
            if (token.length >= 6 && (token.endsWith("lah") || token.endsWith("kah"))) add("id", 1)
            if (token in ROMAJI_PARTICLES) add("ja", 3)
        }
        if (scores.isEmpty()) return Triple("und", 0, tokens.size)
        val bestValue = scores.values.max()
        // Seri diputus dengan urutan preferensi (Indonesia lebih dulu) agar hasil stabil.
        val code = PREFERENCE.firstOrNull { scores[it] == bestValue }
            ?: scores.entries.first { it.value == bestValue }.key
        val resolved = if (bestValue < 2) "und" else code
        return Triple(resolved, bestValue, tokens.size)
    }

    private val LABELS = mapOf(
        "id" to "Indonesia", "ms" to "Melayu", "en" to "Inggris", "es" to "Spanyol",
        "fr" to "Prancis", "de" to "Jerman", "it" to "Italia", "pt" to "Portugis",
        "nl" to "Belanda", "pl" to "Polandia", "tr" to "Turki", "vi" to "Vietnam",
        "ja" to "Jepang", "zh" to "Mandarin", "ko" to "Korea", "ru" to "Rusia",
        "uk" to "Ukraina", "bg" to "Bulgaria", "ar" to "Arab", "fa" to "Persia",
        "ur" to "Urdu", "th" to "Thai", "hi" to "Hindi", "el" to "Yunani",
        "he" to "Ibrani", "bn" to "Bengali", "ta" to "Tamil", "my" to "Myanmar",
        "km" to "Khmer", "fil" to "Filipino", "und" to "Tidak diketahui"
    )

    private val STOPWORDS: Map<String, Set<String>> = linkedMapOf(
        "id" to setOf(
            "dan", "yang", "di", "ke", "dari", "itu", "ini", "dengan", "untuk", "tidak",
            "akan", "saya", "kami", "kita", "ada", "juga", "karena", "tetapi", "sudah",
            "bisa", "dalam", "pada", "saat", "lebih", "seperti", "adalah", "tentang",
            "sebuah", "seorang", "para", "bagi", "oleh", "masih", "hanya", "kepadanya",
            "aku", "lalu", "sedang"
        ),
        "ms" to setOf(
            "dan", "yang", "di", "ke", "dari", "itu", "ini", "dengan", "untuk", "tidak",
            "akan", "saya", "kami", "kita", "ada", "juga", "kerana", "tetapi", "sudah",
            "boleh", "dalam", "pada", "ialah", "kepada", "telah", "lebih", "aku", "ia",
            "mereka", "sangat", "lazat", "begitu", "sahaja"
        ),
        "en" to setOf(
            "the", "and", "of", "to", "in", "is", "was", "that", "it", "he", "she",
            "they", "with", "for", "not", "you", "this", "but", "have", "from", "as",
            "at", "be", "on", "are", "his", "her", "their", "we", "my", "over", "there"
        ),
        "es" to setOf(
            "el", "la", "los", "las", "un", "una", "de", "que", "y", "en", "es", "por",
            "con", "para", "no", "se", "su", "al", "del", "como", "más", "pero", "sus",
            "le", "ya", "muy", "esto", "una", "hay"
        ),
        "fr" to setOf(
            "le", "la", "les", "un", "une", "des", "de", "du", "et", "est", "en", "que",
            "qui", "dans", "pour", "pas", "au", "aux", "sur", "avec", "ce", "il", "elle",
            "ne", "plus", "son", "sa", "ses", "nous", "vous", "cette"
        ),
        "de" to setOf(
            "der", "die", "das", "und", "ist", "nicht", "ein", "eine", "zu", "den", "dem",
            "des", "sich", "mit", "auf", "für", "von", "im", "es", "er", "sie", "wir",
            "auch", "aber", "als", "wie", "aus", "noch", "nur"
        ),
        "it" to setOf(
            "il", "lo", "la", "gli", "le", "un", "una", "di", "che", "e", "è", "per",
            "con", "non", "in", "del", "della", "al", "alla", "come", "più", "ma", "si",
            "suo", "questo", "sono", "anche"
        ),
        "pt" to setOf(
            "os", "as", "um", "uma", "de", "do", "da", "que", "e", "em", "no", "na",
            "para", "com", "não", "é", "por", "se", "seu", "sua", "mais", "como", "mas",
            "foi", "ele", "ela", "muito", "isso"
        ),
        "nl" to setOf(
            "de", "het", "een", "en", "van", "is", "dat", "op", "te", "in", "met",
            "voor", "niet", "zijn", "hij", "zij", "was", "maar", "ook", "als", "aan",
            "er", "door", "niet", "dit"
        ),
        "pl" to setOf(
            "i", "w", "z", "na", "do", "nie", "jest", "że", "się", "to", "jak", "ale",
            "po", "za", "od", "dla", "tym", "tak", "już", "oraz", "przez", "są", "jego",
            "jej", "bardzo"
        ),
        "tr" to setOf(
            "ve", "bir", "bu", "da", "de", "için", "ile", "çok", "ama", "daha", "gibi",
            "ne", "o", "ben", "sen", "biz", "siz", "var", "yok", "olan", "olarak",
            "kadar", "sonra", "değil"
        ),
        "vi" to setOf(
            "và", "của", "là", "có", "không", "trong", "những", "được", "cho", "một",
            "các", "người", "này", "với", "để", "khi", "đã", "cũng", "như", "từ",
            "đến", "về", "rồi", "tôi", "chúng"
        ),
        "fil" to setOf(
            "ang", "ng", "mga", "sa", "na", "ay", "at", "si", "ni", "para", "ko", "mo",
            "ako", "siya", "ito", "hindi", "may", "mayroon", "kung", "dahil", "pero",
            "mula", "po", "ikaw"
        )
    )

    private val ACCENTS: Map<String, Set<Char>> = mapOf(
        "vi" to setOf('ơ', 'ư', 'ạ', 'ả', 'ã', 'ế', 'ệ', 'ộ', 'ồ', 'ợ', 'ỹ', 'đ', 'ằ', 'ỏ'),
        "tr" to setOf('ğ', 'ş', 'ı', 'İ'),
        "pl" to setOf('ą', 'ę', 'ł', 'ń', 'ś', 'ź', 'ż', 'ć'),
        "de" to setOf('ß', 'ä', 'ö', 'ü'),
        "es" to setOf('ñ', '¿', '¡'),
        "fr" to setOf('œ', 'ç', 'è', 'ê', 'â', 'î', 'ô', 'û', 'ë', 'ï'),
        "pt" to setOf('õ', 'ç', 'â', 'ê', 'ô')
    )

    private val PREFERENCE = listOf(
        "id", "en", "ms", "es", "fr", "de", "it", "pt", "nl", "pl", "tr", "vi", "fil", "ja"
    )

    private val ROMAJI_PARTICLES = setOf(
        "wa", "ga", "wo", "no", "desu", "masu", "san", "kun", "chan", "watashi",
        "boku", "sono", "kono", "ano", "arigatou", "konnichiwa", "sore", "kore"
    )

    // --------------------------------------------------------------- konteks

    private val TITLE_MARKS = listOf("#", "[", "【", "《")

    /**
     * Klasifikasi konteks satu baris: judul/metadata, dialog, monolog/pikiran, atau narasi.
     * Urutan cek: judul → dialog → monolog → narasi.
     */
    fun contextOf(line: String): Context {
        val t = line.trim()
        if (t.isEmpty()) return Context.NARRATIVE
        if (TITLE_MARKS.any { t.startsWith(it) }) return Context.TITLE
        if (t.startsWith("—") || t.startsWith("–") || t.startsWith("- ")) return Context.DIALOG
        if (t.startsWith("「") || t.startsWith("『") || t.startsWith("«") ||
            t.startsWith("\"") || t.startsWith("“") || t.startsWith("”")
        ) return Context.DIALOG
        if (t.contains("「") || t.contains("『") || t.contains("«") ||
            t.contains("\"") || t.contains("“")
        ) return Context.DIALOG
        if (t.startsWith("(") || (t.startsWith("*") && t.endsWith("*")) ||
            (t.startsWith("_") && t.endsWith("_"))
        ) return Context.MONOLOG
        return Context.NARRATIVE
    }

    // --------------------------------------------------------------- analisis

    /** Kelompok aksara: Han + kana = satu keluarga (Jepang/Mandarin), sisanya per aksara. */
    private fun family(script: Script): String = when (script) {
        Script.HAN, Script.HIRAGANA, Script.KATAKANA -> "CJK"
        else -> script.name
    }

    /**
     * Potong satu baris menjadi "lari" aksara yang seragam. Teks campuran dalam satu
     * kalimat ("Dia berkata 「こんにちは」 lalu pergi") jadi tiga potongan: Latin,
     * Jepang, Latin — sehingga proporsi bahasanya benar, bukan satu label untuk semua.
     */
    internal fun scriptRuns(line: String): List<String> {
        val out = mutableListOf<String>()
        val buf = StringBuilder()
        var current: String? = null
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            val len = Character.charCount(cp)
            val script = scriptOf(cp)
            if (script == null) {
                // Spasi tetap di dalam lari yang sama agar kata tidak terpecah;
                // tanda baca/angka benar-benar memutus lari.
                if (Character.isWhitespace(cp) && buf.isNotEmpty()) {
                    buf.append(' ')
                } else {
                    if (buf.isNotEmpty()) out.add(buf.toString())
                    buf.setLength(0); current = null
                }
                i += len
                continue
            }
            val fam = family(script)
            if (current != null && fam != current) {
                out.add(buf.toString()); buf.setLength(0)
            }
            current = fam
            buf.appendCodePoint(cp)
            i += len
        }
        if (buf.isNotEmpty()) out.add(buf.toString())
        return out
    }

    /** Analisis lengkap satu teks (campuran bahasa sekalipun). */
    fun analyze(text: String): Analysis {
        val byScript = scriptCounts(text)
        if (byScript.isEmpty()) {
            return Analysis(emptyList(), null, null, 0, 0, text.length, byScript)
        }
        val agg = LinkedHashMap<String, Agg>()
        // Token netral (angka, URL, emoji, tanda baca) = semua karakter non-huruf.
        val neutral = (text.length - byScript.values.sum()).coerceAtLeast(0)
        for (line in text.split('\n')) {
            if (line.isBlank()) continue
            val context = contextOf(line)
            for (segment in scriptRuns(line)) {
                if (segment.isBlank()) continue
                val code = detect(segment) ?: continue
                val stats = WordCountEngine.stats(segment)
                val units = if (isCjkLanguage(code)) stats.allUnits else stats.wordTokens
                val a = agg.getOrPut(code) { Agg(code) }
                a.units += units
                a.chars += stats.charsNoSpaces
                a.contexts[context] = (a.contexts[context] ?: 0) + units
            }
        }
        val totalUnits = agg.values.sumOf { it.units }
        val totalChars = agg.values.sumOf { it.chars }
        val shares = agg.values
            .sortedWith(compareByDescending<Agg> { it.units }.thenBy { it.code })
            .map {
                LanguageShare(
                    code = it.code,
                    label = label(it.code),
                    units = it.units,
                    chars = it.chars,
                    percent = if (totalUnits == 0) 0.0 else round1(it.units * 100.0 / totalUnits),
                    contexts = it.contexts.toMap()
                )
            }
        if (shares.isEmpty()) {
            return Analysis(emptyList(), null, null, 0, 0, neutral, byScript)
        }
        return Analysis(
            languages = shares,
            dominantCode = shares.first().code,
            dominantLabel = shares.first().label,
            totalUnits = totalUnits,
            totalChars = totalChars,
            neutralChars = neutral,
            scripts = byScript
        )
    }

    private fun isCjkLanguage(code: String) = code == "ja" || code == "zh" || code == "ko"

    private fun round1(v: Double) = (v * 10.0).roundToInt() / 10.0

    private class Agg(val code: String) {
        var units = 0
        var chars = 0
        val contexts = LinkedHashMap<Context, Int>()
    }

    // ------------------------------- pembungkus background thread (anti-ANR)

    suspend fun analyzeAsync(text: String): Analysis =
        withContext(Dispatchers.Default) { analyze(text) }

    suspend fun detectAsync(text: String): String? =
        withContext(Dispatchers.Default) { detect(text) }
}
