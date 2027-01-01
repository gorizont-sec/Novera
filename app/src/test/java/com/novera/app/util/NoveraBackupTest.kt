package com.novera.app.util

import com.novera.app.data.db.entity.ArcEntity
import com.novera.app.data.db.entity.ChapterEntity
import com.novera.app.data.db.entity.CharacterEntity
import com.novera.app.data.db.entity.NoteEntity
import com.novera.app.data.db.entity.SeasonEntity
import com.novera.app.data.db.entity.SeriesEntity
import com.novera.app.data.db.entity.VolumeEntity
import com.novera.app.data.db.entity.WorldEntryEntity
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

/**
 * Tes sistem cadangan ZIP Novera (v0.9.40) — murni JVM:
 * nama berkas (auto/manual + stempel waktu zona waktu perangkat), manifest JSON
 * lossless berisi jalur relatif, struktur standar `Novera_Backup/`, checksum
 * SHA-256, pemulihan round-trip penuh, fallback arsip lama, TOLERANSI jalur
 * (awalan/kapitasi/urutan folder berbeda), dan retensi pemangkasan yang
 * TIDAK PERNAH menyentuh `*_manual.zip`.
 */
class NoveraBackupTest {

    private var previousTimeZone: TimeZone? = null

    @Before
    fun fixTimeZone() {
        // Nama berkas memakai zona waktu perangkat — kunci ke satu zona supaya
        // tes deterministik di CI (UTC) maupun lokal (WIB).
        previousTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jakarta"))
    }

    @After
    fun restoreTimeZone() {
        previousTimeZone?.let { TimeZone.setDefault(it) }
    }

    // ------------------------------------------------------------- penamaan

    @Test
    fun backupNameFollowsSpecAutoAndManual() {
        // 2026-12-28T11:25:30Z = 18:25:30 WIB (zona waktu perangkat, bukan UTC)
        val epoch = 1798457130000L
        assertEquals("NoveraBackup_20261228_182530_manual.zip",
            NoveraBackup.backupName(epoch, BackupPrefs.BackupMode.MANUAL))
        assertEquals("NoveraBackup_20261228_182530_auto.zip",
            NoveraBackup.backupName(epoch, BackupPrefs.BackupMode.AUTO))
    }

    @Test
    fun modeAndEpochRoundTripFromFileName() {
        val name = "NoveraBackup_20261228_182530_auto.zip"
        assertEquals(BackupPrefs.BackupMode.AUTO, NoveraBackup.modeOf(name))
        val epoch = NoveraBackup.epochOf(name)
        assertNotNull(epoch)
        assertEquals("NoveraBackup_20261228_182530_auto.zip",
            NoveraBackup.backupName(epoch!!, BackupPrefs.BackupMode.AUTO))
        assertEquals(null, NoveraBackup.modeOf("dokumen-lain.zip"))
        assertEquals(null, NoveraBackup.epochOf("NoveraBackup_tidak-valid.zip"))
    }

    @Test
    fun sanitizeKeepsUnicodeStripsIllegal() {
        // Unicode dipertahankan (Indonesia, Jepang, Korea, Rusia)
        assertEquals("Luna dan Kunci Salju",
            NoveraBackup.clean("Luna dan Kunci Salju"))
        assertEquals("雪の物語", NoveraBackup.clean("雪の物語"))
        assertEquals("Луна", NoveraBackup.clean("Луна"))
        // Karakter ilegal sistem berkas diganti satu-per-satu (3 ilegal → 3 tanda hubung)
        assertEquals("A-B-C-D", NoveraBackup.clean("A/B\\C:D"))
        // Semua karakter ilegal → sisa hanya tanda hubung (bukan fallback: tidak kosong)
        assertEquals("--------", NoveraBackup.clean(" /:*?\"<>| "))
        // Kosong setelah dibersihkan → fallback
        assertEquals("Tanpa judul", NoveraBackup.clean("   "))
    }

    // ------------------------------------------------------- manifest & plan

