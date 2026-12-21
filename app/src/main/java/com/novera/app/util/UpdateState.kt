package com.novera.app.util

import android.content.Context

/**
 * Logika status pembaruan yang MURNI (tanpa import android.*) agar diuji di JVM.
 *
 * Alur v0.9.26: unduhan berjalan di [com.novera.app.service.UpdateDownloadService],
 * jadi unduhan tetap hidup walau aplikasi ditutup. Status "sudah diunduh tetapi
 * belum terpasang" dibaca lagi setiap aplikasi dibuka.
 */
object UpdatePendingLogic {

    /** true bila APK [downloaded] ada tetapi aplikasi masih versi [current]. */
    fun isPending(current: String, downloaded: String?): Boolean {
        if (downloaded.isNullOrBlank()) return false
        return UpdateVersions.isNewer(current, downloaded)
    }

    /** Menu "update belum terpasang" tampil SEKALI per versi unduhan. */
    fun shouldPromptOnce(current: String, downloaded: String?, prompted: String?): Boolean {
        if (!isPending(current, downloaded)) return false
        return downloaded != prompted
    }

    /** Setelah update terpasang (versi aplikasi >= versi unduhan) APK harus dihapus. */
    fun shouldCleanup(current: String, downloaded: String?): Boolean {
        if (downloaded.isNullOrBlank()) return false
        return !UpdateVersions.isNewer(current, downloaded)
    }
}

/**
 * Status unduhan pembaruan yang bertahan antar proses:
 * versi yang sudah selesai diunduh, URL asetnya, dan versi yang menunya sudah
 * pernah ditampilkan (agar menu "belum terpasang" hanya muncul sekali).
 */
object UpdatePrefs {

    private const val FILE = "novera_update"
    private const val KEY_VERSION = "downloaded_version"
    private const val KEY_URL = "downloaded_url"
    private const val KEY_PROMPTED = "prompted_version"

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Versi APK yang sudah selesai diunduh; null bila belum ada. */
    fun downloadedVersion(context: Context): String? =
        prefs(context).getString(KEY_VERSION, null)

    /** URL aset yang dipakai saat mengunduh (untuk tombol "Unduh ulang"). */
    fun downloadedUrl(context: Context): String? =
        prefs(context).getString(KEY_URL, null)

    fun markDownloaded(context: Context, version: String, url: String) {
        prefs(context).edit()
            .putString(KEY_VERSION, version)
            .putString(KEY_URL, url)
            .apply()
    }

    fun promptedVersion(context: Context): String? =
        prefs(context).getString(KEY_PROMPTED, null)

    fun markPrompted(context: Context, version: String) {
        prefs(context).edit().putString(KEY_PROMPTED, version).apply()
    }

    /** Hapus semua status (dipakai setelah APK terpasang dihapus). */
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
