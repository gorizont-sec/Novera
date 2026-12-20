package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsReportTest {

    private val docs = listOf(
        StatsReport.Doc("Nilai", "Vol 1", "Bab 01", 100),
        StatsReport.Doc("Nilai", "Vol 1", "Bab 02", 300),
        StatsReport.Doc("Nilai", "Vol 2", "Bab 03", 0),
        StatsReport.Doc("Senja", "Vol 1", "Bab 01", 100)
    )

    @Test fun summarizeCountsTotalDocsSeriesAndAverage() {
        val s = StatsReport.summarize(docs)
        assertEquals(500, s.words)
        assertEquals(4, s.docs)
        assertEquals(3, s.withWords)
        assertEquals(2, s.series)
        assertEquals(167, s.avg) // 500 / 3 = 166.67 -> 167
    }

    @Test fun summarizeEmptyIsZero() {
        val s = StatsReport.summarize(emptyList())
        assertEquals(0, s.words)
        assertEquals(0, s.avg)
        assertEquals(0, s.series)
    }

    @Test fun byGroupSeriesSumsAndSorts() {
        val rows = StatsReport.byGroup(docs, StatsReport.GroupBy.SERIES)
        assertEquals(2, rows.size)
        assertEquals("Nilai", rows[0].label)
        assertEquals(400, rows[0].words)
        assertEquals(80.0, rows[0].percent, 0.001)
        assertEquals("Senja", rows[1].label)
        assertEquals(20.0, rows[1].percent, 0.001)
    }

    @Test fun byGroupVolumeSumsPerVolumeAndSkipsEmpty() {
        val rows = StatsReport.byGroup(docs, StatsReport.GroupBy.VOLUME)
        // Vol 2 hanya berisi Bab 03 yang kosong, jadi tidak muncul sebagai baris nol.
        assertEquals(1, rows.size)
        assertEquals("Vol 1", rows[0].label)
        assertEquals(500, rows[0].words)
        assertEquals(100.0, rows[0].percent, 0.001)
        assertTrue(rows.none { it.words == 0 })
    }

    @Test fun byGroupReturnsEmptyWhenNoWords() {
        val empty = listOf(StatsReport.Doc("A", "V", "Bab", 0))
        assertTrue(StatsReport.byGroup(empty, StatsReport.GroupBy.SERIES).isEmpty())
    }

    @Test fun trendUsesLatestFilledAndPeaksAt100() {
        val rows = StatsReport.trend(docs, limit = 10)
        // Bab kosong (Bab 03) dilewati; urutan tetap urutan dokumen.
        assertEquals(3, rows.size)
        assertEquals("Bab 01", rows.first().label)
        assertEquals(33.3, rows.first().percent, 0.001)
        // Bab terpanjang (300 kata) menjadi batang penuh 100%.
        assertEquals("Bab 02", rows[1].label)
        assertEquals(300, rows[1].words)
        assertEquals(100.0, rows[1].percent, 0.001)
        assertEquals(33.3, rows.last().percent, 0.001)
    }

    @Test fun trendHonoursLimit() {
        val rows = StatsReport.trend(docs, limit = 2)
        assertEquals(2, rows.size)
        assertEquals("Bab 02", rows.first().label)
        assertEquals("Bab 01", rows.last().label)
    }

    @Test fun trendEmptyWhenNoWords() {
        assertTrue(StatsReport.trend(listOf(StatsReport.Doc("A", "V", "Bab", 0))).isEmpty())
    }

    @Test fun modeTotalSumsEachMode() {
        val stats = listOf(
            WordCountEngine.stats("Halo dunia"),          // 2 kata, 10 karakter (9 tanpa spasi)
            WordCountEngine.stats("你好世界")               // 4 CJK
        )
        assertEquals(2, StatsReport.modeTotal(stats, WordCountEngine.Mode.WORDS))
        assertEquals(4, StatsReport.modeTotal(stats, WordCountEngine.Mode.CJK))
        assertEquals(6, StatsReport.modeTotal(stats, WordCountEngine.Mode.ALL))
        // 9 karakter tanpa spasi (Latin) + 4 karakter CJK = 13.
        assertEquals(13, StatsReport.modeTotal(stats, WordCountEngine.Mode.LITERAL, countSpaces = false))
    }
}
