package com.novera.app.util

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tes JVM murni Language Analytics Engine (offline, tanpa Android). */
class LanguageEngineTest {

    private fun code(text: String): String? = LanguageEngine.detect(text)

    // ---------------------------------------------------------------- aksara

    @Test fun detectsScriptsWithHighAccuracy() {
        assertEquals("ja", code("これは日本語の文章です。"))
        assertEquals("ja", code("カタカナのテキスト"))          // kana tanpa kanji
        assertEquals("zh", code("这是中文的句子。"))              // Hanzi tanpa kana
        assertEquals("ko", code("한국어 문장입니다."))
        assertEquals("ru", code("Это русский текст."))
        assertEquals("uk", code("Це український текст про їжу."))
        assertEquals("ar", code("هذا نص عربي."))
        assertEquals("fa", code("پدر من در خانه است."))
        assertEquals("th", code("ภาษาไทยสวยงามมาก"))
        assertEquals("hi", code("यह हिंदी वाक्य है।"))
        assertEquals("el", code("Αυτό είναι ελληνικό κείμενο."))
        assertEquals("he", code("זה טקסט בעברית."))
        assertEquals("bn", code("এটি বাংলা বাক্য।"))
        assertEquals("ta", code("இது தமிழ் வாக்கியம்."))
        assertEquals("my", code("ဤသည် မြန်မာ စာသား ဖြစ်သည်။"))
        assertEquals("km", code("នេះជាអត្ថបទខ្មែរ។"))
    }

    @Test fun kanaWinsOverKanjiInJapaneseSentence() {
        // Kalimat didominasi kanji tetapi memuat kana → tetap Jepang.
        assertEquals("ja", code("日本語能力試験の準備"))
    }

    // -------------------------------------------------------- bahasa Latin

    @Test fun latinStopwords_separateIndonesianFromMalay() {
        assertEquals("id", code("Ini adalah rumah yang besar dan indah."))
        assertEquals("ms", code("Rumah ini sangat besar kerana dia telah bekerja keras."))
    }

    @Test fun latinStopwords_otherMajorLanguages() {
        assertEquals("en", code("The dog is in the house and the cat is on the mat."))
        assertEquals("es", code("El niño pequeño juega en la casa con su perro."))
        assertEquals("fr", code("Le chat est dans la maison avec une clé."))
        assertEquals("de", code("Der Hund ist nicht groß und er läuft schnell."))
        assertEquals("it", code("Il cane è nella casa e lui corre più veloce."))
        assertEquals("pt", code("O cachorro não está em casa mas ele é muito rápido."))
        assertEquals("nl", code("Het huis is niet groot maar het is van mij."))
        assertEquals("pl", code("Ten dom jest już bardzo duży i jest dla niego."))
        assertEquals("tr", code("Bu kitap çok güzel ve ilginç bir hikaye."))
        assertEquals("vi", code("Câu chuyện này rất hay về tình bạn của chúng tôi."))
        assertEquals("fil", code("Ang mga bata ay naglalaro sa labas."))
        assertEquals("ja", code("Watashi wa gakusei desu."))
    }

    @Test fun neutralText_hasNoLanguage() {
        assertNull(code("12345 --- 🙂"))
        assertNull(code("   "))
    }

    // ------------------------------------------------------ teks campuran

    @Test fun mixedScriptText_isCountedProportionally() {
        val text = """
            Aku duduk di beranda dan menulis catatan ini dengan tenang.
            「おはようございます」 kata sang gadis dari balik pintu.
            Она сказала это вчера вечером.
        """.trimIndent()
        val a = LanguageEngine.analyze(text)
        val codes = a.languages.map { it.code }
        assertTrue(codes.contains("id"))
        assertTrue(codes.contains("ja"))
        assertTrue(codes.contains("ru"))
        assertEquals("id", a.dominantCode)
        assertEquals("Indonesia", a.dominantLabel)
        assertEquals(a.totalUnits, a.languages.sumOf { it.units })
        val percentSum = a.languages.sumOf { it.percent }
        assertTrue("persen harus ~100, bukan $percentSum", percentSum in 99.0..101.0)
        assertTrue(a.languages.first().percent > 40.0)
        assertEquals("Tidak ada bahasa ganda", codes.distinct(), codes)
    }

    @Test fun scriptRuns_splitMixedSentenceIntoThreeRuns() {
        val runs = LanguageEngine.scriptRuns("Dia berkata 「こんにちは」 lalu pergi")
        assertEquals(3, runs.size)
        assertEquals("Dia berkata", runs[0].trim())
        assertEquals("こんにちは", runs[1])
        assertEquals("lalu pergi", runs[2].trim())
    }

