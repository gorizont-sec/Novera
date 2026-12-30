package com.novera.app.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.novera.app.R
import com.novera.app.ui.main.MainActivity
import org.json.JSONArray
import org.json.JSONObject

/**
 * NoveraNotifications (v0.9.37) — notifikasi sistem yang benar-benar bekerja,
 * dengan identitas Novera (ikon kecil monogram N + ikon besar logo di lingkaran navy).
 *
 * Kanal:
 * - [CHANNEL_INFO]   : sambutan, tips, info akun lokal (IMPORTANCE_DEFAULT).
 * - [CHANNEL_BACKUP] : hasil auto-backup otomatis — berhasil/gagal (IMPORTANCE_LOW).
 * - Kanal pembaruan tetap di [UpdateNotifications] (progres unduhan), ikonnya ikut
 *   memakai logo Novera lewat [smallIcon]/[largeIcon].
 *
 * Semua kategori punya saklar (Info / Cadangan / Pembaruan) yang dibaca layar
 * Notifikasi dan dipakai di sini. Setiap kejadian nyata juga dicatat ke [log] agar
 * layar Notifikasi menampilkan aktivitas sungguhan, bukan daftar kosong.
 *
 * Menghormati izin: Android 13+ wajib POST_NOTIFICATIONS; bila dimatikan pengguna
 * tidak ada yang dikirim (tidak pernah melempar SecurityException).
 */
object NoveraNotifications {

    const val CHANNEL_INFO = "novera_info"
    const val CHANNEL_BACKUP = "novera_backup"
    const val ID_WELCOME = 4301
    const val ID_BACKUP_OK = 4302
    const val ID_BACKUP_FAIL = 4303

    private const val PREFS = "novera_notifications"
    private const val KEY_INFO = "info_enabled"
    private const val KEY_BACKUP = "backup_enabled"
    private const val KEY_UPDATES = "updates_enabled"
    private const val KEY_WELCOME = "welcome_shown"
    private const val KEY_LOG = "activity_log"
    private const val LOG_MAX = 20

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun infoEnabled(ctx: Context) = prefs(ctx).getBoolean(KEY_INFO, true)
    fun backupEnabled(ctx: Context) = prefs(ctx).getBoolean(KEY_BACKUP, true)
    fun updatesEnabled(ctx: Context) = prefs(ctx).getBoolean(KEY_UPDATES, true)
    fun setInfoEnabled(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean(KEY_INFO, v).apply()
    fun setBackupEnabled(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean(KEY_BACKUP, v).apply()
    fun setUpdatesEnabled(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean(KEY_UPDATES, v).apply()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_INFO) == null) {
            val ch = NotificationChannel(CHANNEL_INFO, context.getString(R.string.notif_channel_info), NotificationManager.IMPORTANCE_DEFAULT)
            ch.description = context.getString(R.string.notif_channel_info_desc)
            nm.createNotificationChannel(ch)
        }
        if (nm.getNotificationChannel(CHANNEL_BACKUP) == null) {
            val ch = NotificationChannel(CHANNEL_BACKUP, context.getString(R.string.notif_channel_backup), NotificationManager.IMPORTANCE_LOW)
            ch.description = context.getString(R.string.notif_channel_backup_desc)
            nm.createNotificationChannel(ch)
        }
    }

    /** Izin notifikasi aktif (Android 13+) dan tidak dimatikan pengguna di sistem. */
    fun canPost(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= 33) {
            return ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    /** Ikon status bar: monogram N monokrom (ditint putih oleh sistem). */
    fun smallIcon(): Int = R.drawable.ic_stat_novera

    /** Ikon besar: logo Novera (foreground launcher) di atas lingkaran navy. */
    fun largeIcon(context: Context): Bitmap? = runCatching {
        val size = (128 * context.resources.displayMetrics.density).toInt().coerceAtLeast(128)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = ContextCompat.getColor(context, R.color.splash_navy)
        canvas.drawOval(RectF(0f, 0f, size.toFloat(), size.toFloat()), paint)
        val fg = BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher_foreground)
        val inner = (size * 0.74f).toInt()
        val off = ((size - inner) / 2).toFloat()
        canvas.drawBitmap(Bitmap.createScaledBitmap(fg, inner, inner, true), off, off, null)
        bmp
    }.getOrNull()

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 11,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun base(context: Context, channel: String, title: String, body: String): NotificationCompat.Builder {
        ensureChannels(context)
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(smallIcon())
            .setLargeIcon(largeIcon(context))
            .setColor(ContextCompat.getColor(context, R.color.gold))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
    }

    private fun post(context: Context, id: Int, notification: android.app.Notification) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        // Pemeriksaan izin eksplisit (lint NotificationPermission); Android 13+ wajib.
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }

    // ------------------------------------------------------------- aktivitas

    data class Event(val time: Long, val title: String, val body: String)

    /** Catat kejadian nyata (terbaru duluan, maks [LOG_MAX]) untuk layar Notifikasi. */
    fun log(context: Context, title: String, body: String) {
        runCatching {
            val fresh = JSONObject().put("t", System.currentTimeMillis()).put("title", title).put("body", body)
            val arr = JSONArray()
            arr.put(fresh)
            readLog(context).take(LOG_MAX - 1).forEach {
                arr.put(JSONObject().put("t", it.time).put("title", it.title).put("body", it.body))
            }
            prefs(context).edit().putString(KEY_LOG, arr.toString()).apply()
        }
    }

    fun readLog(context: Context): List<Event> = runCatching {
        val arr = JSONArray(prefs(context).getString(KEY_LOG, "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Event(o.optLong("t"), o.optString("title"), o.optString("body"))
        }
    }.getOrDefault(emptyList())

    // -------------------------------------------------------------- kejadian

    /** Sambutan sekali per instalasi — hanya bila izin sudah diberikan. */
    fun welcomeOnce(context: Context) {
        val p = prefs(context)
        if (p.getBoolean(KEY_WELCOME, false) || !canPost(context) || !infoEnabled(context)) return
        p.edit().putBoolean(KEY_WELCOME, true).apply()
        val title = context.getString(R.string.notif_welcome_title)
        val body = context.getString(R.string.notif_welcome_body)
        log(context, title, body)
        post(context, ID_WELCOME, base(context, CHANNEL_INFO, title, body).build())
    }

    /** Info akun lokal (dipakai layar Profil): tersimpan di perangkat, tanpa server. */
    fun accountInfo(context: Context) {
        if (!infoEnabled(context)) return
        val title = context.getString(R.string.notif_account_title)
        val body = context.getString(R.string.notif_account_body)
        log(context, title, body)
        post(context, ID_WELCOME + 10, base(context, CHANNEL_INFO, title, body).build())
    }

    fun backupDone(context: Context, name: String, sizeLabel: String) {
        val title = context.getString(R.string.notif_backup_ok_title)
        val body = context.getString(R.string.notif_backup_ok_body, name, sizeLabel)
        log(context, title, body)
        if (!backupEnabled(context)) return
        post(context, ID_BACKUP_OK, base(context, CHANNEL_BACKUP, title, body).build())
    }

    fun backupFailed(context: Context, reason: String) {
        val title = context.getString(R.string.notif_backup_fail_title)
        val body = context.getString(R.string.notif_backup_fail_body, reason)
        log(context, title, body)
        if (!backupEnabled(context)) return
        post(context, ID_BACKUP_FAIL, base(context, CHANNEL_BACKUP, title, body).build())
    }
}
