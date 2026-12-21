package com.novera.app.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.novera.app.util.AppUpdate
import com.novera.app.util.DownloadCancelledException
import com.novera.app.util.UpdateDownloads
import com.novera.app.util.UpdateNotifications
import com.novera.app.util.UpdatePrefs
import com.novera.app.util.UpdateProgress
import com.novera.app.util.UpdateVersions

/**
 * Unduhan APK pembaruan di LAYANAN LATAR DEPAN (v0.9.26).
 *
 * - Progres tampil di notifikasi; layanan tetap hidup walau aplikasi keluar,
 *   jadi unduhan tidak dibatalkan dan tidak perlu diulang dari awal.
 * - Setelah selesai, status "sudah diunduh" disimpan di [UpdatePrefs]; notifikasi
 *   "Ketuk untuk memasang" membuka [com.novera.app.ui.main.UpdateInstallActivity].
 * - APK setengah jadi selalu dihapus (lihat [AppUpdate.downloadApk]), dan APK
 *   sisa dihapus dari penyimpanan setelah update terpasang.
 */
class UpdateDownloadService : Service() {

    companion object {
        const val ACTION_START = "com.novera.app.action.UPDATE_DOWNLOAD_START"
        const val ACTION_CANCEL = "com.novera.app.action.UPDATE_DOWNLOAD_CANCEL"
        const val EXTRA_VERSION = "version"
        const val EXTRA_URL = "url"
    }

    @Volatile
    private var cancelled = false
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        UpdateNotifications.ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelled = true
            return START_NOT_STICKY
        }
        val version = intent?.getStringExtra(EXTRA_VERSION)
        val url = intent?.getStringExtra(EXTRA_URL)
        if (version.isNullOrBlank() || url.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (worker?.isAlive == true) return START_NOT_STICKY
        cancelled = false
        try {
            startForeground(
                UpdateNotifications.ID_PROGRESS,
                UpdateNotifications.progress(this, version, 0, "0", "0")
            )
        } catch (e: Exception) {
            UpdateDownloads.publish(UpdateProgress(version, running = false, failed = true))
            stopSelf()
            return START_NOT_STICKY
        }
        worker = Thread { download(version, url) }.also { it.start() }
        return START_NOT_STICKY
    }

    private fun download(version: String, url: String) {
        try {
            AppUpdate.clearOldApks(this)
            val file = AppUpdate.apkFile(this, version)
            var lastPercent = -2
            AppUpdate.downloadApk(url, file, { cancelled }) { read, total ->
                val percent = if (total > 0) (read * 100 / total).toInt().coerceIn(0, 100) else -1
                UpdateDownloads.publish(UpdateProgress(version, running = true, read = read, total = total))
                if (percent != lastPercent) {
                    lastPercent = percent
                    UpdateNotifications.progress(
                        this, version, percent,
                        UpdateVersions.formatMb(read),
                        UpdateVersions.formatMb(if (total > 0) total else read)
                    )
                }
            }
            if (cancelled) {
                UpdateDownloads.publish(UpdateProgress(version, running = false))
                return
            }
            UpdatePrefs.markDownloaded(this, version, url)
            UpdateDownloads.publish(UpdateProgress(version, running = false, done = true))
            UpdateNotifications.ready(this, version)
        } catch (e: DownloadCancelledException) {
            UpdateDownloads.publish(UpdateProgress(version, running = false))
        } catch (e: Exception) {
            UpdateDownloads.publish(UpdateProgress(version, running = false, failed = true))
            UpdateNotifications.failed(this, version)
        } finally {
            UpdateNotifications.clearProgress(this)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        cancelled = true
        worker = null
        super.onDestroy()
    }
}
