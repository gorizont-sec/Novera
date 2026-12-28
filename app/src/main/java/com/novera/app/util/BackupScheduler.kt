package com.novera.app.util

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * BackupScheduler (v0.9.35) — penjadwal auto-backup periodik (WorkManager).
 *
 * - Frekuensi dari [BackupPrefs]: 15 mnt / 30 mnt / 1 jam / 6 jam / 12 jam /
 *   Harian / Mingguan (interval < 15 menit tidak sah untuk periodic → 15 mnt).
 * - "Manual saja" atau auto OFF → pekerjaan dibatalkan.
 * - [schedule] dipanggil SETIAP perubahan pengaturan (lewat `BackupPrefs.save`)
 *   dan sekali saat aplikasi diikat — pilihan langsung berlaku tanpa restart.
 * - Work bersifat UNIQUE, policy UPDATE: menyusun ulang tidak membuat pekerjaan ganda.
 */
object BackupScheduler {

    const val UNIQUE_WORK = "novera_auto_backup"

    fun schedule(context: Context) {
        val app = context.applicationContext
        val prefs = BackupPrefs.get(app)
        val wm = runCatching { WorkManager.getInstance(app) }.getOrNull() ?: return
        if (!prefs.autoEnabled || prefs.freq == BackupPrefs.Freq.MANUAL || !LibraryFolder.isSet) {
            wm.cancelUniqueWork(UNIQUE_WORK)
            return
        }
        val intervalMinutes = prefs.freq.minutes.coerceAtLeast(15L)
        val request = PeriodicWorkRequestBuilder<BackupWorker>(intervalMinutes, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresStorageNotLow(true)
                    .build()
            )
            .build()
        wm.enqueueUniquePeriodicWork(
            UNIQUE_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /** Batalkan jadwal (dipakai saat folder dilepas). */
    fun cancel(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK)
        }
    }
}
