package com.novera.app.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Jam tenang (default 22:00–06:00). Murni, bisa diuji. */
data class QuietHours(val enabled: Boolean, val startHour: Int, val endHour: Int) {
    fun isQuiet(hour: Int): Boolean {
        if (!enabled) return false
        return if (startHour == endHour) false
        else if (startHour < endHour) hour in startHour until endHour
        else hour >= startHour || hour < endHour
    }

    companion object {
        val DEFAULT = QuietHours(true, 22, 6)
        fun isQuiet(enabled: Boolean, start: Int, end: Int, hour: Int) =
            QuietHours(enabled, start, end).isQuiet(hour)
    }
}

/**
 * AlarmPlanner (v0.9.39) — MURNI: menghitung waktu alarm berikutnya untuk lapis
 * AlarmManager. Tidak menyentuh Android sehingga bisa diuji dengan zona & kalender
 * yang disuntik. Tidak perlu izin exact alarm: pemanggil memakai
 * `setAndAllowWhileIdle` (jendela ±15 menit cukup untuk sapaan).
 *
 * Kandidat per hari (zona [zone]), diambil yang paling dekat SETELAH [nowMs]:
 * - 1 Januari 00:00 — Tahun Baru (pengecualian jam tenang).
 * - Ramadan (bulan 9 Hijriah): 07:00 (sahur/pagi) dan 17:30 (berbuka).
 * - Idul Fitri (10/1–2), Idul Adha (12/10), hari besar lain: 07:00.
 * - Hari biasa: 09:00 — pengingat kerinduan / tips pada jam wajar.
 */
object AlarmPlanner {
    const val NEW_YEAR_HOUR = 0
    const val HOLIDAY_HOUR = 7
    const val RAMADAN_MORNING_HOUR = 7
    const val RAMADAN_BUKA_HOUR = 17
    const val RAMADAN_BUKA_MINUTE = 30
    const val DAILY_REMINDER_HOUR = 9
    const val LOOKAHEAD_DAYS = 3

    fun nextTrigger(
        nowMs: Long,
        zone: ZoneId,
        hijriFor: (LocalDate) -> HijriDate?,
        quiet: QuietHours = QuietHours.DEFAULT
    ): Long {
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        var best: Long = Long.MAX_VALUE
        for (d in 0 until LOOKAHEAD_DAYS) {
            val date = now.toLocalDate().plusDays(d.toLong())
            val h = hijriFor(date)
            val candidates = mutableListOf<ZonedDateTime>()
            if (date.monthValue == 1 && date.dayOfMonth == 1) {
                candidates += date.atTime(NEW_YEAR_HOUR, 0).atZone(zone)          // dikecualikan dari jam tenang
            }
            if (h != null) {
                if (h.month == 9) {
                    candidates += date.atTime(RAMADAN_MORNING_HOUR, 0).atZone(zone)
                    candidates += date.atTime(RAMADAN_BUKA_HOUR, RAMADAN_BUKA_MINUTE).atZone(zone)
                }
                val isEid = (h.month == 10 && h.day in 1..2) || (h.month == 12 && h.day == 10)
                val isBigDay = isEid ||
                    (h.month == 1 && h.day == 1) || (h.month == 3 && h.day == 12) || (h.month == 7 && h.day == 27)
                if (isBigDay) candidates += date.atTime(HOLIDAY_HOUR, 0).atZone(zone)
            }
            // Hari besar Masehi lain (Natal, Kemerdekaan, dst.) — 07:00.
            if (isBigGregorian(date)) candidates += date.atTime(HOLIDAY_HOUR, 0).atZone(zone)
            // Pengingat harian jam wajar — hanya bila hari itu tidak ada momen khusus.
            if (candidates.isEmpty()) candidates += date.atTime(DAILY_REMINDER_HOUR, 0).atZone(zone)
            for (c in candidates) {
                val ms = c.toInstant().toEpochMilli()
                if (ms <= nowMs) continue
                // Jam tenang: lewati kecuali Tahun Baru 00:00.
                val isNewYearMidnight = date.monthValue == 1 && date.dayOfMonth == 1 && c.hour == NEW_YEAR_HOUR
                if (quiet.isQuiet(c.hour) && !isNewYearMidnight) continue
                if (ms < best) best = ms
            }
        }
        return if (best == Long.MAX_VALUE) nowMs + 6L * 3600_000L else best
    }

    private fun isBigGregorian(date: LocalDate): Boolean {
        val m = date.monthValue; val d = date.dayOfMonth
        return (m == 12 && d == 25) || (m == 8 && d == 17) || (m == 4 && d == 21) || (m == 11 && d == 10) || (m == 12 && d == 31)
    }
}
