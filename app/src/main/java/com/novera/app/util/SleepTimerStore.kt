package com.novera.app.util

import android.content.Context

/**
 * v0.9.17: keadaan sleep timer disimpan di luar UI.
 *
 * Dulu sleep timer hanya berjalan lewat `Handler` di proses UI: begitu aplikasi ke
 * latar (dan proses dihentikan sistem), hitungannya hilang dan musik/notifikasi tetap
 * berjalan. Sekarang:
 *
 * - Batas akhir disimpan sebagai **waktu dinding** (epoch ms) di SharedPreferences,
 *   sehingga hitungan tetap benar setelah proses mati, layar mati, atau perangkat tidur.
 * - Yang MENJALANKAN timer adalah `NoveraMediaService` (MediaSession/ExoPlayer), bukan
 *   layar. Saat waktunya habis, service sendiri yang menjeda pemutar; notifikasi media
 *   ikut berubah menjadi "dijeda" (bukan tetap berbunyi).
 * - UI hanya menampilkan sisa waktu dari batas akhir yang sama; menghitung ulang di UI
 *   tidak pernah menjadi sumber kebenaran.
 */
object SleepTimerStore {

    /** Broadcast internal: timer selesai dan pemutaran sudah dijeda service. */
    const val ACTION_TIMER_ENDED = "com.novera.app.action.SLEEP_TIMER_ENDED"
    const val EXTRA_STOP_SESSION = "stop_session"

    /** Custom command Media3 dari `MediaController` ke `NoveraMediaService`. */
    const val CMD_TIMER = "com.novera.app.command.SLEEP_TIMER"
    const val ARG_COMMAND = "command"
    const val ARG_DEADLINE = "deadline_wall_ms"
    const val ARG_STOP_SESSION = "stop_session"
    const val CMD_SCHEDULE = "schedule"
    const val CMD_CANCEL = "cancel"

    private const val PREFS = "novera_sleep_timer"
    private const val KEY_DEADLINE = "deadline_wall_ms"
    private const val KEY_TOTAL = "total_sec"
    private const val KEY_STOP = "stop_session"
    private const val KEY_PAUSED = "paused_remaining_ms"

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Simpan timer berjalan. `deadlineWallMs` = 0 berarti timer tidak berjalan. */
    fun save(ctx: Context, deadlineWallMs: Long, totalSec: Int, stopAndEnd: Boolean) {
        prefs(ctx).edit()
            .putLong(KEY_DEADLINE, deadlineWallMs)
            .putInt(KEY_TOTAL, totalSec)
            .putBoolean(KEY_STOP, stopAndEnd)
            .putLong(KEY_PAUSED, 0L)
            .apply()
    }

    /** Simpan timer yang dijeda: batas akhir kosong, sisa waktu tetap ada. */
    fun savePaused(ctx: Context, totalSec: Int, remainingMs: Long, stopAndEnd: Boolean) {
        prefs(ctx).edit()
            .putLong(KEY_DEADLINE, 0L)
            .putInt(KEY_TOTAL, totalSec)
            .putBoolean(KEY_STOP, stopAndEnd)
            .putLong(KEY_PAUSED, remainingMs.coerceAtLeast(0L))
            .apply()
    }

    fun clear(ctx: Context) {
        prefs(ctx).edit().clear().apply()
    }

    fun deadline(ctx: Context): Long = prefs(ctx).getLong(KEY_DEADLINE, 0L)
    fun totalSec(ctx: Context): Int = prefs(ctx).getInt(KEY_TOTAL, 0)
    fun stopAndEnd(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_STOP, false)
    fun pausedRemainingMs(ctx: Context): Long = prefs(ctx).getLong(KEY_PAUSED, 0L)
}

/** Matematika sleep timer murni (tanpa Android) supaya bisa diuji di JVM. */
object SleepTimerLogic {

    fun totalSec(minutes: Int): Int = minutes.coerceIn(1, 600) * 60

    fun deadlineMs(nowWallMs: Long, minutes: Int): Long = nowWallMs + totalSec(minutes) * 1000L

    fun remainingMs(nowWallMs: Long, deadlineWallMs: Long): Long =
        (deadlineWallMs - nowWallMs).coerceAtLeast(0L)

    /** Sisa detik dibulatkan ke atas: 61,2 dtk tampil 62 (tidak pernah 0 saat masih jalan). */
    fun remainingSec(nowWallMs: Long, deadlineWallMs: Long): Int {
        val ms = remainingMs(nowWallMs, deadlineWallMs)
        return ((ms + 999L) / 1000L).toInt()
    }

    /** Tambah menit dari titik yang lebih lambat antara sekarang dan batas akhir. */
    fun addMinutesMs(nowWallMs: Long, deadlineWallMs: Long, minutes: Int): Long =
        maxOf(nowWallMs, deadlineWallMs) + minutes * 60_000L

    /** Sisa waktu harus selalu di dalam rentang total. */
    fun clampRemainingSec(remainingSec: Int, totalSec: Int): Int =
        remainingSec.coerceIn(0, totalSec.coerceAtLeast(0))
}
