package com.novera.app.util

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.app.Application
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * UsageTracker (v0.9.33) — pelacak WAKTU PAKAI NYATA Novera.
 *
 * Cara kerja:
 * - `NoveraApp` mendaftarkan [UsageTracker] sebagai `Application.ActivityLifecycleCallbacks`.
 *   Detik dihitung hanya ketika ADA activity yang resumed (aplikasi benar-benar di depan).
 * - Layar mati / aplikasi ke background → jeda otomatis (broadcast SCREEN_OFF/ON +
 *   hitungan jumlah activity resumed).
 * - [activeSeriesId] diisi `EditorActivity` selama pengguna menulis di bab sebuah Series,
 *   jadi durasi per Series adalah durasi menulis yang nyata, bukan perkiraan.
 * - Persistensi inkremental: tiap ±30 detik span aktif ditulis ke disk (atomic), jadi
 *   force-stop tidak membuang waktu yang sudah berjalan.
 *
 * Logika inti ada di [UsageLog] — murni Kotlin (file + clock injeksi) sehingga bisa
 * diuji di JVM lewat `UsageLogTest`-style kasus di `StatsHistoryStoreTest`/`RecapManagerTest`.
 */
object UsageTracker : Application.ActivityLifecycleCallbacks {

    private lateinit var log: UsageLog
    private var resumedCount = 0
    private var screenOn = true
    private var registered = false

    /** Series yang sedang dibuka di Editor (diisi EditorActivity, dikosongkan saat tutup). */
    @Volatile
    var activeSeriesId: String? = null
        set(value) {
            field = value
            if (::log.isInitialized) log.activeSeriesId = value
        }

    /** Panggil sekali dari `NoveraApp.onCreate`. */
    fun bind(context: Context) {
        val app = context.applicationContext as Application
        log = UsageLog(File(app.filesDir, "stats"), clock = { System.currentTimeMillis() })
        if (!registered) {
            registered = true
            app.registerActivityLifecycleCallbacks(this)
            runCatching {
                app.registerReceiver(screenReceiver, IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                })
            }
        }
    }

    private val screenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> { screenOn = false; log.pause(System.currentTimeMillis()) }
                Intent.ACTION_SCREEN_ON -> { screenOn = true; maybeResume() }
            }
        }
    }

    private fun maybeResume() {
        if (::log.isInitialized && resumedCount > 0 && screenOn) log.resume(System.currentTimeMillis())
    }

    // ------------------------------------------------- ActivityLifecycleCallbacks

    override fun onActivityResumed(activity: android.app.Activity) {
        resumedCount++
        maybeResume()
    }

    override fun onActivityPaused(activity: android.app.Activity) {
        resumedCount = (resumedCount - 1).coerceAtLeast(0)
        if (resumedCount == 0 && ::log.isInitialized) log.pause(System.currentTimeMillis())
    }

    override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
    override fun onActivityStarted(activity: android.app.Activity) {}
    override fun onActivityStopped(activity: android.app.Activity) {}
    override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
    override fun onActivityDestroyed(activity: android.app.Activity) {}

    // ---------------------------------------------------------------- bacaan

    /** Detik aktif hari ini. */
    fun secondsToday(): Long = if (::log.isInitialized) log.secondsToday() else 0L

    /** Detik aktif pada tanggal YYYY-MM-DD. */
    fun secondsOn(date: String): Long = if (::log.isInitialized) log.secondsOn(date) else 0L

    /** Detik aktif dalam rentang tanggal inklusif. */
    fun secondsBetween(fromDate: String, toDate: String): Long =
        if (::log.isInitialized) log.secondsBetween(fromDate, toDate) else 0L

    /** Detik aktif satu bulan YYYY-MM. */
    fun secondsOfMonth(monthKey: String): Long =
        if (::log.isInitialized) log.secondsOfMonth(monthKey) else 0L

    /** Detik aktif satu tahun YYYY. */
    fun secondsOfYear(year: String): Long =
        if (::log.isInitialized) log.secondsOfYear(year) else 0L

    /** Total seluruh detik yang tercatat. */
    fun totalSeconds(): Long = if (::log.isInitialized) log.totalSeconds() else 0L

    /** Durasi per Series (id → detik) dalam rentang tanggal inklusif. */
    fun seriesSecondsBetween(fromDate: String, toDate: String): Map<String, Long> =
        if (::log.isInitialized) log.seriesSecondsBetween(fromDate, toDate) else emptyMap()

    /** Tanggal hari ini (YYYY-MM-DD) menurut zona perangkat. */
    fun todayKey(): String = UsageLog.dateKey(System.currentTimeMillis())
}

