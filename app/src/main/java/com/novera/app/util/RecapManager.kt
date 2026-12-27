package com.novera.app.util

import android.content.Context
import com.novera.app.data.NovelStore
import com.novera.app.data.StatsHistoryStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * RecapManager (v0.9.33) — Recap Otomatis ala Wrapped dengan DATA NYATA.
 *
 * Aturan kemunculan (WAJIB):
 * - Tombol/banner Recap TIDAK pernah tampil permanen. Banner hanya muncul bila
 *   [readyRecap] menemukan periode yang (1) sudah selesai menurut jadwal yang
 *   dipilih pengguna (Mingguan/Bulanan/Tahunan) dan (2) punya data nyata
 *   (kata tersimpan atau waktu pakai) dan (3) belum ditandai "sudah dilihat".
 * - Tanpa data → tanpa banner, tanpa kotak kosong.
 * - Arsip hanya berisi periode nyata yang punya data ([archive]).
 *
 * Penjadwalan ada di [Schedule] — murni Kotlin (Calendar, tanpa Android) sehingga
 * diuji di JVM lewat `RecapManagerTest`.
 */
object RecapManager {

    enum class Freq { OFF, WEEKLY, MONTHLY, YEARLY }

    data class RecapPeriod(
        val type: Freq,
        val key: String,        // unik & stabil, mis. "Y:2026", "M:2026-12", "W:2026-12-15"
        val title: String,      // "Recap 2026", "Recap Desember 2026", "Recap 15–21 Des"
        val startMs: Long,
        val endMs: Long
    )

    data class SeriesShare(
        val seriesId: String,
        val title: String,
        val chapters: Int,
        val words: Int,
        val percent: Double
    )

    data class RecapData(
        val period: RecapPeriod,
        val totalSeconds: Long,
        val totalWords: Int,
        val chaptersTouched: Int,
        val daysActive: Int,
        val bestDayDate: String?,
        val bestDayWords: Int,
        val topSeries: List<SeriesShare>,
        val languages: LanguageEngine.Analysis?,
        val dialogRatio: Float,
        val narrativeRatio: Float,
        val monologRatio: Float
    ) {
        val hoursLabel: String
            get() {
                val h = totalSeconds / 3600
                val m = (totalSeconds % 3600) / 60
                return "$h jam $m menit"
            }
    }

    // ---------------------------------------------------------------- preferensi

    /**
     * Codec persistensi jadwal Recap (murni Kotlin — diuji JVM): string tersimpan
     * di `SharedPreferences` ↔ [Freq]. Nilai tidak dikenal/rusak → kembali ke
     * default YEARLY, bukan crash/index lama.
     */
    object FreqCodec {
        fun serialize(freq: Freq): String = freq.name
        fun parse(raw: String?): Freq =
            runCatching { Freq.valueOf(raw ?: "") }.getOrDefault(Freq.YEARLY)
    }

    private const val PREFS = "novera_stats"
    private const val KEY_FREQ = "recap_frequency"
    private const val KEY_SEEN = "recap_seen"
    private const val KEY_FOCUS = "lang_focus"

    private var appContext: Context? = null
    private var prefsRef: android.content.SharedPreferences? = null

