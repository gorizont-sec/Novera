package com.novera.app.util

import android.content.Context
import android.content.SharedPreferences

/**
 * GreetingPrefs (v0.9.38) — status untuk sapaan otomatis:
 * - kunci ucapan yang SUDAH dikirim (tiap perayaan/tahun hanya sekali);
 * - waktu terakhir aplikasi dibuka (untuk notifikasi kerinduan);
 * - waktu notifikasi kerinduan terakhir (jarak minimal 3 hari antar sapaan).
 */
object GreetingPrefs {
    private const val PREFS = "novera_greetings"
    private const val KEY_SENT = "sent_keys"
    private const val KEY_LAST_OPEN = "last_open_ms"
    private const val KEY_INSTALLED = "installed_ms"
    private const val KEY_LAST_NUDGE = "last_nudge_ms"

    @Volatile private var prefs: SharedPreferences? = null
    private fun sp(ctx: Context) = prefs ?: ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }

    fun isSent(ctx: Context, key: String): Boolean = sp(ctx).getStringSet(KEY_SENT, emptySet())!!.contains(key)
    fun markSent(ctx: Context, key: String) {
        val p = sp(ctx)
        val set = (p.getStringSet(KEY_SENT, emptySet()) ?: emptySet()).toMutableSet()
        set.add(key)
        // Simpan maksimal 200 kunci terakhir (buah lama tidak dibutuhkan setelah setahun).
        p.edit().putStringSet(KEY_SENT, set.toList().takeLast(200).toSet()).apply()
    }

    /** Catat aplikasi dibuka (dipanggil tiap activity start; murah). */
    fun noteAppOpen(ctx: Context, nowMs: Long = System.currentTimeMillis()) {
        val p = sp(ctx)
        val e = p.edit().putLong(KEY_LAST_OPEN, nowMs)
        if (p.getLong(KEY_INSTALLED, 0L) == 0L) e.putLong(KEY_INSTALLED, nowMs)
        e.apply()
    }

    /** Hari sejak terakhir dibuka (0 bila belum pernah dicatat). */
    fun daysSinceOpen(ctx: Context, nowMs: Long = System.currentTimeMillis()): Long {
        val last = sp(ctx).getLong(KEY_LAST_OPEN, sp(ctx).getLong(KEY_INSTALLED, nowMs))
        return ((nowMs - last) / 86_400_000L).coerceAtLeast(0L)
    }

    /** v0.9.39: epoch ms terakhir dibuka (untuk kunci dedupe `miss_you:<bucket>:<hari>`). */
    fun lastOpenMs(ctx: Context): Long = sp(ctx).getLong(KEY_LAST_OPEN, sp(ctx).getLong(KEY_INSTALLED, 0L))

    fun canNudge(ctx: Context, nowMs: Long = System.currentTimeMillis(), minGapMs: Long = 3L * 86_400_000L): Boolean =
        nowMs - sp(ctx).getLong(KEY_LAST_NUDGE, 0L) >= minGapMs

    fun markNudged(ctx: Context, nowMs: Long = System.currentTimeMillis()) {
        sp(ctx).edit().putLong(KEY_LAST_NUDGE, nowMs).apply()
    }
}
