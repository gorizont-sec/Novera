package com.novera.app.data

import com.novera.app.util.WordCountEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Tes JVM murni [StatsHistoryStore]: snapshot harian nyata (delta 4 mode), seed dari
 * tanggal ubah bab, dan rekor — tanpa Android, berkas di folder sementara.
 */
class StatsHistoryStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun bindFresh(): Unit = StatsHistoryStore.bindDir(tmp.newFolder("stats"))

    private fun epochOf(date: String, hour: Int = 10): Long {
        val parts = date.split('-')
        val c = Calendar.getInstance(TimeZone.getDefault(), Locale.ROOT)
        c.clear()
        c.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), hour, 0, 0)
        return c.timeInMillis
    }

    @Test fun recordSave_accumulatesDeltaPerDay() {
        bindFresh()
        val before = WordCountEngine.stats("Satu dua tiga")
        val after = WordCountEngine.stats("Satu dua tiga empat lima bulan bintang langit pagi")
        StatsHistoryStore.recordSave("ch1", "ser1", before, after, epochOf("2026-12-20"))
        val after2 = WordCountEngine.stats(
            "Satu dua tiga empat lima bulan bintang langit pagi dan terus menulis")
        StatsHistoryStore.recordSave("ch1", "ser1", after, after2, epochOf("2026-12-20", 12))
        val days = StatsHistoryStore.days()
        assertEquals(1, days.size)
        assertEquals("2026-12-20", days[0].date)
        assertEquals(9, days[0].deltaWords)          // delta 6 + delta 3
        assertEquals(setOf("ch1"), days[0].chapterIds)
        assertEquals(setOf("ser1"), days[0].seriesIds)
        assertEquals("ch1", days[0].longestChapterId)
        assertEquals(12, days[0].longestWords)
    }

    @Test fun recordSave_deltaCanBeNegative() {
        bindFresh()
        val big = WordCountEngine.stats("Aku menulis banyak sekali kata hari ini di beranda")
        val small = WordCountEngine.stats("Aku menulis")
        StatsHistoryStore.recordSave("ch1", null, big, small, epochOf("2026-12-21"))
        val d = StatsHistoryStore.snapshotFor("2026-12-21")!!
        assertEquals(-7, d.deltaWords)
        assertTrue(d.deltaLit < 0)
    }

    @Test fun seedFromChapters_runsOnce_andUsesUpdatedAt() {
        bindFresh()
        val content = "Bab pertama berisi beberapa kata untuk pengujian seed riwayat harian."
        StatsHistoryStore.seedFromChapters(listOf(
            StatsHistoryStore.SeedChapter("c1", "s1", epochOf("2026-12-10"), content),
            StatsHistoryStore.SeedChapter("c2", "s1", epochOf("2026-12-12"), content)
        ))
        // Seed ulang tidak boleh menambah dobel.
        StatsHistoryStore.seedFromChapters(listOf(
            StatsHistoryStore.SeedChapter("c1", "s1", epochOf("2026-12-10"), content)
        ))
        val days = StatsHistoryStore.days()
        assertEquals(2, days.size)
        assertEquals("2026-12-10", days[0].date)
        assertEquals("2026-12-12", days[1].date)
        assertEquals(10, days[0].deltaWords)
        assertTrue(StatsHistoryStore.isSeeded())
    }

    @Test fun mostProductiveDay_andLongest() {
        bindFresh()
        val st = WordCountEngine.stats("satu dua tiga")
        StatsHistoryStore.recordSave("a", null, WordCountEngine.Stats(), st, epochOf("2026-12-01"))
        StatsHistoryStore.recordSave("b", null, WordCountEngine.Stats(),
            WordCountEngine.stats("satu dua tiga empat lima enam tujuh"), epochOf("2026-12-03"))
        assertEquals("2026-12-03", StatsHistoryStore.mostProductiveDay()?.date)
        assertEquals(7, StatsHistoryStore.mostProductiveDay()?.deltaWords)
        assertEquals("b" to 7, StatsHistoryStore.longestChapterEver())
    }

    @Test fun wordsBetween_andActiveDays() {
        bindFresh()
        val st = WordCountEngine.stats("satu dua tiga")
        StatsHistoryStore.recordSave("a", null, WordCountEngine.Stats(), st, epochOf("2026-12-01"))
        StatsHistoryStore.recordSave("a", null, WordCountEngine.Stats(), st, epochOf("2026-12-05"))
        assertEquals(6, StatsHistoryStore.wordsBetween("2026-12-01", "2026-12-31"))
        assertEquals(2, StatsHistoryStore.activeDaysBetween("2026-12-01", "2026-12-31"))
        assertEquals(3, StatsHistoryStore.wordsBetween("2026-12-03", "2026-12-05"))
    }

    @Test fun persistence_survivesRebind() {
        val dir = tmp.newFolder("stats2")
        StatsHistoryStore.bindDir(dir)
        val st = WordCountEngine.stats("satu dua tiga")
        StatsHistoryStore.recordSave("a", "s", WordCountEngine.Stats(), st, epochOf("2026-12-15"))
        StatsHistoryStore.seedFromChapters(emptyList())
        assertTrue(StatsHistoryStore.isSeeded())

        // Rebind = simulasi restart aplikasi.
        StatsHistoryStore.bindDir(dir)
        val days = StatsHistoryStore.days()
        assertEquals(1, days.size)
        assertEquals(3, days[0].deltaWords)
        assertEquals("s", days[0].seriesIds.first())
        assertTrue(StatsHistoryStore.isSeeded())
    }

    @Test fun dateKey_isLocalYYYYMMDD() {
        val key = StatsHistoryStore.dateKey(epochOf("2026-12-26", 23))
        assertTrue("format YYYY-MM-DD", key.matches(Regex("\\d{4}-\\d{2}-\\d{2}")))
        assertEquals("2026-12-26", key)
        val range = StatsHistoryStore.rangeDates(epochOf("2026-12-07"), 7)
        assertEquals(7, range.size)
        assertEquals("2026-12-01", range.first())
        assertEquals("2026-12-07", range.last())
    }

    @Test fun blankChapters_areNotSeeded() {
        bindFresh()
        StatsHistoryStore.seedFromChapters(listOf(
            StatsHistoryStore.SeedChapter("c1", "s1", epochOf("2026-12-10"), "   ")
        ))
        assertTrue(StatsHistoryStore.days().isEmpty())
        assertNull(StatsHistoryStore.mostProductiveDay())
        assertFalse(StatsHistoryStore.days().isNotEmpty())
    }
}
