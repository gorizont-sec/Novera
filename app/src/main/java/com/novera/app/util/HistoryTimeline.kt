package com.novera.app.util

import com.novera.app.data.HistoryItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Pengelompokan Riwayat (v0.9.23) — murni Kotlin, tanpa Android, supaya bisa diuji di JVM.
 *
 * Kelompok memakai awal hari (bukan selisih 24 jam), jadi perubahan pukul 23.50 kemarin
 * tetap masuk "Kemarin" saat aplikasi dibuka pagi ini.
 */
object HistoryTimeline {

    enum class Bucket(val label: String) {
        TODAY("Hari ini"),
        YESTERDAY("Kemarin"),
        THIS_WEEK("Minggu ini"),
        EARLIER("Lebih lama")
    }

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    /** Awal hari (00.00 waktu perangkat) dari sebuah timestamp. */
    fun startOfDay(ts: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = ts
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun bucket(ts: Long, now: Long): Bucket {
        val day = startOfDay(ts)
        val today = startOfDay(now)
        return when {
            day >= today -> Bucket.TODAY
            day >= today - DAY_MS -> Bucket.YESTERDAY
            day >= today - 6 * DAY_MS -> Bucket.THIS_WEEK
            else -> Bucket.EARLIER
        }
    }

    /** Baris dikelompokkan berurutan: Hari ini, Kemarin, Minggu ini, Lebih lama. */
    fun group(items: List<HistoryItem>, now: Long): List<Pair<Bucket, List<HistoryItem>>> {
        val sorted = items.sortedByDescending { it.updatedAt }
        return Bucket.values().mapNotNull { b ->
            val slice = sorted.filter { bucket(it.updatedAt, now) == b }
            if (slice.isEmpty()) null else b to slice
        }
    }

    /** "14:05" untuk hari ini, "3 Des" untuk hari lain. */
    fun timeLabel(ts: Long, now: Long): String {
        val pattern = if (bucket(ts, now) == Bucket.TODAY) "HH:mm" else "d MMM"
        return SimpleDateFormat(pattern, Locale("in", "ID")).format(Date(ts))
    }
}
