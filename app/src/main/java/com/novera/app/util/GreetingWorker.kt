package com.novera.app.util

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * GreetingWorker (v0.9.39) — lapis 1: WorkManager periodik (±6 jam) sebagai
 * jaring pengaman & catch-up offline. Setiap jalan:
 * 1. Sapaan hari spesial (Masehi + Hijriah Umm al-Qura + Imlek) dan kerinduan/tips
 *    pada jam wajar → diputuskan [NotificationDispatcher] (prioritas, dedupe, jam tenang, rate-limit).
 * 2. Cek update otomatis ke GitHub Releases (hanya bila online & saklar Update aktif)
 *    → notifikasi "Update tersedia" bila tag lebih baru dari BuildConfig.VERSION_NAME (dedupe per tag).
 * 3. Pastikan rantai AlarmManager tetap terjadwal & langganan FCM topic sesuai saklar.
 */
class GreetingWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        runCatching {
            val now = ZonedDateTime.now()
            GreetingRunner.checkAndPost(ctx, now.toLocalDate(), now.hour, System.currentTimeMillis(), includeTips = true)
        }
        runCatching { checkUpdate(ctx) }
        runCatching { AlarmScheduler.scheduleNext(ctx) }
        runCatching { com.novera.app.push.TopicSubscriber.sync(ctx) }
        return Result.success()
    }

    /** Notifikasi bila ada rilis lebih baru; kegagalan jaringan diam-diam (Worker mencoba lagi ±6 jam). */
    fun checkUpdate(ctx: Context): Boolean {
        if (!NoveraNotifications.updatesEnabled(ctx) || !NoveraNotifications.canPost(ctx)) return false
        val info = runCatching { AppUpdate.fetchLatest() }.getOrNull() ?: return false
        if (!UpdateNotificationFilter.shouldNotify(com.novera.app.BuildConfig.VERSION_NAME, info.version)) return false
        val summary = UpdateNotificationFilter.shortSummary(UpdateVersions.sanitizeNotes(info.notes))
        return NotificationDispatcher.dispatchUpdate(ctx, info.version, summary, System.currentTimeMillis())
    }
}

/** Penjadwal: satu pekerjaan periodik unik (KEEP) — dipanggil dari `NoveraApp.onCreate` & boot receiver. */
object GreetingScheduler {
    const val UNIQUE_WORK = "novera_greetings"
    private const val INTERVAL_HOURS = 6L

    fun ensure(context: Context) {
        val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
        val request = PeriodicWorkRequestBuilder<GreetingWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        wm.enqueueUniquePeriodicWork(UNIQUE_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
