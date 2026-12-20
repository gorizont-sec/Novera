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
import com.novera.app.util.DownloadCancelledException
import com.novera.app.util.UpdateInfo
import com.novera.app.util.UpdateVersions
import com.novera.app.util.WavyProgressBar
import com.novera.app.ui.widget.NoveraInfinityLoaderView
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Alur pembaruan otomatis (v0.9.9): setiap [MainActivity] dibuka, versi terbaru di
 * GitHub Releases dicek di background. Bila lebih baru, tampil dialog sesuai referensi
 * owner: ikon + "Update Tersedia", chip versi "Saat ini → Baru", tombol Unduh.
 * Menekan Unduh menampilkan progres (MB + persen) dengan tombol Batal; selesai unduh
 * langsung membuka pemasang sistem APK (Pasang).
 * v0.9.10: dialog juga menampilkan ringkasan catatan rilis ("Apa yang baru") dari
 * body GitHub Release, dirapikan lewat [UpdateVersions.sanitizeNotes].
 */
object UpdateDialogs {

    /** Pengecekan jalan sekali saja walau MainActivity dibuat ulang cepat. */
    private val checking = AtomicBoolean(false)

    /** Cek versi terbaru di background; bila lebih baru, tampilkan dialog via [onShown]. */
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
                onShown(offer(activity, info!!))
            }
        }.start()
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

        val cancelled = AtomicBoolean(false)
        var downloading = false

        // Semua perubahan UI dari thread unduhan lewat runOnUiThread + guard lifecycle.
        fun showDownloading() {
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
                cancelled.set(true)
                dialog.dismiss()
            }
        }

        fun startDownload() {
            if (downloading) return
            downloading = true
            cancelled.set(false)
            showDownloading()
            Thread {
                try {
                    AppUpdate.clearOldApks(activity)
                    val file = AppUpdate.apkFile(activity, info.version)
                    AppUpdate.downloadApk(info.downloadUrl, file, { cancelled.get() }) { read, total ->
                        activity.runOnUiThread {
                            if (activity.isFinishing || !dialog.isShowing) return@runOnUiThread
                            if (total > 0) {
                                pb.progress = (read * 100 / total).toInt().coerceIn(0, 100)
                                tvSize.text = activity.getString(
                                    R.string.update_size_mb,
                                    UpdateVersions.formatMb(read),
                                    UpdateVersions.formatMb(total)
                                )
                                tvPercent.text = pb.progress.toString() + "%"
                            } else {
                                tvSize.text = activity.getString(
                                    R.string.update_size_mb_only, UpdateVersions.formatMb(read)
                                )
                            }
                        }
                    }
                    activity.runOnUiThread {
                        if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        pb.setWaveRunning(false)
                        loader.stop()
                        tvStatus.text = activity.getString(R.string.update_downloaded)
                        if (ApkInstaller.install(activity, file)) {
                            dialog.dismiss()
                        } else {
                            // Izin pasang belum diberikan: halaman izin dibuka; tombol Pasang
                            // dipakai lagi setelah pengguna kembali dari Pengaturan.
                            tvStatus.text = activity.getString(R.string.update_install_permission)
                            btnAction.text = activity.getString(R.string.update_btn_pasang)
                            btnAction.visibility = View.VISIBLE
                            btnAction.setOnClickListener {
                                if (ApkInstaller.install(activity, file)) {
                                    dialog.dismiss()
                                } else {
                                    tvStatus.text =
                                        activity.getString(R.string.update_install_permission)
                                }
                            }
                        }
                    }
                } catch (e: DownloadCancelledException) {
                    activity.runOnUiThread { if (!activity.isFinishing) dialog.dismiss() }
                } catch (e: Exception) {
                    activity.runOnUiThread {
                        if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        downloading = false
                        pb.setWaveRunning(false)
                        loader.stop()
                        tvStatus.text = activity.getString(R.string.update_failed)
                        btnAction.text = activity.getString(R.string.update_btn_coba_lagi)
                        btnAction.visibility = View.VISIBLE
                        btnAction.setOnClickListener { startDownload() }
                    }
                }
            }.start()
        }

        btnAction.setOnClickListener { startDownload() }
        btnCancel.setOnClickListener { dialog.dismiss() }
        // Gelombang + ∞ berhenti saat dialog ditutup (tidak ada animator yang tertinggal).
        dialog.setOnDismissListener {
            pb.setWaveRunning(false)
            loader.stop()
        }
        dialog.show()
        // v0.9.16: jelly pada tombol dialog pembaruan.
        com.novera.app.util.MotionFx.install(view)
        return dialog
    }
}