    private fun sampleManifest(): NoveraBackup.Manifest {
        val series = SeriesEntity(
            id = "s1", ownerId = "local", title = "Kisah Novera",
            description = "Sinopsis pendek", status = "sedang ditulis",
            language = "Indonesia", genresJson = "[\"Fantasi\"]", tagsJson = "[]",
            createdAt = 1000L, updatedAt = 2000L
        )
        val volume = VolumeEntity(
            id = "v1", seriesId = "s1", number = 1, title = "Awal Mula",
            synopsis = "Vol satu", status = "ide", useSeason = true,
            createdAt = 1000L, updatedAt = 2000L
        )
        val season = SeasonEntity(
            id = "sn1", volumeId = "v1", number = 1, title = "Musim Gugur",
            summary = "", status = "ide"
        )
        val arc = ArcEntity(
            id = "a1", volumeId = "v1", seasonId = "sn1", number = 1,
            title = "Menara Timur", summary = "Perjalanan naik menara",
            goal = "Menemui penguasa", period = "Hari 1-7", status = "direncanakan"
        )
        val chapter = ChapterEntity(
            id = "c1", volumeId = "v1", seasonId = "sn1", arcId = "a1", kind = "BAB",
            number = 1, title = "Pintu Terbuka", synopsis = "", status = "draft",
            wordCount = 6, content = "Isi bab satu.", createdAt = 1000L, updatedAt = 2000L
        )
        return NoveraBackup.Manifest(
            createdAtMs = 3000L, appVersion = "0.9.40", mode = "manual",
            series = listOf(series), volumes = listOf(volume),
            seasons = listOf(season), arcs = listOf(arc), chapters = listOf(chapter),
            characters = emptyList(), roster = emptyList(),
            world = listOf(
                WorldEntryEntity(id = "w1", seriesId = "s1", category = "Lokasi",
                    name = "Kota Salju", description = "Kota utama", notes = "")
            ),
            timeline = emptyList(),
            notes = listOf(
                NoteEntity(id = "n1", ownerId = "local", seriesId = null,
                    title = "Ide cepat", body = "Tulis lanjutan besok", pinned = true)
            )
        )
    }

    @Test
    fun planEntriesProduceFullHierarchyWithManifestImagesAndText() {
        val manifest = sampleManifest()
        val cover = byteArrayOf(0x89.toByte(), 0x50)      // fake jpg header-ish
        val entries = NoveraBackup.planEntries(
            manifest,
            chapterContent = mapOf("c1" to "Isi bab satu."),
            coverImages = mapOf("s1" to cover),
            volumeCoverImages = emptyMap(),
            portraitImages = emptyMap()
        )
        val paths = entries.map { it.path }
        val root = NoveraBackup.ROOT
        // Berkas akar standar Novera_Backup/
        assertTrue("$root/${NoveraBackup.MANIFEST_NAME}" in paths)
        assertTrue("$root/${NoveraBackup.README_NAME}" in paths)
        assertTrue("$root/${NoveraBackup.CHECKSUMS_NAME}" in paths)
        // Hierarki folder sesuai spesifikasi
        assertTrue("$root/Series_01_Kisah Novera/Sampul.jpg" in paths)
        assertTrue("$root/Series_01_Kisah Novera/Genre.txt" in paths)
        assertTrue("$root/Series_01_Kisah Novera/Pendahuluan.txt" in paths)
        assertTrue("$root/Series_01_Kisah Novera/INFO_SERIES/series.json" in paths)
        assertTrue("$root/Series_01_Kisah Novera/PLOT_DAN_STRUKTUR/struktur.json" in paths)
        assertTrue(paths.contains(
            "$root/Series_01_Kisah Novera/Vol_01_Awal Mula/Season_01_Musim Gugur/Arc_01_Menara Timur/01_Pintu Terbuka.txt"))
        // WORLDBUILDING per kategori + Catatan_Cepat
        assertTrue(paths.contains("$root/Series_01_Kisah Novera/WORLDBUILDING/Lokasi/Kota Salju.txt"))
        assertTrue(paths.contains("$root/Catatan_Cepat/Ide cepat.txt"))
        // Folder siap pakai untuk fitur mendatang ditandai README bila kosong
        assertTrue(paths.contains("$root/Series_01_Kisah Novera/STORYBOARD/README.txt"))
        assertTrue(paths.contains("$root/Series_01_Kisah Novera/MUSIC_STUDIO/README.txt"))
        assertTrue(paths.contains("$root/TEMPLATE_NOVERA/README.txt"))
        assertTrue(paths.contains("$root/MEDIA_BERSAMA/README.txt"))
        // Isi gambar tersimpan utuh
        val sampul = entries.first { it.path == "$root/Series_01_Kisah Novera/Sampul.jpg" }
        assertTrue(sampul.bytes!!.contentEquals(cover))
        // Isi bab ikut dari content map
        val bab = entries.first { it.path.endsWith("01_Pintu Terbuka.txt") }
        assertEquals("Isi bab satu.", bab.text)
    }