    /** Ikat prefs sekali (idempoten — aman dipanggil ulang dari App maupun Activity). */
    fun bind(context: Context) {
        val app = context.applicationContext ?: context
        if (appContext === app && prefsRef != null) return
        appContext = app
        prefsRef = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    /** Prefs aktif atau null bila [bind] belum pernah dipanggil dengan konteks apa pun. */
    private fun prefsOrNull(): android.content.SharedPreferences? = prefsRef

    fun frequency(): Freq {
        val p = prefsOrNull() ?: return Freq.YEARLY
        return FreqCodec.parse(p.getString(KEY_FREQ, FreqCodec.serialize(Freq.YEARLY)))
    }

    fun saveFrequency(freq: Freq) {
        val p = prefsOrNull() ?: return
        p.edit().putString(KEY_FREQ, FreqCodec.serialize(freq)).apply()
    }

    /** "Fokus Bahasa Naskah": set kode bahasa kosong = Deteksi Otomatis. */
    fun focusLanguages(): Set<String> {
        val p = prefsOrNull() ?: return emptySet()
        return p.getString(KEY_FOCUS, "")?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    }

    fun saveFocusLanguages(codes: Set<String>) {
        val p = prefsOrNull() ?: return
        p.edit().putString(KEY_FOCUS, codes.joinToString(",")).apply()
    }

    // ---------------------------------------------------------------- jadwal (pure)

    private fun now(): Long = System.currentTimeMillis()

    /** Periode yang SUDAH SELESAI menurut jenisnya, terbaru dulu. */
    object Schedule {

        private const val MONTHS = "Januari|Februari|Maret|April|Mei|Juni|Juli|Agustus|September|Oktober|November|Desember"

        private fun c(ms: Long): Calendar = (Calendar.getInstance().apply { timeInMillis = ms })

        private fun startOfDay(cal: Calendar): Calendar = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }

        private fun fmtShort(ms: Long): String =
            SimpleDateFormat("d MMM", Locale("in", "ID")).format(Date(ms))

        private fun fmtDay(ms: Long): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(ms))

