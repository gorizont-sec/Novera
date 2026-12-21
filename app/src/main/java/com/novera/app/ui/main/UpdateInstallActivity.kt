package com.novera.app.ui.main

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.util.ApkInstaller
import com.novera.app.util.AppUpdate
import com.novera.app.util.UpdatePrefs

/**
 * Layar tak terlihat yang dibuka dari notifikasi "Update selesai diunduh"
 * (v0.9.26): langsung meneruskan APK tersimpan ke pemasang sistem, lalu menutup
 * diri. Bila izin "Izinkan dari sumber ini" belum ada, halaman izin dibuka dan
 * aplikasi menampilkan petunjuk singkat.
 */
class UpdateInstallActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val version = UpdatePrefs.downloadedVersion(this)
        if (version.isNullOrBlank()) {
            finish()
            return
        }
        val file = AppUpdate.apkFile(this, version)
        if (!file.exists()) {
            // APK sudah dihapus (mis. update sudah terpasang): menu tidak ditampilkan.
            UpdatePrefs.clear(this)
            Toast.makeText(this, getString(R.string.update_pending_missing), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        if (!ApkInstaller.install(this, file)) {
            Toast.makeText(this, getString(R.string.update_install_permission), Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