    @Test
    fun manifestCarriesExplicitRelativePaths() {
        val manifest = sampleManifest()
        val json = JSONObject(NoveraBackup.buildManifestJson(manifest))
        assertEquals(NoveraBackup.SCHEMA, json.getInt("schema"))
        assertEquals(NoveraBackup.ROOT, json.getString("root"))
        val series = json.getJSONArray("series").getJSONObject(0)
        assertEquals("Series_01_Kisah Novera/Sampul.jpg", series.getString("cover"))
        val chapter = json.getJSONArray("chapters").getJSONObject(0)
        assertTrue(chapter.getString("file").endsWith("01_Pintu Terbuka.txt"))
        val volume = json.getJSONArray("volumes").getJSONObject(0)
        assertTrue(volume.getString("cover").endsWith("Sampul.jpg"))
    }

    @Test
    fun manifestJsonRoundTripKeepsAllEntities() {
        val manifest = sampleManifest()
        val json = NoveraBackup.buildManifestJson(manifest)
        val entries = mapOf(
            "${NoveraBackup.ROOT}/${NoveraBackup.MANIFEST_NAME}" to json.toByteArray(Charsets.UTF_8)
        )
        val payload = NoveraBackup.restorePayloadFrom(entries)
        assertNotNull(payload)
        assertTrue(payload!!.fromManifest)
        assertEquals(1, payload.series.size)
        assertEquals(1, payload.volumes.size)
        assertEquals(1, payload.seasons.size)
        assertEquals(1, payload.arcs.size)
        assertEquals(1, payload.chapters.size)
        assertEquals(1, payload.world.size)
        assertEquals(1, payload.notes.size)
        // Field lossless
        assertEquals("Kisah Novera", payload.series[0].title)
        assertEquals("[\"Fantasi\"]", payload.series[0].genresJson)
        assertEquals("Menara Timur", payload.arcs[0].title)
        assertEquals("Hari 1-7", payload.arcs[0].period)
        assertEquals("Musim Gugur", payload.seasons[0].title)
        assertEquals(1000L, payload.series[0].createdAt)
        assertEquals(2000L, payload.series[0].updatedAt)
        assertTrue(payload.notes[0].pinned)
        assertEquals(null, payload.notes[0].seriesId)
    }

