package com.novera.app.util

import android.content.Context

/**
 * AppOptions (v0.9.22) — preferensi pengaturan yang benar-benar dipakai layar lain.
 *
 * Disimpan di SharedPreferences `novera_options` (bukan DataStore) supaya layar UI
 * cukup memakai util ini tanpa mengimpor repository/DataStore — pola yang sama
 * dengan [LibraryFolder]. Semua baca/tulis dibungkus `runCatching` agar nilai
 * rusak atau penyimpanan penuh tidak pernah membuat aplikasi berhenti.
 */
object AppOptions {

    private const val PREFS = "novera_options"
    private const val KEY_MOTION = "reduce_motion"
    private const val KEY_MODE = "default_count_mode"

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** true bila pengguna mematikan efek gerak dari Pengaturan → Opsi. */
    fun reduceMotion(ctx: Context): Boolean = runCatching {
        prefs(ctx).getBoolean(KEY_MOTION, false)
    }.getOrDefault(false)

    fun setReduceMotion(ctx: Context, on: Boolean) {
        runCatching { prefs(ctx).edit().putBoolean(KEY_MOTION, on).apply() }
    }

    /** Mode hitung kata awal untuk layar Statistik & Kata. */
    fun defaultMode(ctx: Context): WordCountEngine.Mode = runCatching {
        val raw = prefs(ctx).getString(KEY_MODE, WordCountEngine.Mode.WORDS.name)
        WordCountEngine.Mode.valueOf(raw ?: WordCountEngine.Mode.WORDS.name)
    }.getOrDefault(WordCountEngine.Mode.WORDS)

    fun setDefaultMode(ctx: Context, mode: WordCountEngine.Mode) {
        runCatching { prefs(ctx).edit().putString(KEY_MODE, mode.name).apply() }
    }
}
