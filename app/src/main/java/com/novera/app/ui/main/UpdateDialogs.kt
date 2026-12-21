package com.novera.app.ui.main

import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.novera.app.BuildConfig
import com.novera.app.R
import com.novera.app.util.ApkInstaller
import com.novera.app.util.AppUpdate
import com.novera.app.util.UpdateDownloads
import com.novera.app.util.UpdateInfo
import com.novera.app.util.UpdateNotifications
import com.novera.app.util.UpdatePendingLogic
import com.novera.app.util.UpdatePrefs
import com.novera.app.util.UpdateProgress
import com.novera.app.util.UpdateVersions
import com.novera.app.util.WavyProgressBar
import com.novera.app.ui.widget.NoveraInfinityLoaderView
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Alur pembaruan otomatis (v0.9.9, diperluas v0.9.26).
 *
 * - Versi terbaru di GitHub Releases dicek di background; bila lebih baru, muncul
 *   notifikasi "Update tersedia" dan dialog (versi Saat ini → Baru, Unduh).
 * - Unduhan berjalan di [com.novera.app.service.UpdateDownloadService] (layanan
 *   latar depan + notifikasi progres), BUKAN di dalam dialog: menutup dialog,
 *   berpindah layar, atau keluar dari aplikasi tidak membatalkan unduhan.
 * - Klik di luar dialog tidak menutup menu pembaruan (setCanceledOnTouchOutside(false)).
 * - Setelah unduhan selesai, pemasang dibuka. Bila pengguna membatalkan pemasangan,
 *   menu "Update belum terpasang" muncul SEKALI saat aplikasi dibuka lagi
 *   ([promptPending]) dengan pilihan Pasang atau Unduh ulang.
 */
object UpdateDialogs {

    /** Pengecekan jalan sekali saja walau MainActivity dibuat ulang cepat. */
    private val checking = AtomicBoolean(false)

    /** Cek versi terbaru di background; bila lebih baru, tampilkan notifikasi + dialog. */
    fun checkAndOffer(activity: AppCompatActivity, onShown: (AlertDialog) -> Unit) {
        if (!checking.compareAndSet(false, true)) return
        Thread {
            val info = try { AppUpdate.fetchLatest() } catch (e: Exception) { null }
            val hasNewer = info != null && UpdateVersions.isNewer(BuildConfig.VERSION_NAME, info.version)
            if (!hasNewer) {
                checking.set(false)
                return@Thread
            }
            activity.runOnUiThread {
                checking.set(false)
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                // Notifikasi "Update tersedia" — bagian dari deteksi update (v0.9.26).
                UpdateNotifications.available(activity, info!!.version)
                onShown(offer(activity, info))
            }
        }.start()
    }

    /**
     * Menu "sudah diunduh tetapi belum terpasang" — hanya SEKALI per versi unduhan.
     * true bila dialog ditampilkan.
     */
    fun promptPending(activity: AppCompatActivity, onShown: (AlertDialog) -> Unit): Boolean {
        val downloaded = UpdatePrefs.downloadedVersion(activity) ?: return false
        val pending = UpdatePendingLogic.shouldPromptOnce(
            BuildConfig.VERSION_NAME, downloaded, UpdatePrefs.promptedVersion(activity)
        )
        if (!pending) return false
        if (!AppUpdate.apkFile(activity, downloaded).exists()) {
            UpdatePrefs.clear(activity)
            return false
        }
        UpdatePrefs.markPrompted(activity, downloaded)
        onShown(pendingDialog(activity, downloaded))
        return true
    }

