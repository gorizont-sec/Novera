package com.novera.app.util

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.novera.app.BuildConfig
import com.novera.app.service.UpdateDownloadService
import java.util.concurrent.CopyOnWriteArrayList

/** Status unduhan yang sedang berjalan (dibaca dialog dan layanan). */
data class UpdateProgress(
    val version: String,
    val running: Boolean,
    val read: Long = 0,
    val total: Long = -1,
    val failed: Boolean = false,
    val done: Boolean = false
)

/**
 * Jembatan antara dialog pembaruan dan [UpdateDownloadService] (v0.9.26).
 *
 * Unduhan TIDAK hidup di Activity: layanan latar depan yang mengunduh, jadi
 * menutup dialog, berpindah layar, atau keluar dari aplikasi tidak membatalkan
 * unduhan. Progresnya tampil di notifikasi, dan dialog (bila dibuka lagi)
 * membaca [state] yang sama.
 */
object UpdateDownloads {

    @Volatile
    var state: UpdateProgress? = null
        private set

    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    private fun notifyListeners() {
        for (l in listeners) {
            try {
                l()
            } catch (e: Exception) {
                // Listener dari layar yang sudah hancur tidak boleh menjatuhkan layanan.
            }
        }
    }

    fun isRunning(version: String): Boolean {
        val s = state ?: return false
        return s.running && s.version == version
    }

    /** Mulai unduhan di layanan latar depan; dialog hanya mengamati progres. */
    fun start(context: Context, version: String, url: String) {
        state = UpdateProgress(version, running = true)
        notifyListeners()
        val intent = Intent(context, UpdateDownloadService::class.java)
            .setAction(UpdateDownloadService.ACTION_START)
            .putExtra(UpdateDownloadService.EXTRA_VERSION, version)
            .putExtra(UpdateDownloadService.EXTRA_URL, url)
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: Exception) {
            state = UpdateProgress(version, running = false, failed = true)
            notifyListeners()
        }
    }

    /** Batalkan unduhan (tombol Batal) — layanan menghapus APK setengah jadi. */
    fun cancel(context: Context) {
        val intent = Intent(context, UpdateDownloadService::class.java)
            .setAction(UpdateDownloadService.ACTION_CANCEL)
        try {
            context.startService(intent)
        } catch (e: Exception) {
        }
        state = UpdateProgress(state?.version ?: "", running = false, failed = true)
        notifyListeners()
    }

    /** Dipanggil layanan: simpan progres lalu beri tahu dialog yang sedang terbuka. */
    fun publish(progress: UpdateProgress) {
        state = progress
        notifyListeners()
    }

    /**
     * Hapus APK unduhan setelah update benar-benar terpasang (versi aplikasi
     * sudah sama atau lebih baru) agar tidak memenuhi memori.
     */
    fun cleanupInstalled(context: Context) {
        val downloaded = UpdatePrefs.downloadedVersion(context) ?: return
        if (!UpdatePendingLogic.shouldCleanup(BuildConfig.VERSION_NAME, downloaded)) return
        runCatching { AppUpdate.clearOldApks(context) }
        UpdatePrefs.clear(context)
        UpdateNotifications.clearReady(context)
        if (state?.version == downloaded) state = null
    }
}