    @Test
    fun zipRoundTripRestoresChapterTextAndImages() {
        val manifest = sampleManifest()
        val cover = byteArrayOf(0x89.toByte(), 0x50, 0x4E.toByte())
        val entries = NoveraBackup.planEntries(
            manifest,
            chapterContent = mapOf("c1" to "Isi bab satu."),
            coverImages = mapOf("s1" to cover),
            volumeCoverImages = emptyMap(),
            portraitImages = emptyMap()
        )
        // Simulasikan isi ZIP sebagai peta jalur → bytes (teks di-encode)
        val zipMap = entries.associate { e ->
            e.path to (e.text?.toByteArray(Charsets.UTF_8) ?: e.bytes ?: ByteArray(0))
        }
        val payload = NoveraBackup.restorePayloadFrom(zipMap)!!
        // Konten bab dibaca dari berkas .txt di dalam ZIP
        assertEquals("Isi bab satu.", payload.chapterContent["c1"])
        // Sampul Series dibaca kembali
        assertTrue(payload.coverImages["s1"]!!.contentEquals(cover))
        // ChapterEntity content kosong di manifest; restoreFull akan mengisi dari chapterContent
        assertEquals("", payload.chapters[0].content)
    }

    // ------------------------------------------------- toleransi jalur (bug asli)

    /**
     * REGRESI bug asli: arsip lama menamai folder Series menurut urutan JUDUL
     * (A–Z) tetapi manifest mencatat urutan PEMBUATAN. Bila keduanya berbeda,
     * `Sampul.jpg` tidak pernah cocok dan semua gambar hilang setelah restore.
     */
    @Test
    fun restoreFindsCoversWhenSeriesOrderDiffersFromManifest() {
        val mirei = SeriesEntity(
            id = "s-mirei", ownerId = "local", title = "Mirei",
            createdAt = 1000L, updatedAt = 2000L
        )
        val jdkdjdjd = SeriesEntity(
            id = "s-jdkdjdjd", ownerId = "local", title = "Jdkdjdjd",
            createdAt = 3000L, updatedAt = 4000L
        )
        val manifest = NoveraBackup.Manifest(
            createdAtMs = 5000L, appVersion = "0.9.40", mode = "manual",
            // Urutan PEMBUATAN: Mirei lebih dulu — berbeda dengan urutan judul.
            series = listOf(mirei, jdkdjdjd),
            volumes = emptyList(), seasons = emptyList(), arcs = emptyList(),
            chapters = emptyList(), characters = emptyList(), roster = emptyList(),
            world = emptyList(), timeline = emptyList(), notes = emptyList()
        )
        val coverMirei = byteArrayOf(1, 2, 3)
        val coverJdk = byteArrayOf(9, 8, 7)
        val entries = NoveraBackup.planEntries(
            manifest, emptyMap(),
            coverImages = mapOf("s-mirei" to coverMirei, "s-jdkdjdjd" to coverJdk),
            volumeCoverImages = emptyMap(), portraitImages = emptyMap()
        )
        // Simulasikan arsip lama: tanpa awalan Novera_Backup/ dan tanpa jalur eksplisit.
        val legacy = entries.associate { e ->
            e.path.removePrefix("${NoveraBackup.ROOT}/") to
                (e.text?.toByteArray(Charsets.UTF_8) ?: e.bytes ?: ByteArray(0))
        }.toMutableMap()
        val schema1 = JSONObject(NoveraBackup.buildManifestJson(manifest))
        schema1.put("schema", 1)
        schema1.getJSONArray("series").let { a ->
            for (i in 0 until a.length()) a.getJSONObject(i).remove("cover")
        }
        legacy[NoveraBackup.MANIFEST_NAME] = schema1.toString().toByteArray(Charsets.UTF_8)

        val payload = NoveraBackup.restorePayloadFrom(legacy)!!
        assertTrue("sampul Mirei harus ketemu",
            payload.coverImages["s-mirei"]!!.contentEquals(coverMirei))
        assertTrue("sampul Jdkdjdjd harus ketemu",
            payload.coverImages["s-jdkdjdjd"]!!.contentEquals(coverJdk))
    }