    /** Dialog pembaruan; mengembalikan instance agar pemilik layar bisa menutupnya. */
    fun offer(activity: AppCompatActivity, info: UpdateInfo): AlertDialog {
        val view = activity.layoutInflater.inflate(R.layout.dialog_update, null, false)
        val tvCur = view.findViewById<TextView>(R.id.tvUpdateCur)
        val tvNew = view.findViewById<TextView>(R.id.tvUpdateNew)
        val boxNotes = view.findViewById<LinearLayout>(R.id.boxUpdateNotes)
        val tvNotes = view.findViewById<TextView>(R.id.tvUpdateNotes)
        val scrollNotes = view.findViewById<ScrollView>(R.id.scrollUpdateNotes)
        val boxProgress = view.findViewById<LinearLayout>(R.id.boxUpdateProgress)
        val tvStatus = view.findViewById<TextView>(R.id.tvUpdateStatus)
        val loader = view.findViewById<NoveraInfinityLoaderView>(R.id.ldrUpdate)
        val pb = view.findViewById<WavyProgressBar>(R.id.pbUpdate)
        val tvSize = view.findViewById<TextView>(R.id.tvUpdateSize)
        val tvPercent = view.findViewById<TextView>(R.id.tvUpdatePercent)
        val btnCancel = view.findViewById<TextView>(R.id.btnUpdateCancel)
        val btnAction = view.findViewById<TextView>(R.id.btnUpdateAction)

        tvCur.text = "v" + BuildConfig.VERSION_NAME
        tvNew.text = "v" + info.version

        // Catatan rilis (v0.9.10): tampil bila ada; kosong (mis. fallback atom) → sembunyikan.
        val notes = UpdateVersions.sanitizeNotes(info.notes)
        if (notes.isEmpty()) {
            boxNotes.visibility = View.GONE
        } else {
            boxNotes.visibility = View.VISIBLE
            tvNotes.text = notes
            // v0.9.16: catatan panjang bisa digulir; tinggi dibatasi ±190dp supaya
            // tombol aksi tetap terlihat di layar kecil.
            scrollNotes.post {
                val maxPx = (190 * activity.resources.displayMetrics.density).toInt()
                if (tvNotes.height > maxPx) {
                    scrollNotes.layoutParams = scrollNotes.layoutParams.apply { height = maxPx }
                }
            }
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(view)
            .setCancelable(true)
            .create()
        // v0.9.26: klik di area mana pun di luar menu tidak menutup menu pembaruan.
        dialog.setCanceledOnTouchOutside(false)

        var installerOpened = false

        fun showProgress() {
            boxProgress.visibility = View.VISIBLE
            pb.max = 100
            pb.progress = 0
            pb.setWaveRunning(true)
            loader.start()
            tvStatus.text = activity.getString(R.string.update_downloading)
            tvSize.text = activity.getString(R.string.update_size_initial)
            tvPercent.text = activity.getString(R.string.update_percent_initial)
            btnAction.visibility = View.GONE
            btnCancel.text = activity.getString(R.string.btn_batal)
            btnCancel.setOnClickListener {
                UpdateDownloads.cancel(activity)
                dialog.dismiss()
            }
        }

        fun startDownload() {
            if (UpdateDownloads.isRunning(info.version)) return
            installerOpened = false
            showProgress()
            UpdateDownloads.start(activity, info.version, info.downloadUrl)
        }

        // Progres datang dari layanan (bukan dari dialog): unduhan tetap jalan
        // walau dialog ditutup atau aplikasi ditinggalkan.
        val listener: () -> Unit = {
            val p: UpdateProgress? = UpdateDownloads.state
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed || !dialog.isShowing) return@runOnUiThread
                if (p == null || p.version != info.version) return@runOnUiThread
                when {
                    p.done -> {
                        pb.setWaveRunning(false)
                        loader.stop()
                        pb.progress = 100
                        tvStatus.text = activity.getString(R.string.update_downloaded)
                        tvPercent.text = "100%"
                        if (!installerOpened) {
                            installerOpened = true
                            val file = AppUpdate.apkFile(activity, info.version)
                            if (ApkInstaller.install(activity, file)) {
                                dialog.dismiss()
                            } else {
                                // Izin pasang belum diberikan: halaman izin dibuka.
                                tvStatus.text = activity.getString(R.string.update_install_permission)
                                btnAction.text = activity.getString(R.string.update_btn_pasang)
                                btnAction.visibility = View.VISIBLE
                                btnAction.setOnClickListener {
                                    if (ApkInstaller.install(activity, file)) dialog.dismiss()
                                }
                            }
                        }
                    }
                    p.failed -> {
                        pb.setWaveRunning(false)
                        loader.stop()
                        tvStatus.text = activity.getString(R.string.update_failed)
                        btnAction.text = activity.getString(R.string.update_btn_coba_lagi)
                        btnAction.visibility = View.VISIBLE
                        btnAction.setOnClickListener { startDownload() }
                    }
                    p.running -> {
                        if (boxProgress.visibility != View.VISIBLE) showProgress()
                        if (p.total > 0) {
                            val pct = (p.read * 100 / p.total).toInt().coerceIn(0, 100)
                            pb.progress = pct
                            tvSize.text = activity.getString(
                                R.string.update_size_mb,
                                UpdateVersions.formatMb(p.read),
                                UpdateVersions.formatMb(p.total)
                            )
                            tvPercent.text = pct.toString() + "%"
                        } else {
                            tvSize.text = activity.getString(
                                R.string.update_size_mb_only, UpdateVersions.formatMb(p.read)
                            )
                        }
                    }
                }
            }
        }