/**
 * Logika inti pelacak waktu — murni Kotlin, tanpa Android, clock bisa dipalsukan di tes.
 */
class UsageLog(
    dir: File,
    private val clock: () -> Long,
    /** Interval simpan inkremental (ms) — default 30 detik. */
    private val heartbeatMs: Long = 30_000L
) {

    internal var activeSeriesId: String? = null

    data class DayUsage(val date: String, val seconds: Long, val perSeries: Map<String, Long>)

    private val file: File = File(dir.apply { if (!dir.exists()) dir.mkdirs() }, "usage_history.txt")
    private val byDay = LinkedHashMap<String, DayUsage>()
    private var spanStart: Long? = null

    init { load() }

    fun resume(now: Long = clock()) {
        if (spanStart == null) spanStart = now
    }

    fun pause(now: Long = clock()) {
        val start = spanStart ?: return
        spanStart = null
        addSpan(start, now)
    }

    /** Simpan inkremental span yang sedang berjalan (dipanggil periodik). */
    fun tick(now: Long = clock()) {
        val start = spanStart ?: return
        val elapsed = now - start
        if (elapsed < heartbeatMs) return
        spanStart = now
        addSpan(start, now)
    }

    /** Tambah selisih [fromMs]..[toMs] (dibulatkan ke detik, minim 0) ke hari span mulai. */
    private fun addSpan(fromMs: Long, toMs: Long) {
        val secs = ((toMs - fromMs).coerceAtLeast(0L)) / 1000L
        if (secs <= 0) return
        val date = dateKey(fromMs)
        val old = byDay[date] ?: DayUsage(date, 0L, emptyMap())
        val sid = activeSeriesId
        val perSeries = if (sid.isNullOrBlank()) old.perSeries
        else old.perSeries.toMutableMap().also { it[sid] = (it[sid] ?: 0L) + secs }
        byDay[date] = old.copy(seconds = old.seconds + secs, perSeries = perSeries)
        persist()
    }

    // ---------------------------------------------------------------- bacaan

    fun secondsToday(): Long = secondsOn(dateKey(clock()))
    fun secondsOn(date: String): Long = byDay[date]?.seconds ?: 0L

    fun secondsBetween(fromDate: String, toDate: String): Long =
        byDay.values.filter { it.date >= fromDate && it.date <= toDate }.sumOf { it.seconds }

    fun secondsOfMonth(monthKey: String): Long =
        byDay.values.filter { it.date.startsWith(monthKey) }.sumOf { it.seconds }

    fun secondsOfYear(year: String): Long =
        byDay.values.filter { it.date.startsWith(year) }.sumOf { it.seconds }

    fun totalSeconds(): Long = byDay.values.sumOf { it.seconds }

    fun seriesSecondsBetween(fromDate: String, toDate: String): Map<String, Long> {
        val out = HashMap<String, Long>()
        byDay.values.filter { it.date >= fromDate && it.date <= toDate }.forEach { d ->
            d.perSeries.forEach { (sid, secs) -> out[sid] = (out[sid] ?: 0L) + secs }
        }
        return out
    }

    fun allDays(): List<DayUsage> = byDay.values.sortedBy { it.date }

    companion object {
        /** Kunci tanggal lokal YYYY-MM-DD — sama formatnya dengan StatsHistoryStore. */
        fun dateKey(epochMs: Long): String {
            val c = Calendar.getInstance()
            c.timeInMillis = epochMs
            return String.format(
                Locale.ROOT, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)
            )
        }
    }

    // ------------------------------------------------------------- persistensi

    private fun load() {
        if (!file.exists()) return
        // Format baris: t<TAB>date<TAB>totalSeconds<TAB>seriesId:secs(\u0001...)*
        runCatching {
            file.readLines().forEach { line ->
                val t = line.split('\t')
                if (t.size >= 4 && t[0] == "t") {
                    val per = t[3].split('\u0001').filter { it.isNotBlank() }.mapNotNull {
                        val p = it.split(':')
                        if (p.size == 2) p[0] to (p[1].toLongOrNull() ?: 0L) else null
                    }.toMap()
                    byDay[t[1]] = DayUsage(t[1], t[2].toLongOrNull() ?: per.values.sum(), per)
                }
            }
        }
    }

    private fun persist() {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.bufferedWriter().use { w ->
                byDay.values.sortedBy { it.date }.forEach { d ->
                    w.write("t\t${d.date}\t${d.seconds}\t${d.perSeries.entries.joinToString("\u0001") { "${it.key}:${it.value}" }}\n")
                }
            }
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) tmp.copyTo(file, overwrite = true)
        }
    }
}