    /** Pembaca ZIP tidak peduli awalan folder, garis miring awal, dan kapitasi nama. */
    @Test
    fun restoreToleratesMissingRootPrefixAndCase() {
        val manifest = sampleManifest()
        val cover = byteArrayOf(0x89.toByte(), 0x50)
        val entries = NoveraBackup.planEntries(
            manifest,
            chapterContent = mapOf("c1" to "Isi bab satu."),
            coverImages = mapOf("s1" to cover),
            volumeCoverImages = emptyMap(),
            portraitImages = emptyMap()
        )
        val mangled = entries.associate { e ->
            val p = e.path.removePrefix("${NoveraBackup.ROOT}/")
                .replace("Sampul.jpg", "SAMPUL.JPG")
                .replace("01_Pintu Terbuka.txt", "01_pintu_terbuka.TXT")
            "/$p" to (e.text?.toByteArray(Charsets.UTF_8) ?: e.bytes ?: ByteArray(0))
        }
        val payload = NoveraBackup.restorePayloadFrom(mangled)!!
        assertTrue(payload.coverImages["s1"]!!.contentEquals(cover))
        assertEquals("Isi bab satu.", payload.chapterContent["c1"])
    }

    /** Gambar tetap pulih meski manifest tidak mencantumkan jalur (fallback pemindaian). */
    @Test
    fun restoreScansCoverWhenManifestHasNoPath() {
        val manifest = sampleManifest()
        val cover = byteArrayOf(0x89.toByte(), 0x50)
        val entries = NoveraBackup.planEntries(
            manifest, emptyMap(),
            coverImages = mapOf("s1" to cover),
            volumeCoverImages = emptyMap(), portraitImages = emptyMap()
        )
        val noPath = entries.associate { e ->
            e.path.removePrefix("${NoveraBackup.ROOT}/") to
                (e.text?.toByteArray(Charsets.UTF_8) ?: e.bytes ?: ByteArray(0))
        }.toMutableMap()
        val json = JSONObject(NoveraBackup.buildManifestJson(manifest))
        json.getJSONArray("series").getJSONObject(0).remove("cover")
        noPath[NoveraBackup.MANIFEST_NAME] = json.toString().toByteArray(Charsets.UTF_8)

        val payload = NoveraBackup.restorePayloadFrom(noPath)!!
        assertTrue(payload.coverImages["s1"]!!.contentEquals(cover))
    }

    // ------------------------------------------------------------- checksum

    @Test
    fun checksumsCoverEveryFileAndDetectCorruption() {
        val manifest = sampleManifest()
        val entries = NoveraBackup.planEntries(
            manifest,
            chapterContent = mapOf("c1" to "Isi bab satu."),
            coverImages = mapOf("s1" to byteArrayOf(1, 2, 3)),
            volumeCoverImages = emptyMap(),
            portraitImages = emptyMap()
        )
        val map = entries.associate {
            it.path to (it.text?.toByteArray(Charsets.UTF_8) ?: it.bytes ?: ByteArray(0))
        }
        val checksums = map.entries.first { it.key.endsWith(NoveraBackup.CHECKSUMS_NAME) }.value
        val text = String(checksums, Charsets.UTF_8)
        // Satu baris per berkas, kecuali berkas checksum itu sendiri.
        assertEquals(entries.size - 1, text.trim().lines().size)
        assertEquals(0, NoveraBackup.checksumMismatches(map))

        val corrupted = map.toMutableMap()
        val genrePath = entries.first { it.path.endsWith("Genre.txt") }.path
        corrupted[genrePath] = "dirubah".toByteArray(Charsets.UTF_8)
        assertTrue(NoveraBackup.checksumMismatches(corrupted) > 0)
    }

    // ---------------------------------------------------------- arsip lama

    @Test
    fun legacyZipWithoutManifestStillImports() {
        // Struktur arsip lama NovelArchive: "01 - Judul/Vol 01 - X/01 - Bab.txt"
        val zipMap = mapOf(
            "01 - Kisah Lama/Vol 01 - Awal/01 - Pembuka.txt" to "Naskah lama.".toByteArray(Charsets.UTF_8)
        )
        val payload = NoveraBackup.restorePayloadFrom(zipMap)
        assertNotNull(payload)
        assertEquals(false, payload!!.fromManifest)
        assertEquals(1, payload.series.size)
        assertEquals(1, payload.chapters.size)
        assertEquals("Naskah lama.", payload.chapterContent[payload.chapters[0].id])
    }

