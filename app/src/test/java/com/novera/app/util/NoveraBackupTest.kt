package com.novera.app.util

import com.novera.app.data.db.entity.ArcEntity
import com.novera.app.data.db.entity.ChapterEntity
import com.novera.app.data.db.entity.NoteEntity
import com.novera.app.data.db.entity.SeasonEntity
import com.novera.app.data.db.entity.SeriesEntity
import com.novera.app.data.db.entity.VolumeEntity
import com.novera.app.data.db.entity.WorldEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes sistem cadangan ZIP Novera (v0.9.35) — murni JVM:
 * nama berkas (auto/manual + stempel waktu UTC), manifest JSON lossless,
 * struktur hierarki ZIP (Series → Vol → Season → Arc → Bab + gambar),
 * pemulihan round-trip penuh, fallback arsip lama, dan retensi pemangkasan
 * yang TIDAK PERNAH menyentuh `*_manual.zip`.
 */
class NoveraBackupTest {

    // ------------------------------------------------------------- penamaan

    @Test
    fun backupNameFollowsSpecAutoAndManual() {
        // 2026-12-28T11:25:30Z (UTC — zona format dikunci di NoveraBackup) →
        // NoveraBackup_20261228_112530_manual.zip
        val epoch = 1798457130000L
        assertEquals("NoveraBackup_20261228_112530_manual.zip",
            NoveraBackup.backupName(epoch, BackupPrefs.BackupMode.MANUAL))
        assertEquals("NoveraBackup_20261228_112530_auto.zip",
            NoveraBackup.backupName(epoch, BackupPrefs.BackupMode.AUTO))
    }

    @Test
    fun modeAndEpochRoundTripFromFileName() {
        val name = "NoveraBackup_20261228_112530_auto.zip"
        assertEquals(BackupPrefs.BackupMode.AUTO, NoveraBackup.modeOf(name))
        val epoch = NoveraBackup.epochOf(name)
        assertNotNull(epoch)
        assertEquals("NoveraBackup_20261228_112530_auto.zip",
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
            createdAtMs = 3000L, appVersion = "0.9.35", mode = "manual",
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
        // Manifest selalu ada
        assertTrue("novera_manifest.json" in paths)
        // Hierarki folder sesuai spesifikasi
        assertTrue(paths.contains("Series_01_Kisah Novera/Sampul.jpg"))
        assertTrue(paths.contains("Series_01_Kisah Novera/Genre.txt"))
        assertTrue(paths.contains("Series_01_Kisah Novera/Pendahuluan.txt"))
        assertTrue(paths.contains(
            "Series_01_Kisah Novera/Vol_01_Awal Mula/Season_01_Musim Gugur/Arc_01_Menara Timur/01_Pintu Terbuka.txt"))
        // WORLDBUILDING per kategori + Catatan_Cepat
        assertTrue(paths.contains("Series_01_Kisah Novera/WORLDBUILDING/Lokasi/Kota Salju.txt"))
        assertTrue(paths.contains("Catatan_Cepat/Ide cepat.txt"))
        // Isi gambar tersimpan utuh
        val sampul = entries.first { it.path == "Series_01_Kisah Novera/Sampul.jpg" }
        assertTrue(sampul.bytes!!.contentEquals(cover))
        // Isi bab ikut dari content map
        val bab = entries.first { it.path.endsWith("01_Pintu Terbuka.txt") }
        assertEquals("Isi bab satu.", bab.text)
    }

    @Test
    fun manifestJsonRoundTripKeepsAllEntities() {
        val manifest = sampleManifest()
        val json = NoveraBackup.buildManifestJson(manifest)
        val entries = mapOf(NoveraBackup.MANIFEST_NAME to json.toByteArray(Charsets.UTF_8))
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
}