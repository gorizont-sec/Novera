package com.novera.app.util

import com.novera.app.data.Arc
import com.novera.app.data.ChKind
import com.novera.app.data.Chapter
import com.novera.app.data.Season
import com.novera.app.data.Series
import com.novera.app.data.Volume
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * NovelArchive (v0.9.21) — format arsip ZIP Novera yang murni Kotlin.
 *
 * Isi ZIP mengikuti hierarki nyata aplikasi:
 *
 *   `01 - Nama Series/Vol 01 - Nama Volume/Season 01 - Nama Season/Arc 01 - Nama Arc/01 - Bab 01 - Judul.txt`
 *
 * Setiap dokumen menjadi satu berkas `.txt` (isi naskah apa adanya). Season dan Arc
 * hanya muncul bila dipakai, jadi struktur yang datar tetap bisa dibaca kembali.
 * Semua fungsi di sini tanpa Android API supaya bisa diuji di JVM.
 */
object NovelArchive {

    const val FALLBACK = "Tanpa judul"
    private const val MAX_SEGMENT = 60

    /** Satu berkas di dalam ZIP: nama relatif + isi naskah. */
    data class Entry(val path: String, val text: String)

    /**
     * Satu dokumen hasil baca ZIP. Struktur dipakai NovelStore saat mengimpor:
     * Series/Volume wajib, Season dan Arc opsional.
     */
    data class ImportRow(
        val series: String,
        val volumeNo: Int,
        val volume: String,
        val seasonNo: Int?,
        val season: String?,
        val arcNo: Int?,
        val arc: String?,
        val kind: ChKind,
        val number: Int?,
        val title: String,
        val text: String
    )

    // ---------------------------------------------------------------- penamaan