    @Test fun neutralCharacters_areSeparatedFromLanguages() {
        val a = LanguageEngine.analyze("Ini adalah catatan 12345 dengan 67 emoji 🙂 dan tautan https://novera.app")
        assertTrue(a.neutralChars > 10)
        assertEquals("id", a.dominantCode)
        assertEquals(a.totalChars + a.neutralChars > 0, true)
    }

    @Test fun emptyAnalysis_isEmptyAndSafe() {
        val a = LanguageEngine.analyze("")
        assertTrue(a.isEmpty)
        assertNull(a.dominantCode)
        assertEquals(0, a.totalUnits)
    }

    @Test fun contexts_classifyDialogNarrativeMonologTitle() {
        assertEquals(LanguageEngine.Context.DIALOG, LanguageEngine.contextOf("\"Aku pergi,\" katanya."))
        assertEquals(LanguageEngine.Context.DIALOG, LanguageEngine.contextOf("「こんにちは」"))
        assertEquals(LanguageEngine.Context.DIALOG, LanguageEngine.contextOf("— Aku pergi sekarang."))
        assertEquals(LanguageEngine.Context.DIALOG, LanguageEngine.contextOf("«Bonjour» katanya."))
        assertEquals(LanguageEngine.Context.MONOLOG, LanguageEngine.contextOf("(dia ragu sebentar)"))
        assertEquals(LanguageEngine.Context.MONOLOG, LanguageEngine.contextOf("*Aku harus pulang*"))
        assertEquals(LanguageEngine.Context.TITLE, LanguageEngine.contextOf("# Bab Satu"))
        assertEquals(LanguageEngine.Context.TITLE, LanguageEngine.contextOf("[Catatan sistem: draf]"))
        assertEquals(LanguageEngine.Context.NARRATIVE, LanguageEngine.contextOf("Angin bertiup dari utara."))
    }

    @Test fun contexts_areCountedPerLanguage() {
        val text = "Aku melihat langit yang biru.\n「おはよう」 kata dia."
        val a = LanguageEngine.analyze(text)
        val id = a.languages.first { it.code == "id" }
        val ja = a.languages.first { it.code == "ja" }
        assertTrue((id.contexts[LanguageEngine.Context.NARRATIVE] ?: 0) > 0)
        assertTrue((ja.contexts[LanguageEngine.Context.DIALOG] ?: 0) > 0)
    }

    @Test fun labels_areHumanReadable() {
        assertEquals("Indonesia", LanguageEngine.label("id"))
        assertEquals("Tidak diketahui", LanguageEngine.label("zz"))
        assertEquals("Mandarin", LanguageEngine.label("zh"))
        assertNotNull(LanguageEngine.contextLabel(LanguageEngine.Context.MONOLOG))
    }

    @Test fun asyncAnalysis_runsOnBackgroundDispatcher() = runBlocking {
        val a = LanguageEngine.analyzeAsync("Ini adalah kalimat Indonesia yang panjang dan jelas.")
        assertEquals("id", a.dominantCode)
        assertEquals("ja", LanguageEngine.detectAsync("これはテストです。"))
    }

    @Test fun confidence_isReportedForUi() {
        val ja = LanguageEngine.detectWithScore("これはテストです。")
        assertNotNull(ja)
        assertEquals("ja", ja!!.first)
        assertTrue(ja.second in 0.5..1.0)
        assertNull(LanguageEngine.detectWithScore("12345"))
    }

    // ------------------------------------ v0.9.33: Two-Pass prior dokumen

