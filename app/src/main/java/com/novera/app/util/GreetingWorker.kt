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
 * GreetingWorker (v0.9.38) — sapaan otomatis yang muncul WALAU Novera tidak dibuka.
 *
 * Dijadwalkan [GreetingScheduler] setiap ±6 jam (WorkManager periodik, tahan restart).
 * Setiap jalan:
 * 1. Hitung tanggal Masehi + Hijriah (Umm al-Qura) hari ini → [GreetingEngine.forDate];
 *    bila ada perayaan dan BELUM pernah dikirim (kunci per perayaan/tahun) → kirim notifikasi
 *    dengan ikon khas perayaan. Ramadan: satu sapaan "menjalani puasa" (pagi) dan
 *    "selamat berbuka" (sore 17–20) per hari.
 * 2. Notifikasi kerinduan: bila pengguna tidak membuka aplikasi ≥3 hari (bucket 3/7/14/30,
 *    masing-masing sekali, jarak minimal 3 hari antar sapaan) → kirim sapaan ramah.
 * 3. Semua menghormati saklar "Info & tips" dan izin sistem (tidak pernah melempar SecurityException).
 */
class GreetingWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        return runCatching {
            val now = ZonedDateTime.now()
            GreetingRunner.checkAndPost(ctx, now.toLocalDate(), now.hour, System.currentTimeMillis())
            Result.success()
        }.getOrElse { Result.success() }   // jangan biarkan WorkManager mengulang tak berujung
    }
}

/** Penjadwal: satu pekerjaan periodik unik (KEEP) — dipanggil dari `NoveraApp.onCreate`. */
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