        /** Mingguan: Senin–Minggu; siap setelah pergantian minggu (Senin pagi). Maks [max] pekan terakhir. */
        fun weeklyPeriods(nowMs: Long, max: Int = 8): List<RecapPeriod> {
            val out = ArrayList<RecapPeriod>()
            val thisMonday = startOfDay(c(nowMs)).apply {
                val dow = (get(Calendar.DAY_OF_WEEK) + 5) % 7   // Senin=0 .. Minggu=6
                add(Calendar.DAY_OF_YEAR, -dow)
            }
            var end = (thisMonday.clone() as Calendar).apply { add(Calendar.MILLISECOND, -1) }
            var start = (thisMonday.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }
            repeat(max) {
                if (end.timeInMillis > nowMs) return@repeat
                val title = "Recap ${fmtShort(start.timeInMillis)}–${fmtShort(end.timeInMillis)}"
                out.add(RecapPeriod(Freq.WEEKLY, "W:${fmtDay(start.timeInMillis)}", title,
                    start.timeInMillis, end.timeInMillis))
                end = (start.clone() as Calendar).apply { add(Calendar.MILLISECOND, -1) }
                start = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }
            }
            return out
        }

        /** Bulanan: siap di awal bulan berikutnya untuk bulan sebelumnya. Maks [max] bulan terakhir. */
        fun monthlyPeriods(nowMs: Long, max: Int = 12): List<RecapPeriod> {
            val out = ArrayList<RecapPeriod>()
            val firstOfThisMonth = startOfDay(c(nowMs)).apply { set(Calendar.DAY_OF_MONTH, 1) }
            var end = (firstOfThisMonth.clone() as Calendar).apply { add(Calendar.MILLISECOND, -1) }
            var start = (firstOfThisMonth.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
            repeat(max) {
                if (end.timeInMillis > nowMs) return@repeat
                val y = start.get(Calendar.YEAR)
                val m = start.get(Calendar.MONTH)
                val monthName = MONTHS.split("|")[m]
                val key = String.format(Locale.ROOT, "M:%04d-%02d", y, m + 1)
                out.add(RecapPeriod(Freq.MONTHLY, key, "Recap $monthName $y",
                    start.timeInMillis, end.timeInMillis))
                end = (start.clone() as Calendar).apply { add(Calendar.MILLISECOND, -1) }
                start = (start.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
            }
            return out
        }

        /**
         * Tahunan (v0.9.34): `Recap <Y>` hanya siap SETELAH tahunnya tuntas —
         * hari ini >= 1 Januari Y+1. Aturan "pra-tayang 26 Des" versi 0.9.33
         * DIHAPUS karena membuat banner `Recap 2026-mu sudah siap` muncul
         * prematur padahal tahun 2026 belum berakhir.
         */
        fun yearlyPeriods(nowMs: Long, max: Int = 5): List<RecapPeriod> {
            val out = ArrayList<RecapPeriod>()
            val year = c(nowMs).get(Calendar.YEAR)
            // Hanya tahun yang SUDAH lewat penuh (y < tahun berjalan): periode
            // resminya 1 Jan–31 Des 23:59:59, siap sejak 1 Jan tahun berikutnya.
            for (i in 1..max) {
                val y = year - i
                val start = startOfDay(c(nowMs)).apply { set(y, Calendar.JANUARY, 1) }
                val end = startOfDay(c(nowMs)).apply {
                    set(y, Calendar.DECEMBER, 31)
                    set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 0)
                }
                if (end.timeInMillis > nowMs) continue   // tahun berjalan belum selesai
                out.add(RecapPeriod(Freq.YEARLY, "Y:$y", "Recap $y", start.timeInMillis, end.timeInMillis))
            }
            return out
        }

        /** Periode terbaru yang siap untuk satu frekuensi. */
        fun periodFor(freq: Freq, nowMs: Long): RecapPeriod? = when (freq) {
            Freq.OFF -> null
            Freq.WEEKLY -> weeklyPeriods(nowMs).firstOrNull()
            Freq.MONTHLY -> monthlyPeriods(nowMs).firstOrNull()
            Freq.YEARLY -> yearlyPeriods(nowMs).firstOrNull()
        }

        /** Arsip: semua periode siap (terbaru dulu) untuk satu frekuensi. */
        fun archivePeriods(freq: Freq, nowMs: Long): List<RecapPeriod> = when (freq) {
            Freq.OFF -> emptyList()
            Freq.WEEKLY -> weeklyPeriods(nowMs)
            Freq.MONTHLY -> monthlyPeriods(nowMs)
            Freq.YEARLY -> yearlyPeriods(nowMs)
        }
    }

    // ---------------------------------------------------------------- kesiapan

    private fun seenSet(): Set<String> {
        val p = prefsOrNull() ?: return emptySet()
        return p.getString(KEY_SEEN, "")?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    }

    fun isSeen(period: RecapPeriod): Boolean = period.key in seenSet()

    fun markSeen(period: RecapPeriod) {
        val p = prefsOrNull() ?: return
        val s = seenSet() + period.key
        p.edit().putString(KEY_SEEN, s.joinToString(",")).apply()
    }

    /** Periode punya data nyata (kata tersimpan ATAU waktu pakai) — tanpa ini recap tidak ada. */
    fun hasData(period: RecapPeriod): Boolean {
        val from = StatsHistoryStore.dateKey(period.startMs)
        val to = StatsHistoryStore.dateKey(period.endMs)
        if (StatsHistoryStore.wordsBetween(from, to) != 0) return true
        if (StatsHistoryStore.activeDaysBetween(from, to) > 0) return true
        if (UsageTracker.secondsBetween(from, to) > 0) return true
        return false
    }

    /**
     * Recap siap ditampilkan sebagai banner: mengikuti frekuensi terpilih, periode
     * terbaru yang selesai, punya data nyata, dan belum dilihat.
     */
    fun readyRecap(nowMs: Long = now()): RecapPeriod? {
        val freq = frequency()
        if (freq == Freq.OFF) return null
        return Schedule.periodFor(freq, nowMs)?.takeIf { hasData(it) && !isSeen(it) }
    }

    /** Arsip periode nyata yang punya data (untuk menu ⚙️ di Statistik). */
    fun archive(nowMs: Long = now()): List<RecapPeriod> =
        Schedule.archivePeriods(frequency(), nowMs).filter { hasData(it) }

    // ---------------------------------------------------------------- data

    private fun parseUpdatedEpoch(text: String): Long = runCatching {
        SimpleDateFormat("d MMM yyyy", Locale("in", "ID")).parse(text)?.time ?: 0L
    }.getOrDefault(0L)

    /** Hitung ringkasan recap dari data nyata (snapshot harian + waktu pakai + NovelStore). */
    fun build(period: RecapPeriod): RecapData? {
        if (!hasData(period)) return null
        val from = StatsHistoryStore.dateKey(period.startMs)
        val to = StatsHistoryStore.dateKey(period.endMs)

        val days = StatsHistoryStore.days().filter { it.date >= from && it.date <= to }
        val totalWords = days.sumOf { it.deltaWords }
        val daysActive = days.count { it.deltaWords > 0 }
        val best = days.filter { it.deltaWords > 0 }.maxByOrNull { it.deltaWords }
        val chapterIds = days.flatMap { it.chapterIds }.toSet()
        val totalSeconds = UsageTracker.secondsBetween(from, to)

        // Series andalan: bab yang disentuh pada periode ini, dikelompokkan per Series (data nyata).
        val bySeries = LinkedHashMap<String, Pair<String, Int>>()  // seriesId -> (title, words)
        val counts = LinkedHashMap<String, Int>()
        for (cid in chapterIds) {
            val ch = NovelStore.chapters.find { it.id == cid } ?: continue
            val seriesId = NovelStore.volumes.find { it.id == ch.volId }?.seriesId ?: continue
            if (ch.words <= 0) continue
            counts[seriesId] = (counts[seriesId] ?: 0) + 1
            val words = (bySeries[seriesId]?.second ?: 0) + ch.words
            val title = NovelStore.series.find { it.id == seriesId }?.title ?: "Tanpa judul"
            bySeries[seriesId] = title to words
        }
        val totalSeriesWords = bySeries.values.sumOf { it.second }
        val topSeries = bySeries.entries
            .sortedWith(compareByDescending<Map.Entry<String, Pair<String, Int>>> { it.value.second }
                .thenBy { it.value.first })
            .take(3)
            .map { e ->
                SeriesShare(
                    seriesId = e.key,
                    title = e.value.first,
                    chapters = counts[e.key] ?: 0,
                    words = e.value.second,
                    percent = if (totalSeriesWords > 0) round1(e.value.second * 100.0 / totalSeriesWords) else 0.0
                )
            }

        // Bahasa & gaya menulis periode ini: naskah bab yang terakhir diubah dalam periode.
        val corpus = StringBuilder()
        for (ch in NovelStore.chapters) {
            val ts = parseUpdatedEpoch(ch.updated)
            if (ts in period.startMs..period.endMs && ch.content.isNotBlank()) {
                corpus.append(ch.content).append('\n')
            }
        }
        val langs = if (corpus.isNotBlank())
            LanguageEngine.analyze(corpus.toString(), LanguageEngine.Options(RecapManager.focusLanguages()))
        else null

        var dialog = 0; var narrative = 0; var monolog = 0
        langs?.languages?.forEach { s ->
            dialog += s.contexts[LanguageEngine.Context.DIALOG] ?: 0
            narrative += s.contexts[LanguageEngine.Context.NARRATIVE] ?: 0
            monolog += s.contexts[LanguageEngine.Context.MONOLOG] ?: 0
        }
        val ctxTotal = (dialog + narrative + monolog).coerceAtLeast(1)

        return RecapData(
            period = period,
            totalSeconds = totalSeconds,
            totalWords = totalWords,
            chaptersTouched = chapterIds.size,
            daysActive = daysActive,
            bestDayDate = best?.date,
            bestDayWords = best?.deltaWords ?: 0,
            topSeries = topSeries,
            languages = langs,
            dialogRatio = dialog.toFloat() / ctxTotal,
            narrativeRatio = narrative.toFloat() / ctxTotal,
            monologRatio = monolog.toFloat() / ctxTotal
        )
    }

    private fun round1(v: Double) = (v * 10.0).toInt() / 10.0
}
