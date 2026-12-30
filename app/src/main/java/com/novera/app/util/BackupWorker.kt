package com.novera.app.util

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.novera.app.data.NovelStore

/**
 * BackupWorker (v0.9.35) — pekerjaan auto-backup periodik lewat WorkManager.
 *
 * Setiap jalan:
 * 1. lewati bila auto-backup dimatikan atau mode "Manual saja";
 * 2. lewati bila izin folder SAF dicabut (dihitung gagal jelas — status berubah,
 *    layar Cadangan menyuruh "Pilih ulang folder", BUKAN gagal senyap);
 * 3. lewati bila "hanya saat berubah" aktif dan signature data sama;
 * 4. jalankan [BackupRunner.runBackup] (ATOMIK) — sukses → catat status + pangkas
 *    retensi; gagal → [Result.retry] supaya WorkManager mencoba lagi nanti.
 */
class BackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val prefs = BackupPrefs.get(context)
        if (!prefs.autoEnabled || prefs.freq == BackupPrefs.Freq.MANUAL) return Result.success()
        if (!LibraryFolder.isSet) return Result.retry()
        if (!BackupRunner.folderValid(context)) return Result.retry()
        if (prefs.onlyWhenChanged &&
            prefs.lastDataHash.isNotEmpty() &&
            prefs.lastDataHash == NovelStore.dataSignature()
        ) {
            return Result.success()   // tidak ada perubahan — tidak buat ZIP duplikat
        }
        return runCatching {
            BackupRunner.runBackup(context, BackupPrefs.BackupMode.AUTO).getOrThrow()
            Result.success()
        }.getOrElse {
            // v0.9.37: kegagalan auto-backup tidak senyap — notifikasi + catatan aktivitas.
            NoveraNotifications.backupFailed(context, it.message ?: it.javaClass.simpleName)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
