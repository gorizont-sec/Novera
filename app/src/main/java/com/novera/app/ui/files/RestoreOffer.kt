package com.novera.app.ui.files

import android.text.format.DateFormat
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.novera.app.R
import com.novera.app.util.BackupPrefs
import com.novera.app.util.BackupRunner
import com.novera.app.util.Ext
import com.novera.app.util.LibraryArchive
import com.novera.app.util.LibraryFolder
import com.novera.app.util.NoveraBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date

/**
 * RestoreOffer (v0.9.40) — dialog "Cadangan ditemukan" untuk Dark Navy + Warm Gold.
 *
 * Muncul otomatis saat pengguna memilih folder penyimpanan (onboarding maupun
 * Manajemen Berkas) DAN di folder itu ada `NoveraBackup_*.zip`. Menampilkan
 * tanggal, ukuran, dan isi terbaca dari `novera_manifest.json` (cepat), dengan
 * tiga tombol berbahasa Indonesia: **Pulihkan Cadangan Terbaru**,
 * **Pilih File Backup…**, **Lewati**.
 *
 * Setelah pemulihan: `NovelStore.load()` + `StoreBus.bump()` dijalankan di dalam
 * `restoreFull` (blok `finally`), jadi Beranda/Library/Manajemen Berkas langsung
 * terisi TANPA restart aplikasi — lalu dialog ringkasan menampilkan jumlah
 * Series/Bab/Karakter/Catatan/Gambar yang benar-benar dipulihkan.
 */
object RestoreOffer {

    /** Pindai folder SAF; bila ada cadangan, tawarkan pemulihan (tanpa blokir). */
    fun offerIfFound(activity: AppCompatActivity, onSkip: () -> Unit = {}) {
        val folder = LibraryFolder.uri
        if (folder == null) { onSkip(); return }
        activity.lifecycleScope.launch(Dispatchers.IO) {
            val newest = runCatching { BackupRunner.listBackups(activity, folder).firstOrNull() }.getOrNull()
            if (newest == null) {
                withContext(Dispatchers.Main) { onSkip() }
                return@launch
            }
            val manifest = runCatching {
                BackupRunner.readManifestJson(activity, BackupRunner.documentUriOf(newest.name))
            }.getOrNull()
            val counts = manifest?.optJSONObject("counts")?.let { c ->
                buildMap { c.keys().forEach { k -> put(k, c.optInt(k)) } }
            } ?: emptyMap()
            val summary = NoveraBackup.summaryLine(counts)
            // v0.9.40: SATU sumber waktu — createdAt dari manifest. Nama berkas lama
            // (v0.9.35–0.9.39) memakai stempel UTC sehingga "10:21" tampil "17:21".
            val createdAt = manifest?.optLong("createdAt", 0L) ?: 0L
            val displayEpoch = if (createdAt > 0) createdAt else newest.epochMs
            val whenStr = if (displayEpoch > 0) {
                DateFormat.format("d MMM yyyy · HH:mm", Date(displayEpoch)).toString()
            } else newest.name.removePrefix("NoveraBackup_").removeSuffix(".zip")
            withContext(Dispatchers.Main) {
                show(activity, newest.name, whenStr, LibraryArchive.sizeLabel(newest.sizeBytes), summary, newest.mode, onSkip)
            }
        }
    }

    private fun show(activity: AppCompatActivity, name: String, whenStr: String, size: String, summary: String, mode: BackupPrefs.BackupMode, onSkip: () -> Unit) {
        val tag = if (mode == BackupPrefs.BackupMode.AUTO) "AUTO" else "MANUAL"
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.bk_found_title)
            .setMessage(
                activity.getString(R.string.bk_found_body, whenStr, size, summary, tag) +
                    "\n\n$name"
            )
            .setPositiveButton(R.string.bk_restore_latest) { _, _ ->
                restoreZip(activity, BackupRunner.documentUriOf(name)) { onSkip() }
            }
            .setNegativeButton(R.string.bk_choose_file) { _, _ ->
                if (activity is FileManagerActivity) activity.openZipPicker()
                if (activity is FolderSetupActivity) activity.openZipPicker()
            }
            .setNeutralButton(R.string.bk_skip) { _, _ -> onSkip() }
            .show()
    }

    /**
     * Pemulihan dengan progres nyata "Memulihkan Series 1/3…".
     * v0.9.40: progres dialog dikirim ke MAIN THREAD (sebelumnya `setMessage`
     * dipanggil dari thread IO → bisa melempar dan membatalkan restore).
     */
    fun restoreZip(activity: AppCompatActivity, zipUri: android.net.Uri?, onDone: ((Boolean) -> Unit)? = null) {
        if (zipUri == null) {
            Ext.toast(activity, activity.getString(R.string.bk_restore_fail))
            onDone?.invoke(false)
            return
        }
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.bk_restoring_title)
            .setMessage(activity.getString(R.string.bk_restoring_wait))
            .setCancelable(false)
            .create()
        dialog.show()
        activity.lifecycleScope.launch(Dispatchers.IO) {
            val result = BackupRunner.restore(activity, zipUri) { msg ->
                activity.runOnUiThread {
                    if (dialog.isShowing) dialog.setMessage(msg)
                }
            }
            withContext(Dispatchers.Main) {
                dialog.dismiss()
                result
                    .onSuccess { summary ->
                        showSummary(activity, summary)
                        onDone?.invoke(true)
                    }
                    .onFailure {
                        Ext.toast(activity, activity.getString(R.string.bk_restore_fail))
                        onDone?.invoke(false)
                    }
            }
        }
    }

    /** Dialog "Pemulihan selesai": jumlah nyata + peringatan checksum/langkah gagal. */
    private fun showSummary(activity: AppCompatActivity, r: NoveraBackup.RestoreResult) {
        val body = buildString {
            append(activity.getString(R.string.bk_restore_summary, r.summaryLine()))
            if (r.checksumWarnings > 0) {
                append("\n\n").append(activity.getString(R.string.bk_checksum_mismatch, r.checksumWarnings))
            }
            if (r.errors.isNotEmpty()) {
                append("\n\n").append(activity.getString(R.string.bk_restore_warnings, r.errors.joinToString("\n")))
            }
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.bk_restore_done_title)
            .setMessage(body)
            .setPositiveButton(R.string.btn_pahami, null)
            .show()
    }
}