        btnAction.setOnClickListener { startDownload() }
        btnCancel.setOnClickListener { dialog.dismiss() }
        UpdateDownloads.addListener(listener)
        // Unduhan yang sedang berjalan (mis. dialog dibuka lagi) langsung tampil.
        if (UpdateDownloads.isRunning(info.version)) showProgress()
        dialog.setOnDismissListener {
            pb.setWaveRunning(false)
            loader.stop()
            UpdateDownloads.removeListener(listener)
        }
        dialog.show()
        // v0.9.16: jelly pada tombol dialog pembaruan.
        com.novera.app.util.MotionFx.install(view)
        return dialog
    }

    /**
     * Dialog "Update belum terpasang": APK sudah ada di perangkat tetapi pengguna
     * membatalkan pemasangan. Tombol Pasang mengulang pemasangan; tombol Unduh
     * ulang membuka dialog unduhan biasa (satu kali per versi).
     */
    private fun pendingDialog(activity: AppCompatActivity, version: String): AlertDialog {
        val view = activity.layoutInflater.inflate(R.layout.dialog_update, null, false)
        val tvTitle = view.findViewById<TextView>(R.id.tvUpdateTitle)
        val tvSub = view.findViewById<TextView>(R.id.tvUpdateSub)
        val tvCur = view.findViewById<TextView>(R.id.tvUpdateCur)
        val tvNew = view.findViewById<TextView>(R.id.tvUpdateNew)
        view.findViewById<LinearLayout>(R.id.boxUpdateNotes).visibility = View.GONE
        view.findViewById<LinearLayout>(R.id.boxUpdateProgress).visibility = View.GONE
        val btnCancel = view.findViewById<TextView>(R.id.btnUpdateCancel)
        val btnAction = view.findViewById<TextView>(R.id.btnUpdateAction)

        var dialogRef: AlertDialog? = null

        tvTitle.text = activity.getString(R.string.update_pending_title)
        tvSub.text = activity.getString(R.string.update_pending_sub, version)
        tvCur.text = "v" + BuildConfig.VERSION_NAME
        tvNew.text = "v" + version
        btnCancel.text = activity.getString(R.string.update_btn_unduh_ulang)
        btnCancel.setOnClickListener {
            val url = UpdatePrefs.downloadedUrl(activity)
                ?: AppUpdate.releaseUrl(version)
            dialogRef?.dismiss()
            offer(activity, UpdateInfo(version, url))
        }
        btnAction.text = activity.getString(R.string.update_btn_pasang)
        btnAction.setOnClickListener {
            val file = AppUpdate.apkFile(activity, version)
            if (ApkInstaller.install(activity, file)) dialogRef?.dismiss()
            else tvSub.text = activity.getString(R.string.update_install_permission)
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(view)
            .setCancelable(true)
            .create()
        dialogRef = dialog
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
        com.novera.app.util.MotionFx.install(view)
        return dialog
    }
}
