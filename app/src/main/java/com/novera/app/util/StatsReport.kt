package com.novera.app.util

import kotlin.math.roundToInt

/**
 * Perhitungan laporan Statistik & Kata (tahap 3 perombakan).
 *
 * Murni Kotlin (tanpa Android) supaya bisa diuji di JVM lewat `StatsReportTest`.
 * Layar Statistik hanya menyusun tampilan dari hasil object ini.
 */
object StatsReport {

    /** Satu bab yang sudah diberi judul Series/Volume (bukan id). v0.9.33: + id untuk navigasi. */
    data class Doc(
        val series: String,
        val volume: String,
        val title: String,
        val words: Int,
        val id: String = "",
        val seriesId: String = "",
        val volumeId: String = ""
    )

    /** Satu batang grafik: label, jumlah kata, dan persentase 0..100. */
    data class Slice(val label: String, val words: Int, val percent: Double)

    data class Summary(val words: Int, val docs: Int, val withWords: Int, val series: Int, val avg: Int)

    enum class GroupBy { SERIES, VOLUME, CHAPTER }

    fun summarize(docs: List<Doc>): Summary {
        val total = docs.sumOf { it.words.coerceAtLeast(0) }
        val withWords = docs.count { it.words > 0 }
        val seriesCount = docs.filter { it.words > 0 }.map { it.series }.distinct().size
        val avg = if (withWords == 0) 0 else (total.toDouble() / withWords).roundToInt()
        return Summary(total, docs.size, withWords, seriesCount, avg)
    }

    /** Total teks untuk mode terpilih dari sekumpulan Stats per bab. */
    fun modeTotal(stats: List<WordCountEngine.Stats>, mode: WordCountEngine.Mode, countSpaces: Boolean = true): Int =
        stats.sumOf { WordCountEngine.count(it, mode, countSpaces) }

    /** Distribusi unit per Series/Volume/Bab; persentase dari total. */
    fun byGroup(docs: List<Doc>, by: GroupBy): List<Slice> {
        val agg = LinkedHashMap<String, Int>()
        for (d in docs) {
            if (d.words <= 0) continue
            val key = when (by) {
                GroupBy.SERIES -> d.series
                GroupBy.VOLUME -> d.volume
                else -> d.title
            }
            agg[key] = (agg[key] ?: 0) + d.words
        }
        val total = agg.values.sum()
        if (total == 0) return emptyList()
        return agg.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { Slice(it.key, it.value, round1(it.value * 100.0 / total)) }
    }

    /** Tren bab terbaru (maks [limit] bab berisi naskah); persen = tinggi batang relatif ke bab terpanjang. */
    fun trend(docs: List<Doc>, limit: Int = 10): List<Slice> {
        val filled = docs.filter { it.words > 0 }.takeLast(limit)
        val max = filled.maxOfOrNull { it.words } ?: 0
        if (max == 0) return emptyList()
        return filled.map { Slice(it.title, it.words, round1(it.words * 100.0 / max)) }
    }

    private fun round1(v: Double) = (v * 10.0).roundToInt() / 10.0
}