    /** Buang karakter yang tidak sah pada nama berkas; jaga panjang tetap wajar. */
    fun clean(raw: String, fallback: String = FALLBACK): String {
        val replaced = raw.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "-")
        val collapsed = replaced.replace(Regex("\\s+"), " ").trim().trim('.', ' ')
        if (collapsed.isEmpty()) return fallback
        return if (collapsed.length <= MAX_SEGMENT) collapsed else collapsed.take(MAX_SEGMENT).trim()
    }

    private fun num2(n: Int): String = String.format(Locale.ROOT, "%02d", n)

    fun seriesDir(index: Int, title: String): String = "${num2(index)} - ${clean(title)}"
    fun volumeDir(no: Int, title: String): String = "Vol ${num2(no)} - ${clean(title)}"
    fun seasonDir(no: Int, title: String): String = "Season ${num2(no)} - ${clean(title)}"
    fun arcDir(no: Int, title: String): String = "Arc ${num2(no)} - ${clean(title)}"

    fun chapterFile(chapter: Chapter): String = when (chapter.kind) {
        ChKind.PROLOG -> "Prolog.txt"
        ChKind.EPILOG -> "Epilog.txt"
        ChKind.BAB -> {
            val no = chapter.no ?: 0
            if (no > 0) {
                "${num2(no)} - ${clean(chapter.title, "Bab ${num2(no)}")}.txt"
            } else {
                "${clean(chapter.title, "Bab")}.txt"
            }
        }
    }

    /** Nama berkas ZIP cadangan, mis. `Novera-backup-20261220-1530.zip`. */
    fun backupName(epochMs: Long): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date(epochMs))
        return "Novera-backup-$stamp.zip"
    }

    // ------------------------------------------------------------------ ekspor

    private fun order(chapter: Chapter): Int = when (chapter.kind) {
        ChKind.PROLOG -> -1
        ChKind.EPILOG -> 9_999_999
        ChKind.BAB -> chapter.no ?: 0
    }

    /**
     * Susun daftar berkas untuk ZIP. Series terurut sesuai tampilan, Volume menurut nomor,
     * kemudian Season/Arc menurut nomor. Dokumen tanpa Season/Arc diletakkan langsung
     * di folder Volume supaya tidak ada naskah yang hilang dari arsip.
     */
    fun plan(
        series: List<Series>,
        volumes: List<Volume>,
        seasons: List<Season>,
        arcs: List<Arc>,
        chapters: List<Chapter>
    ): List<Entry> {
        val out = mutableListOf<Entry>()
        val orderedSeries = series.sortedBy { clean(it.title).lowercase(Locale.ROOT) }

        orderedSeries.forEachIndexed { index, s ->
            val sDir = seriesDir(index + 1, s.title)
            volumes.filter { it.seriesId == s.id }.sortedBy { it.no }.forEach { v ->
                val vDir = "$sDir/${volumeDir(v.no, v.title)}"
                val volSeasons = seasons.filter { it.volId == v.id }.sortedBy { it.no }
                val seasonIds = volSeasons.map { it.id }.toSet()
                val volArcs = arcs
                    .filter { it.volumeId == v.id || (it.volumeId == null && it.seasonId != null && it.seasonId in seasonIds) }
                    .sortedBy { it.no }

                // Urutan baca: bagian pembuka, Arc, lalu epilog — epilog tidak boleh mendahului Arc.
                val volLoose = chapters.filter { it.volId == v.id && it.seasonId == null && it.arcId == null }
                volLoose.filter { it.kind != ChKind.EPILOG }.sortedBy { order(it) }
                    .forEach { out += Entry("$vDir/${chapterFile(it)}", it.content) }

                volArcs.filter { it.seasonId == null }.forEach { a ->
                    val aDir = "$vDir/${arcDir(a.no, a.title)}"
                    chapters.filter { it.arcId == a.id }.sortedBy { order(it) }
                        .forEach { out += Entry("$aDir/${chapterFile(it)}", it.content) }
                }

                volLoose.filter { it.kind == ChKind.EPILOG }.sortedBy { order(it) }
                    .forEach { out += Entry("$vDir/${chapterFile(it)}", it.content) }

                volSeasons.forEach { se ->
                    val seDir = "$vDir/${seasonDir(se.no, se.title)}"
                    val seLoose = chapters.filter { it.seasonId == se.id && it.arcId == null }
                    seLoose.filter { it.kind != ChKind.EPILOG }.sortedBy { order(it) }
                        .forEach { out += Entry("$seDir/${chapterFile(it)}", it.content) }
                    volArcs.filter { it.seasonId == se.id }.forEach { a ->
                        val aDir = "$seDir/${arcDir(a.no, a.title)}"
                        chapters.filter { it.arcId == a.id }.sortedBy { order(it) }
                            .forEach { out += Entry("$aDir/${chapterFile(it)}", it.content) }
                    }
                    seLoose.filter { it.kind == ChKind.EPILOG }.sortedBy { order(it) }
                        .forEach { out += Entry("$seDir/${chapterFile(it)}", it.content) }
                }
            }
        }
        return out
    }

    // ------------------------------------------------------------------ impor

    private val NUMBERED = Regex("^(?:(vol|season|arc)\\s+)?(\\d+)\\s*-\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val CHAPTER_NUMBER = Regex("^(\\d+)\\s*-\\s*(.+)$")

    /** Baca pasangan (nama relatif, isi) dari ZIP menjadi baris impor terurut. */
    fun parse(entries: List<Pair<String, String>>): List<ImportRow> {
        val rows = mutableListOf<ImportRow>()
        for ((rawPath, body) in entries) {
            val segments = rawPath.replace('\\', '/').trim('/').split('/').filter { it.isNotBlank() }
            if (segments.size < 3) continue
            val file = segments.last()
            if (!file.endsWith(".txt", ignoreCase = true)) continue
            val dirs = segments.dropLast(1)
            if (dirs.size > 4) continue

            val volumeMatch = NUMBERED.matchEntire(dirs[1]) ?: continue
            if (!volumeMatch.groupValues[1].equals("vol", ignoreCase = true)) continue
            val volumeNo = volumeMatch.groupValues[2].toIntOrNull() ?: continue
            val volumeTitle = clean(volumeMatch.groupValues[3])

            var seasonNo: Int? = null
            var seasonTitle: String? = null
            var arcNo: Int? = null
            var arcTitle: String? = null

            for (i in 2 until dirs.size) {
                val m = NUMBERED.matchEntire(dirs[i]) ?: continue
                when (m.groupValues[1].lowercase(Locale.ROOT)) {
                    "season" -> {
                        seasonNo = m.groupValues[2].toIntOrNull() ?: continue
                        seasonTitle = clean(m.groupValues[3])
                    }
                    "arc" -> {
                        arcNo = m.groupValues[2].toIntOrNull() ?: continue
                        arcTitle = clean(m.groupValues[3])
                    }
                }
            }

            val seriesTitle = NUMBERED.matchEntire(dirs[0])?.groupValues?.get(3)?.let { clean(it) }
                ?: clean(dirs[0])

            val base = file.dropLast(4).trim()
            val kind: ChKind
            var number: Int? = null
            val title: String
            when {
                base.equals("prolog", ignoreCase = true) -> {
                    kind = ChKind.PROLOG
                    title = "Prolog"
                }
                base.equals("epilog", ignoreCase = true) -> {
                    kind = ChKind.EPILOG
                    title = "Epilog"
                }
                else -> {
                    kind = ChKind.BAB
                    val m = CHAPTER_NUMBER.matchEntire(base)
                    if (m != null) {
                        number = m.groupValues[1].toIntOrNull()
                        title = clean(m.groupValues[2], "Bab")
                    } else {
                        title = clean(base, "Bab")
                    }
                }
            }

            rows += ImportRow(
                series = seriesTitle,
                volumeNo = volumeNo,
                volume = volumeTitle,
                seasonNo = seasonNo,
                season = seasonTitle,
                arcNo = arcNo,
                arc = arcTitle,
                kind = kind,
                number = number,
                title = title,
                text = body
            )
        }
        return rows
    }
}