    /** Novel Indonesia + Rusia (kasus nyata pengguna): nama tokoh asing + dialog pendek. */
    @Test fun mixedIndonesianRussian_noFalsePositives() {
        val novel = """
            Ilkay menatap jendela lama di ujung lorong sekolah itu.
            — Ilkay, apa kau benar-benar akan pergi begitu saja? tanya Dmitri pelan.
            «Да, я уже решил это вчера» jawab Ilkay datar.
            Pada pagi buta Kota Kazan masih diselimuti kabut tipis di beranda.
            — А ты уверен в этом? bisik Dmitri sambil merapikan tas kecilnya.
            Aku tidak tahu harus menjawab apa, kataku dalam hati saja.
            «Пора идти» tambahnya lalu berjalan lebih cepat meninggalkan halaman sekolah.
        """.trimIndent()
        val a = LanguageEngine.analyze(novel)
        val codes = a.languages.map { it.code }
        assertEquals("id", a.dominantCode)
        assertTrue("Rusia harus terdeteksi", codes.contains("ru"))
        // False positive yang dulu muncul di novel seperti ini WAJIB hilang:
        assertTrue("tidak boleh Turki", !codes.contains("tr"))
        assertTrue("tidak boleh Spanyol", !codes.contains("es"))
        assertTrue("tidak boleh Italia", !codes.contains("it"))
        assertTrue("tidak boleh Filipino", !codes.contains("fil"))
        assertTrue("tidak boleh Melayu palsu", !codes.contains("ms"))
        // Tidak diketahui harusnya kecil atau tidak ada (potongan mewarisi konteks).
        val und = a.languages.firstOrNull { it.code == "und" }
        assertTrue("Tidak diketahui harus kecil, bukan ${und?.percent}%",
            und == null || und.percent < 5.0)
        assertEquals("Tidak ada bahasa ganda", codes.distinct(), codes)
    }

    /** Indonesia + Jepang + Inggris tetap terdeteksi proporsional. */
    @Test fun mixedIndonesianJapaneseEnglish_proportional() {
        val text = """
            Aku menutup buku itu dan menarik napas panjang di beranda rumah.
            「こんにちは」 sapanya lembut sekali sampai terdengar jelas.
            What are you doing here? katanya sambil tertawa kecil menutup pembicaraan.
        """.trimIndent()
        val a = LanguageEngine.analyze(text)
        val codes = a.languages.map { it.code }
        assertTrue(codes.contains("ja"))
        assertTrue(codes.contains("en"))
        assertEquals("id", a.dominantCode)
        assertTrue("Indonesia harus dominan, dapat ${a.languages.first().percent}",
            a.languages.first().percent > 35.0)
        val en = a.languages.first { it.code == "en" }
        assertTrue("Inggris proporsional: ${en.percent}", en.percent > 8.0)
        assertTrue(a.languages.first().percent + en.percent +
            (a.languages.firstOrNull { it.code == "ja" }?.percent ?: 0.0) <= 101.0)
    }

    /** Fokus Bahasa Naskah: prior constraint nyata — bahasa Latin di luar pilihan tidak muncul. */
    @Test fun focusLanguages_blockStrangersLatin() {
        val text = """
            Ilkay berjalan di sepanjang koridor kampus yang sepi pada pagi itu.
            — No puedes hacer esto aquí y ahora, Dmitri? gumang teman lama di bangku.
            «Пора домой» katanya lalu membereskan buku ke dalam tas kulitnya.
        """.trimIndent()
        val auto = LanguageEngine.analyze(text)
        // Tanpa fokus: kalimat Spanyol yang punya cukup kata khas boleh muncul sendiri.
        assertTrue(auto.languages.map { it.code }.contains("id"))
        assertTrue(auto.languages.map { it.code }.contains("ru"))
        assertTrue(auto.languages.map { it.code }.contains("es"))

        val focused = LanguageEngine.analyze(text, LanguageEngine.Options(setOf("id", "ru")))
        val codes = focused.languages.map { it.code }
        assertTrue("Spanyol tidak boleh muncul saat fokus id+ru", !codes.contains("es"))
        assertTrue(codes.contains("ru"))
        assertEquals("id", focused.dominantCode)
    }

    /** Contoh potongan tak dikenal diekspos untuk dialog "Tidak diketahui". */
    @Test fun unknownSamples_exposedForDialog() {
        val a = LanguageEngine.analyze("Xyzzy qwerty zxcv thnwb plkjm.")
        assertTrue(a.languages.map { it.code }.contains("und"))
        assertTrue(a.unknownSamples.isNotEmpty())
        assertTrue(a.unknownSamples.first().isNotBlank())
    }

    /** Nama tokoh berulang tidak boleh dianggap bahasa asing. */
    @Test fun repeatedProperNouns_areNotALanguage() {
        val text = """
            Santiago menoleh ke arah Ilkay yang berdiri di dekat pintu belakang kelas.
            — Santiago, ilmu itu bukan milik kita berdua saja, ucap Ilkay lirih sekali.
        """.trimIndent()
        val a = LanguageEngine.analyze(text)
        val codes = a.languages.map { it.code }
        assertTrue(!codes.contains("es"))   // Santiago bukan bahasa Spanyol
        assertTrue(!codes.contains("tr"))   // Ilkay bukan bahasa Turki
        assertEquals("id", a.dominantCode)
    }
}
