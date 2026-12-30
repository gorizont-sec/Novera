package com.novera.app.util

import android.content.Context
import android.content.SharedPreferences

/**
 * ProfilePrefs (v0.9.37) — nama tampilan pengguna yang BENAR-BENAR tersimpan.
 *
 * Sebelumnya "Edit profil" hanya menampilkan toast "Profil diperbarui" tanpa menyimpan
 * apa pun. Nama dibaca `NovelStore.user` (Beranda, sidebar, Pengaturan, Profil) sehingga
 * satu perubahan langsung terlihat di mana-mana setelah layar digambar ulang.
 */
object ProfilePrefs {
    private const val PREFS = "novera_profile"
    private const val KEY_NAME = "display_name"

    @Volatile
    private var prefs: SharedPreferences? = null

    private fun sp(context: Context): SharedPreferences =
        prefs ?: context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }

    fun displayName(context: Context?): String? =
        context?.let { sp(it).getString(KEY_NAME, null)?.trim()?.takeIf { n -> n.isNotEmpty() } }

    fun setDisplayName(context: Context, name: String) {
        sp(context).edit().putString(KEY_NAME, name.trim()).apply()
    }
}
