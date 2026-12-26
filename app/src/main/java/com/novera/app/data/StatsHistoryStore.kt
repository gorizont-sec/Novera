package com.novera.app.data

import android.content.Context
import com.novera.app.util.WordCountEngine
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * StatsHistoryStore (v0.9.33) — snapshot harian STATISTIK NYATA.
 *
 * Sumber data (semua nyata, tanpa angka fiktif):
 * - [recordSave] dipanggil dari `NovelStore.saveContent` setiap naskah bab tersimpan
 *   (otomatis lewat `StoryAutosave` maupun simpan manual), jadi delta kata/karakter
 *   per hari lokal (YYYY-MM-DD) mengikuti ketikan pengguna.
 * - [seedFromChapters] menanam titik awal dari tanggal ubah bab yang SUDAH ADA di
 *   Room (`updatedAt`), dihitung dengan `WordCountEngine` — sekali saja, berkas
 *   penanda memastikan tidak dobel.
 *
 * Satu baris berkas = satu hari (format tab-separated, kompatibel JVM):
 * `d<TAB>date<TAB>lit<TAB>cjk<TAB>words<TAB>all<TAB>chapterIds<TAB>seriesIds<TAB>longestId<TAB>longestWords`
 * Delta boleh negatif (pengguna menghapus teks). Tulis ATOMIK: tulis berkas sementara
 * lalu rename, jadi crash di tengah tulis tidak merusak data.
 *
 * Murni Kotlin untuk logika inti → diuji di JVM lewat `StatsHistoryStoreTest`.
 */
object StatsHistoryStore {

    data class DaySnapshot(
        val date: String,                 // YYYY-MM-DD (zona lokal perangkat)
        val deltaLit: Int,                // delta Literal (karakter, termasuk spasi)
        val deltaCjk: Int,                // delta karakter CJK
        val deltaWords: Int,              // delta kata (mode Kata-kata)
        val deltaAll: Int,                // delta unit Semua (kata + CJK)
        val chapterIds: Set<String>,
        val seriesIds: Set<String>,
        val longestChapterId: String?,
        val longestWords: Int
    ) {
        val hasActivity: Boolean get() = deltaWords != 0 || deltaAll != 0 || chapterIds.isNotEmpty()
    }

    data class SeedChapter(
        val chapterId: String,
        val seriesId: String?,
        val updatedAtMs: Long,
        val content: String
    )

    private const val SEP = "\t"
    private const val MARKER_SEED = "seeded.v1"

    private lateinit var file: File
    private val days = LinkedHashMap<String, DaySnapshot>()
    private var seeded = false

    /** Panggil sekali dari `NoveraApp.onCreate`. */
    fun bind(context: Context) = bindDir(File(context.filesDir, "stats"))

    internal fun bindDir(dir: File) {
        if (!dir.exists()) dir.mkdirs()
        file = File(dir, "stats_history.txt")
        load()
    }

    // ------------------------------------------------------------------ tulis

    /**
     * Catat satu penyimpanan bab. [before] = statistik isi bab SEBELUM ditimpa,
     * [after] = statistik isi baru — keduanya dihitung dengan `WordCountEngine`
     * supaya angkanya 100% konsisten dengan Editor dan layar Statistik.
     */
    @Synchronized
    fun recordSave(
        chapterId: String,
        seriesId: String?,
        before: WordCountEngine.Stats,
        after: WordCountEngine.Stats,
        epochMs: Long
    ) {
        if (!::file.isInitialized) return
        val date = dateKey(epochMs)
        val old = days[date] ?: DaySnapshot(date, 0, 0, 0, 0, emptySet(), emptySet(), null, 0)
        val deltaWords = after.wordTokens - before.wordTokens
        val longestNow = if (after.wordTokens >= old.longestWords && after.wordTokens > 0) chapterId else old.longestChapterId
        val longestCount = if (longestNow == chapterId) after.wordTokens else old.longestWords
        days[date] = DaySnapshot(
            date = date,
            deltaLit = old.deltaLit + (after.charsWithSpaces - before.charsWithSpaces),
            deltaCjk = old.deltaCjk + (after.cjkChars - before.cjkChars),
            deltaWords = old.deltaWords + deltaWords,
            deltaAll = old.deltaAll + (after.allUnits - before.allUnits),
            chapterIds = old.chapterIds + chapterId,
            seriesIds = if (seriesId.isNullOrBlank()) old.seriesIds else old.seriesIds + seriesId,
            longestChapterId = longestNow,
            longestWords = longestCount
        )
        persist()
    }

    /** Seed titik awal dari bab yang sudah ada (tanggal ubah nyata, tanpa angka fiktif). */
    @Synchronized
    fun seedFromChapters(items: List<SeedChapter>) {
        if (!::file.isInitialized || seeded) return
        seeded = true
        for (item in items) {
            if (item.content.isBlank()) continue
            val st = WordCountEngine.stats(item.content)
            if (st.wordTokens <= 0 && st.cjkChars <= 0) continue
            val date = dateKey(item.updatedAtMs)
            val old = days[date] ?: DaySnapshot(date, 0, 0, 0, 0, emptySet(), emptySet(), null, 0)
            val longest = maxOf(old.longestWords, st.wordTokens)
            days[date] = old.copy(
                deltaLit = old.deltaLit + st.charsWithSpaces,
                deltaCjk = old.deltaCjk + st.cjkChars,
                deltaWords = old.deltaWords + st.wordTokens,
                deltaAll = old.deltaAll + st.allUnits,
                chapterIds = old.chapterIds + item.chapterId,
                seriesIds = if (item.seriesId.isNullOrBlank()) old.seriesIds else old.seriesIds + item.seriesId,
                longestChapterId = if (st.wordTokens >= old.longestWords) item.chapterId else old.longestChapterId,
                longestWords = longest
            )
        }
        if (days.isNotEmpty()) persist()
    }

