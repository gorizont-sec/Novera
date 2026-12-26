package com.novera.app.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.Character
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Language Analytics Engine offline — v0.9.33 **Two-Pass** (perombakan besar).
 *
 * Masalah yang diperbaiki: novel campuran Indonesia + Rusia (nama tokoh asing +
 * dialog pendek) sebelumnya memunculkan bahasa palsu — `Turki (1 kata)`,
 * `Spanyol (0,7%)`, `Italia (0,4%)`, `Filipino (0,1%)`, `Melayu (2,1%)` — karena
 * SETIAP potongan pendek dinilai sendiri tanpa konteks dokumen.
 *
 * Algoritma baru:
 *
 * **Pass 1 — Profil bahasa dominan dokumen (Document Prior).**
 * Seluruh potongan Latin yang layak (>= 3 kata, tanpa token nama tokoh) dinilai
 * agregat; bahasa Latin dominan dokumen ditentukan dari VOLUME unit potongan yang
 * TERBUKTI kuat (bukan dari 1 kata nyasar).
 *
 * **Pass 2 — Klasifikasi potongan dengan prior & konteks tetangga.**
 * - Aksara non-Latin (Sirilik, Kana, Han, Hangul, Arab, Thai, dst.) tetap terdeteksi
 *   langsung lewat Unicode Script Ranges — hampir nol false positive.
 * - Potongan Latin pendek (< 4 kata) atau ambigu TIDAK langsung dilabeli bahasa lain
 *   hanya karena 1 kata kebetulan cocok — mereka MENGWARISKAN bahasa Latin dominan
 *   dokumen (Pass 1), kecuali sinyal multi-katanya benar-benar kuat.
 * - Kata irisan Indonesia/Melayu (dan, yang, di, ke, dari, itu, ini, aku, ...) diberi
 *   bobot RENDAH yang sama untuk keduanya; hanya kata PEMBEDA yang menentukan.
 * - Bahasa Latin sekunder baru muncul bila punya >= 2 kata unik khas di luar nama diri
 *   DAN melewati margin skor terhadap bahasa dominan — bukan 1 kata nyasar.
 * - Nama tokoh (token Title Case di tengah kalimat) DIABAIKAN saat menilai
 *   stopword/diakritik asing, sehingga nama karakter tidak dianggap bahasa Turki/Spanyol.
 * - Mode "Fokus Bahasa Naskah" per pengaturan ([Options.focusLanguages]) adalah
 *   *prior constraint* nyata: bahasa Latin di luar pilihan pengguna tidak akan muncul.
 *
 * Semua fungsi murni Kotlin → diuji di JVM (`LanguageEngineTest`). Untuk teks besar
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
        val scripts: Map<Script, Int>,
        /** v0.9.33: contoh potongan yang belum teridentifikasi (untuk dialog "Tidak diketahui"). */
        val unknownSamples: List<String> = emptyList()
    ) {
        val isEmpty: Boolean get() = languages.isEmpty()
    }

    /** Opsi analisis. [focusLanguages] kosong = Deteksi Otomatis. */
    data class Options(val focusLanguages: Set<String> = emptySet())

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
            val tokens = tokenize(text)
            if (tokens.isEmpty()) return null
            val sc = scoreLatin(tokens, focus = null)
            val best = pickBest(sc.scores)
            val code = if (best != null && isConfident(best, sc)) best else "und"
            val confidence = if (code == "und") 0.0
                else (sc.scores[best!!]!!.coerceAtLeast(3.0) / (tokens.size * 1.5 + 3.0)).coerceIn(0.45, 1.0)
            return code to confidence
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
            Script.OTHER, null -> "und" to 0.0
            Script.LATIN -> null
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

    // ------------------------------------------------------------- tokenisasi

    /** Satu token huruf: bentuk asli (untuk deteksi nama tokoh) + bentuk kecil. */
    internal data class Tok(val lower: String, val original: String, val sentenceStart: Boolean)

    private val SPLIT_RE = Regex("[^\\p{L}\\p{M}]+")
    private val SENTENCE_SPLIT_RE = Regex("(?<=[.!?…])\\s+")

    /**
     * Tokenisasi dengan jejak awal kalimat. Token pertama tiap kalimat/baris tidak
     * dianggap "nama tokoh" walau berhuruf kapital (awal kalimat memang kapital).
     */
    internal fun tokenize(text: String): List<Tok> {
        val out = mutableListOf<Tok>()
        val sentences = text.split('\n').flatMap { SENTENCE_SPLIT_RE.split(it) }
        for (sentence in sentences) {
            var first = true
            for (raw in SPLIT_RE.split(sentence)) {
                if (raw.isBlank()) continue
                out.add(Tok(raw.lowercase(Locale.ROOT), raw, first))
                first = false
            }
        }
        return out
    }

    private fun isProperNoun(tok: Tok): Boolean {
        if (tok.sentenceStart) return false
        val first = tok.original.firstOrNull { Character.isLetter(it) } ?: return false
        return Character.isUpperCase(first)
    }

    // ------------------------------------------------------------- skor Latin

    private const val W_SHARED = 1.0    // kata irisan id/ms — bobot rendah & setara
    private const val W_DISTINCT = 3.0  // kata pembeda khas satu bahasa
    private const val W_ACCENT = 2.5    // diakritik khas (sekali per bahasa per potongan)
    private const val W_SUFFIX_ID = 1.0 // imbuhan khas Indonesia (-nya, -lah, -kah)
    private const val W_ROMAJI = 3.0    // partikel romaji Jepang

    class LatinScore(
        val scores: Map<String, Double>,
        val distinctHits: Map<String, Int>,
        val sharedHits: Int
    )

    /** Nilai skor satu potongan Latin. Token nama tokoh (Title Case) diabaikan. */
    private fun scoreLatin(tokens: List<Tok>, focus: Set<String>?): LatinScore {
        val scores = HashMap<String, Double>()
        val distinctHits = HashMap<String, Int>()
        var shared = 0
        val accentHit = HashMap<String, Boolean>()

        fun add(code: String, pts: Double) { scores[code] = (scores[code] ?: 0.0) + pts }
        fun addHit(code: String) { distinctHits[code] = (distinctHits[code] ?: 0) + 1 }

        for (tok in tokens) {
            if (isProperNoun(tok)) continue  // nama tokoh TIDAK menyuap skor bahasa asing
            val t = tok.lower
            if (t in SHARED_IDMS) { shared++; add("id", W_SHARED); add("ms", W_SHARED); continue }
            for ((code, words) in DISTINCT_WORDS) {
                if (t in words) {
                    // Fokus bahasa: bahasa Latin di luar pilihan pengguna tidak ikut dinilai.
                    if (focus == null || code !in LATIN_CODES || code in focus) {
                        add(code, W_DISTINCT); addHit(code)
                    }
                }
            }
            for ((code, chars) in ACCENTS) {
                if (accentHit.putIfAbsent(code, true) == null &&
                    chars.any { t.contains(it) } &&
                    (focus == null || code !in LATIN_CODES || code in focus)
                ) add(code, W_ACCENT)
            }
            if (t.length >= 5 && t.endsWith("nya")) add("id", W_SUFFIX_ID)
            if (t.length >= 6 && (t.endsWith("lah") || t.endsWith("kah"))) add("id", W_SUFFIX_ID)
            if (t in ROMAJI_PARTICLES) { add("ja", W_ROMAJI); addHit("ja") }
        }
        return LatinScore(scores, distinctHits, shared)
    }

    /** Bahasa dengan skor tertinggi; seri diputus urutan preferensi (Indonesia dulu). */
    private fun pickBest(scores: Map<String, Double>): String? {
        if (scores.isEmpty()) return null
        val bestValue = scores.values.max()
        return PREFERENCE.firstOrNull { scores[it] == bestValue }
            ?: scores.entries.first { it.value == bestValue }.key
    }

    /** Potongan dianggap TERBUKTI kuat (layak jadi baris bahasa sendiri) bila: */
    private fun isConfident(code: String, sc: LatinScore): Boolean {
        val hits = sc.distinctHits[code] ?: 0
        val score = sc.scores[code] ?: 0.0
        return if (code == "id" || code == "ms") {
            // id/ms: kata irisan membantu, tapi minimal ada sinyal pembeda ATAU
            // cukup banyak kata fungsi (kalimat sungguhan, bukan nama tokoh).
            (hits >= 1 && score >= 3.0) || sc.sharedHits >= 3
        } else {
            hits >= 2 || (hits >= 1 && score >= 4.5)
        }
    }

    /**
     * Klasifikasi satu potongan (semua aksara) dengan prior dokumen.
     * [latinDominant] = bahasa Latin dominan dokumen (Pass 1) atau null.
     */
    private fun classifyRun(
        run: String,
        latinDominant: String?,
        options: Options
    ): String? {
        val scripts = scriptCounts(run)
        if (scripts.isEmpty()) return null
        val kana = (scripts[Script.HIRAGANA] ?: 0) + (scripts[Script.KATAKANA] ?: 0)
        val han = scripts[Script.HAN] ?: 0
        val hangul = scripts[Script.HANGUL] ?: 0
        val latin = scripts[Script.LATIN] ?: 0
        val other = scripts.filterKeys { it != Script.LATIN }.toList().maxByOrNull { it.second }

        // Aksara non-Latin: hampir nol false positive → langsung.
        if (kana > 0) return "ja"
        if (hangul > 0 && hangul >= (other?.second ?: 0)) return "ko"
        if (han > latin && han > 0 && other?.first == Script.HAN) return "zh"
        if (latin == 0 || (other != null && other.second > latin)) {
            return when (other?.first) {
                Script.CYRILLIC -> cyrillicCode(run)
                Script.ARABIC -> arabicCode(run)
                Script.THAI -> "th"
                Script.DEVANAGARI -> "hi"
                Script.GREEK -> "el"
                Script.HEBREW -> "he"
                Script.BENGALI -> "bn"
                Script.TAMIL -> "ta"
                Script.MYANMAR -> "my"
                Script.KHMER -> "km"
                Script.HAN -> "zh"
                Script.HANGUL -> "ko"
                Script.HIRAGANA, Script.KATAKANA -> "ja"
                else -> null
            }
        }

        // ---------------- Latin: prior dokumen + ambang bukti ----------------
        val focusLatin = options.focusLanguages.filter { it in LATIN_CODES }.toSet()
        val tokens = tokenize(run)
        if (tokens.isEmpty()) return null
        val sc = scoreLatin(tokens, focus = focusLatin.ifEmpty { null })
        val best = pickBest(sc.scores)
        val wordCount = tokens.size
        val focusLock = focusLatin.isNotEmpty()

        fun inherit(): String? = if (!focusLock || latinDominant == null || latinDominant in focusLatin)
            latinDominant else null

        if (best == null) return inherit() ?: "und"

        // Fokus bahasa: buang kandidat di luar pilihan pengguna.
        if (focusLock && best !in focusLatin) return inherit() ?: "und"

        val bestScore = sc.scores[best] ?: 0.0
        val bestHits = sc.distinctHits[best] ?: 0
        val domScore = sc.scores[latinDominant ?: ""] ?: 0.0
        val domHits = sc.distinctHits[latinDominant ?: ""] ?: 0

        // id vs Melayu: potongan yang beda tipis diwarisi bahasa dominan dokumen.
        if (latinDominant in IDEO_MALAY && best in IDEO_MALAY && best != latinDominant) {
            val runaway = bestHits >= 3 && (bestScore - domScore) >= 6.0
            if (!runaway) return latinDominant
            return best
        }

        // Bahasa sekunder Latin hanya boleh muncul dengan bukti jelas.
        if (latinDominant != null && best != latinDominant) {
            val clear = wordCount >= 4 && bestHits >= 2 && (bestScore - domScore) >= 2.0 &&
                (!focusLock || best in focusLatin)
            return if (clear) best else inherit()
        }

        // Tanpa prior dokumen (atau best == dominant): butuh bukti memadai.
        return if (isConfident(best, sc) || best == latinDominant) best
        else if (wordCount < 4) inherit() ?: "und"
        else "und"
    }

    private val IDEO_MALAY = setOf("id", "ms")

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

    /** Analisis lengkap satu teks (campuran bahasa sekalipun) — Two-Pass. */
    fun analyze(text: String, options: Options = Options()): Analysis {
        val byScript = scriptCounts(text)
        if (byScript.isEmpty()) {
            return Analysis(emptyList(), null, null, 0, 0, text.length, byScript)
        }
        val neutral = (text.length - byScript.values.sum()).coerceAtLeast(0)

        // ---------- Pass 0: pecah baris → konteks → lari aksara ----------
        data class Piece(val run: String, val context: Context)
        val pieces = ArrayList<Piece>()
        for (line in text.split('\n')) {
            if (line.isBlank()) continue
            val context = contextOf(line)
            for (segment in scriptRuns(line)) {
                if (segment.isBlank()) continue
                pieces.add(Piece(segment, context))
            }
        }

        // ---------- Pass 1: profil bahasa Latin dominan dokumen ----------
        // Volume unit potongan Latin (>= 3 kata) dikelompokkan per bahasa terbaiknya;
        // potongan pendek (< 3 kata) dan potongan tanpa sinyal tidak ikut menentukan
        // prior, sehingga 1 kata nyasar TIDAK bisa merebut profil dokumen.
        val latinUnits = HashMap<String, Int>()
        for (p in pieces) {
            val scripts = scriptCounts(p.run)
            if ((scripts[Script.LATIN] ?: 0) == 0) continue          // bukan Latin
            val tokens = tokenize(p.run)
            if (tokens.size < 3) continue                            // terlalu pendek utk prior
            val sc = scoreLatin(tokens, focus = null)
            val best = pickBest(sc.scores) ?: continue
            val st = WordCountEngine.stats(p.run)
            val units = if (isCjkLanguage(best)) st.allUnits else st.wordTokens
            latinUnits[best] = (latinUnits[best] ?: 0) + units
        }
        val latinDominant = latinUnits.entries
            .maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { PREFERENCE.indexOf(it.key) })
            ?.takeIf { it.value > 0 }?.key

        // ---------- Pass 2: klasifikasi tiap potongan dengan prior ----------
        val agg = LinkedHashMap<String, Agg>()
        val unknown = ArrayList<String>()
        for (p in pieces) {
            val code = classifyRun(p.run, latinDominant, options) ?: continue
            val stats = WordCountEngine.stats(p.run)
            val units = if (isCjkLanguage(code)) stats.allUnits else stats.wordTokens
            if (units <= 0 && stats.charsNoSpaces <= 0) continue
            val a = agg.getOrPut(code) { Agg(code) }
            a.units += units
            a.chars += stats.charsNoSpaces
            a.contexts[p.context] = (a.contexts[p.context] ?: 0) + units
            if (code == "und" && unknown.size < 6) {
                unknown.add(p.run.trim().take(80))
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
            return Analysis(emptyList(), null, null, 0, 0, neutral, byScript, unknown)
        }
        return Analysis(
            languages = shares,
            dominantCode = shares.first().code,
            dominantLabel = shares.first().label,
            totalUnits = totalUnits,
            totalChars = totalChars,
            neutralChars = neutral,
            scripts = byScript,
            unknownSamples = unknown
        )
    }

    private fun isCjkLanguage(code: String) = code == "ja" || code == "zh" || code == "ko"

    private fun round1(v: Double) = (v * 10.0).roundToInt() / 10.0

    private class Agg(val code: String) {
        var units = 0
        var chars = 0
        val contexts = LinkedHashMap<Context, Int>()
    }

    // --------------------------------------------------------------- kamus

    val LATIN_CODES = setOf("id", "ms", "en", "es", "fr", "de", "it", "pt", "nl", "pl", "tr", "vi", "fil")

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

    /**
     * Kata iris Indonesia/Melayu — bobot RENDAH dan SETARA untuk keduanya supaya
     * keduanya bisa dibedakan hanya lewat kata pembeda ([DISTINCT_WORDS]).
     */
    private val SHARED_IDMS = setOf(
        "dan", "yang", "di", "ke", "dari", "itu", "ini", "dengan", "untuk", "akan",
        "ada", "juga", "tetapi", "sudah", "dalam", "pada", "saat", "oleh", "lebih",
        "mereka", "saya", "kami", "kita", "aku", "kau", "dia", "ia", "bila", "kalau",
        "begitu", "para", "masih", "hanya", "seperti", "tentang", "bagi", "kepada"
    )

    /** Kata PEMBEDA per bahasa (bobot tinggi). id vs ms mengikuti daftar kata khas. */
    private val DISTINCT_WORDS: Map<String, Set<String>> = linkedMapOf(
        "id" to setOf(
            "tidak", "gak", "enggak", "bisa", "karena", "cuma", "saja", "banget", "sih",
            "dong", "deh", "gitu", "kayak", "yaudah", "bikin", "sekarang", "sedang",
            "adalah", "lalu", "daripada"
        ),
        "ms" to setOf(
            "sahaja", "kerana", "awak", "korang", "budak", "macam", "takkan", "nak",
            "tak", "hendak", "ialah", "jua", "bahawa", "cikgu", "kawan", "sangat",
            "telah", "boleh", "lazat"
        ),
        "en" to setOf(
            "the", "and", "of", "to", "in", "is", "was", "that", "it", "he", "she",
            "they", "with", "for", "not", "you", "this", "but", "have", "from", "as",
            "at", "be", "on", "are", "his", "her", "their", "we", "my", "over", "there",
            "what", "when", "were", "been", "do", "does", "did", "will", "would", "could"
        ),
        "es" to setOf(
            "el", "la", "los", "las", "un", "una", "de", "que", "y", "en", "es", "por",
            "con", "para", "no", "se", "su", "al", "del", "como", "más", "pero", "sus",
            "le", "ya", "muy", "esto", "hay", "está", "estaba", "hasta", "son"
        ),
        "fr" to setOf(
            "le", "la", "les", "un", "une", "des", "de", "du", "et", "est", "en", "que",
            "qui", "dans", "pour", "pas", "au", "aux", "sur", "avec", "ce", "il", "elle",
            "ne", "plus", "son", "sa", "ses", "nous", "vous", "cette", "être", "était"
        ),
        "de" to setOf(
            "der", "die", "das", "und", "ist", "nicht", "ein", "eine", "zu", "den", "dem",
            "des", "sich", "mit", "auf", "für", "von", "im", "es", "er", "sie", "wir",
            "auch", "aber", "als", "wie", "aus", "noch", "nur", "war", "hat", "wird"
        ),
        "it" to setOf(
            "il", "lo", "la", "gli", "le", "un", "una", "di", "che", "e", "è", "per",
            "con", "non", "in", "del", "della", "al", "alla", "come", "più", "ma", "si",
            "suo", "questo", "sono", "anche", "era", "hanno"
        ),
        "pt" to setOf(
            "os", "as", "um", "uma", "de", "do", "da", "que", "e", "em", "no", "na",
            "para", "com", "não", "é", "por", "se", "seu", "sua", "mais", "como", "mas",
            "foi", "ele", "ela", "muito", "isso", "está", "estava"
        ),
        "nl" to setOf(
            "de", "het", "een", "en", "van", "is", "dat", "op", "te", "in", "met",
            "voor", "niet", "zijn", "hij", "zij", "was", "maar", "ook", "als", "aan",
            "er", "door", "dit", "nog", "maar"
        ),
        "pl" to setOf(
            "i", "w", "z", "na", "do", "nie", "jest", "że", "się", "to", "jak", "ale",
            "po", "za", "od", "dla", "tym", "tak", "już", "oraz", "przez", "są", "jego",
            "jej", "bardzo", "był", "była"
        ),
        "tr" to setOf(
            "ve", "bir", "bu", "da", "de", "için", "ile", "çok", "ama", "daha", "gibi",
            "ne", "o", "ben", "sen", "biz", "siz", "var", "yok", "olan", "olarak",
            "kadar", "sonra", "değil", "güzel"
        ),
        "vi" to setOf(
            "và", "của", "là", "có", "không", "trong", "những", "được", "cho", "một",
            "các", "người", "này", "với", "để", "khi", "đã", "cũng", "như", "từ",
            "đến", "về", "rồi", "tôi", "chúng", "của"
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

    // ------------------------------- pembungkus background thread (anti-ANR)

    suspend fun analyzeAsync(text: String, options: Options = Options()): Analysis =
        withContext(Dispatchers.Default) { analyze(text, options) }

    suspend fun detectAsync(text: String): String? =
        withContext(Dispatchers.Default) { detect(text) }
}
