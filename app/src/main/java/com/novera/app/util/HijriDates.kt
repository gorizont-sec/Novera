package com.novera.app.util

import android.os.Build
import java.time.LocalDate
import java.time.ZoneId
import java.time.chrono.HijrahChronology
import java.time.temporal.ChronoField
import java.util.Calendar
import java.util.Date

/**
 * HijriDates (v0.9.38) — konversi kalender REAL-TIME memakai kalender bawaan Android.
 *
 * - API 26+: `java.time.chrono.HijrahChronology.INSTANCE` = tabel **Umm al-Qura** —
 *   acuan resmi penanggalan Hijriah di Indonesia/Arab Saudi; berubah otomatis tiap hari.
 * - API 24–25: `android.icu.util.IslamicCalendar` (perkiraan astronomis; bisa beda 1 hari
 *   dari Umm al-Qura — didokumentasikan jujur, bukan kesalahan).
 * - Tahun Baru Imlek: `android.icu.util.ChineseCalendar` (kalender lunasi bawaan).
 *
 * Tidak ada tabel tanggal hard-code: kalau pemerintah menetapkan pergeseran 1 hari,
 * aplikasi cukup memakai tanggal perangkat saat itu (penanggalan mengikuti sistem).
 */
object HijriDates {

    /** Tanggal Hijriah untuk [date] (zona perangkat); null bila kalender tak tersedia. */
    fun from(date: LocalDate): HijriDate? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val h = HijrahChronology.INSTANCE.date(date)
            HijriDate(
                year = h.get(ChronoField.YEAR_OF_ERA),
                month = h.get(ChronoField.MONTH_OF_YEAR),
                day = h.get(ChronoField.DAY_OF_MONTH)
            )
        } else {
            val cal = android.icu.util.IslamicCalendar(atNoon(date))
            HijriDate(
                year = cal.get(android.icu.util.IslamicCalendar.YEAR),
                month = cal.get(android.icu.util.IslamicCalendar.MONTH) + 1,   // ICU: MUHARRAM = 0
                day = cal.get(android.icu.util.IslamicCalendar.DAY_OF_MONTH)
            )
        }
    }.getOrNull()

    /** Tanggal Hijriah hari ini. */
    fun today(zone: ZoneId = ZoneId.systemDefault()): HijriDate? =
        from(LocalDate.now(zone))

    /** Apakah [date] adalah tanggal 1 bulan pertama tahun baru Imlek (bukan bulan kabisat). */
    fun isChineseNewYear(date: LocalDate): Boolean = runCatching {
        val cc = android.icu.util.ChineseCalendar(atNoon(date))
        cc.get(android.icu.util.ChineseCalendar.MONTH) == 0 &&
            cc.get(android.icu.util.ChineseCalendar.DAY_OF_MONTH) == 1 &&
            cc.get(android.icu.util.ChineseCalendar.IS_LEAP_MONTH) == 0
    }.getOrDefault(false)

    /** Tengah hari menghindari pergeseran zona waktu saat konversi kalender. */
    private fun atNoon(date: LocalDate): Date {
        val cal = Calendar.getInstance()
        cal.set(date.year, date.monthValue - 1, date.dayOfMonth, 12, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.time
    }
}
