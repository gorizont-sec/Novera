package com.novera.app.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.novera.app.R
import com.novera.app.ui.main.MainActivity
import com.novera.app.ui.main.UpdateInstallActivity

/**
 * Notifikasi pembaruan (v0.9.26): "Update tersedia", progres unduhan yang berjalan
 * di layanan latar depan, dan "Ketuk untuk memasang" setelah unduhan selesai.
 *
 * Notifikasi progres dimiliki [com.novera.app.service.UpdateDownloadService], jadi
 * unduhan tetap berjalan di notifikasi walau pengguna keluar dari aplikasi.
 */
object UpdateNotifications {

    const val CHANNEL = "novera_update"
    const val ID_AVAILABLE = 4201
    const val ID_PROGRESS = 4202
    const val ID_READY = 4203
    const val ID_FAILED = 4204

    /** Channel dibuat sekali; rendah suara agar tidak mengganggu saat menulis. */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(
            CHANNEL,
            context.getString(R.string.update_notif_channel),
            NotificationManager.IMPORTANCE_LOW
        )
        channel.description = context.getString(R.string.update_notif_channel_desc)
        nm.createNotificationChannel(channel)
    }

    private fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context, 1, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    /** Ketuk notifikasi "selesai" = buka pemasang APK (izin sumber tetap diminta OS). */
    private fun installApk(context: Context): PendingIntent {
        val intent = Intent(context, UpdateInstallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context, 2, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun base(context: Context, title: String, body: String): NotificationCompat.Builder {
        ensureChannel(context)
        // v0.9.37: identitas Novera (monogram N + logo besar) menggantikan ikon unduhan generik.
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(NoveraNotifications.smallIcon())
            .setLargeIcon(NoveraNotifications.largeIcon(context))
            .setColor(context.getColor(R.color.gold_text))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
    }

    private fun post(context: Context, id: Int, notification: Notification) {
        if (!NoveraNotifications.canPost(context)) return
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // Izin notifikasi (Android 13+) ditolak: unduhan tetap jalan tanpa notifikasi.
        }
    }

    /** "Update tersedia" — pengguna dapat membuka aplikasi dan menekan Unduh. */
    fun available(context: Context, version: String) {
        val title = context.getString(R.string.update_notif_available_title)
        val body = context.getString(R.string.update_notif_available_body, version)
        NoveraNotifications.log(context, title, body)
        if (!NoveraNotifications.updatesEnabled(context)) return
        val n = base(context, title, body)
            .setContentIntent(openApp(context))
            .build()
        post(context, ID_AVAILABLE, n)
    }

    fun clearAvailable(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(ID_AVAILABLE)
        } catch (e: SecurityException) {
        }
    }

    /** Notifikasi progres untuk layanan latar depan (tidak bisa digeser hilang). */
    fun progress(context: Context, version: String, percent: Int, readMb: String, totalMb: String): Notification {
        val body = if (percent >= 0) {
            context.getString(R.string.update_notif_downloading_body, percent, readMb, totalMb)
        } else {
            context.getString(R.string.update_size_mb_only, readMb)
        }
        return base(context, context.getString(R.string.update_notif_downloading_title), body)
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
            .build()
    }

    /** "Selesai diunduh" — ketuk untuk memasang. */
    fun ready(context: Context, version: String) {
        val n = base(
            context,
            context.getString(R.string.update_notif_ready_title),
            context.getString(R.string.update_notif_ready_body, version)
        )
            .setContentIntent(installApk(context))
            .setAutoCancel(true)
            .build()
        post(context, ID_READY, n)
    }

    fun failed(context: Context, version: String) {
        val n = base(
            context,
            context.getString(R.string.update_notif_failed_title),
            context.getString(R.string.update_notif_failed_body)
        )
            .setContentIntent(openApp(context))
            .build()
        post(context, ID_FAILED, n)
    }

    fun clearReady(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(ID_READY)
        } catch (e: SecurityException) {
        }
    }

    fun clearProgress(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(ID_PROGRESS)
        } catch (e: SecurityException) {
        }
    }
}