    // ------------------------------------------------------------------ baca

    @Synchronized
    fun days(): List<DaySnapshot> = days.values.sortedBy { it.date }

    @Synchronized
    fun snapshotFor(date: String): DaySnapshot? = days[date]

    @Synchronized
    fun isSeeded(): Boolean = seeded

    /** Hari paling produktif (delta kata terbesar, nyata dari snapshot harian). */
    fun mostProductiveDay(): DaySnapshot? =
        days().filter { it.deltaWords > 0 }.maxByOrNull { it.deltaWords }

    /** Rekor bab terpanjang yang pernah tersimpan (id + jumlah kata). */
    fun longestChapterEver(): Pair<String, Int>? =
        days().mapNotNull { d -> d.longestChapterId?.let { it to d.longestWords } }.maxByOrNull { it.second }

    /** Total delta kata dalam rentang tanggal inklusif (YYYY-MM-DD). */
    fun wordsBetween(fromDate: String, toDate: String): Int =
        days().filter { it.date >= fromDate && it.date <= toDate }.sumOf { it.deltaWords }

    /** Jumlah hari aktif (ada delta kata) dalam rentang tanggal inklusif. */
    fun activeDaysBetween(fromDate: String, toDate: String): Int =
        days().filter { it.date >= fromDate && it.date <= toDate && it.deltaWords > 0 }.size

    // ------------------------------------------------------------------ tanggal

    /** Kunci tanggal lokal (zona perangkat) untuk satu epoch ms. */
    fun dateKey(epochMs: Long): String {
        val c = Calendar.getInstance()
        c.timeInMillis = epochMs
        return String.format(
            Locale.ROOT, "%04d-%02d-%02d",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)
        )
    }

    /** Daftar kunci tanggal YYYY-MM-DD sebanyak [backDays] hari ke belakang dari [endEpochMs] (inklusif). */
    fun rangeDates(endEpochMs: Long, backDays: Int): List<String> {
        val out = ArrayList<String>(backDays.coerceAtLeast(1))
        val c = Calendar.getInstance()
        c.timeInMillis = endEpochMs
        for (i in (backDays - 1) downTo 0) {
            val d = (c.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -i) }
            out.add(String.format(Locale.ROOT, "%04d-%02d-%02d",
                d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH)))
        }
        return out
    }

    /** Kunci bulan YYYY-MM untuk satu epoch ms. */
    fun monthKey(epochMs: Long): String {
        val c = Calendar.getInstance()
        c.timeInMillis = epochMs
        return String.format(Locale.ROOT, "%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
    }

    /** Zona waktu perangkat — dipakai RecapManager agar batas periode konsisten. */
    fun deviceZone(): TimeZone = TimeZone.getDefault()

    // ------------------------------------------------------------- persistensi

    @Synchronized
    private fun load() {
        days.clear()
        seeded = false
        if (!file.exists()) return
        runCatching {
            file.readLines().forEach { line ->
                val t = line.split(SEP)
                if (t.isEmpty()) return@forEach
                when (t[0]) {
                    "s" -> seeded = t.getOrNull(1) == MARKER_SEED
                    "d" -> if (t.size >= 10) {
                        val snap = DaySnapshot(
                            date = t[1],
                            deltaLit = t[2].toIntOrNull() ?: 0,
                            deltaCjk = t[3].toIntOrNull() ?: 0,
                            deltaWords = t[4].toIntOrNull() ?: 0,
                            deltaAll = t[5].toIntOrNull() ?: 0,
                            chapterIds = t[6].split(',').filter { it.isNotBlank() }.toSet(),
                            seriesIds = t[7].split(',').filter { it.isNotBlank() }.toSet(),
                            longestChapterId = t[8].takeIf { it.isNotBlank() },
                            longestWords = t[9].toIntOrNull() ?: 0
                        )
                        days[snap.date] = snap
                    }
                }
            }
        }
    }

    @Synchronized
    private fun persist() {
        if (!::file.isInitialized) return
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.bufferedWriter().use { w ->
                if (seeded) w.write("s$SEP$MARKER_SEED\n")
                days.values.sortedBy { it.date }.forEach { d ->
                    w.write(listOf(
                        "d", d.date, d.deltaLit.toString(), d.deltaCjk.toString(),
                        d.deltaWords.toString(), d.deltaAll.toString(),
                        d.chapterIds.joinToString(","), d.seriesIds.joinToString(","),
                        d.longestChapterId ?: "", d.longestWords.toString()
                    ).joinToString(SEP))
                    w.write("\n")
                }
            }
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) tmp.copyTo(file, overwrite = true)
        }
    }
}