    @Test
    fun corruptedZipEntriesDoNotCrashParsing() {
        // JSON manifest rusak → fallback legacy → null bila pola tidak cocok (tanpa crash)
        val entries = mapOf(NoveraBackup.MANIFEST_NAME to "{ ini bukan json }".toByteArray())
        assertNull(NoveraBackup.restorePayloadFrom(entries))
    }

    // --------------------------------------------------------------- retensi

    private fun file(name: String, epoch: Long, mode: BackupPrefs.BackupMode) =
        NoveraBackup.BackupFile(name, epoch, mode, 1024L)

    @Test
    fun pruneOnlyDeletesOldAutoZips() {
        val files = listOf(
            file("NoveraBackup_20261228_120000_auto.zip", 1766923200000L, BackupPrefs.BackupMode.AUTO),
            file("NoveraBackup_20261228_110000_auto.zip", 1766919600000L, BackupPrefs.BackupMode.AUTO),
            file("NoveraBackup_20261227_110000_auto.zip", 1766833200000L, BackupPrefs.BackupMode.AUTO),
            file("NoveraBackup_20261226_110000_auto.zip", 1766746800000L, BackupPrefs.BackupMode.AUTO)
        )
        val pruned = NoveraBackup.prunePlan(files, retention = 2)
        assertEquals(2, pruned.size)
        // Terlama dulu: dua ZIP auto terlama yang dibuang
        assertTrue(pruned.all { it.epochMs <= 1766833200000L })
    }

    @Test
    fun pruneNeverTouchesManualZips() {
        val files = listOf(
            file("NoveraBackup_20261201_090000_manual.zip", 1764570000000L, BackupPrefs.BackupMode.MANUAL),
            file("NoveraBackup_20261202_090000_auto.zip", 1764656400000L, BackupPrefs.BackupMode.AUTO),
            file("NoveraBackup_20261203_090000_auto.zip", 1764742800000L, BackupPrefs.BackupMode.AUTO)
        )
        val pruned = NoveraBackup.prunePlan(files, retention = 1)
        assertEquals(1, pruned.size)
        assertEquals(BackupPrefs.BackupMode.AUTO, pruned[0].mode)
        assertTrue("manual tidak boleh dipangkas otomatis",
            pruned.none { it.mode == BackupPrefs.BackupMode.MANUAL })
    }

    @Test
    fun pruneUnlimitedKeepsEverything() {
        val files = listOf(
            file("NoveraBackup_20261201_090000_auto.zip", 1L, BackupPrefs.BackupMode.AUTO),
            file("NoveraBackup_20261202_090000_auto.zip", 2L, BackupPrefs.BackupMode.AUTO)
        )
        assertTrue(NoveraBackup.prunePlan(files, retention = 0).isEmpty())
    }

    // -------------------------------------------------------------- ringkasan

    @Test
    fun summaryLineBuildsHumanReadableText() {
        assertEquals("3 Series · 42 Bab · 9 Karakter",
            NoveraBackup.summaryLine(mapOf("series" to 3, "chapters" to 42,
                "characters" to 9, "notes" to 0, "volumes" to 0)))
        assertEquals("Arsip", NoveraBackup.summaryLine(emptyMap()))
    }

    @Test
    fun restoreResultSummaryListsEveryRestoredKind() {
        assertEquals(
            "2 Series, 4 Bab, 2 Karakter, 1 Catatan, 5 Gambar",
            NoveraBackup.RestoreResult(
                series = 2, chapters = 4, characters = 2, notes = 1, images = 5
            ).summaryLine()
        )
        assertEquals("tidak ada data", NoveraBackup.RestoreResult().summaryLine())
        assertEquals(
            14,
            NoveraBackup.RestoreResult(series = 2, chapters = 4, images = 8).total
        )
    }
}
