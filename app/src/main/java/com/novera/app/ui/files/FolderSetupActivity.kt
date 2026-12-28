package com.novera.app.ui.files

import android.content.Intent
import android.os.Bundle
import android.widget.ImageButton
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.novera.app.R
import com.novera.app.ui.main.MainActivity
import com.novera.app.util.LibraryFolder

/**
 * FOLDER SETUP (v0.9.21; +deteksi cadangan v0.9.35) — muncul sekali setelah onboarding.
 *
 * Pengguna diminta memilih folder penyimpanan naskah. Setelah folder dipilih:
 * - folder diikat dengan izin persisten (takePersistableUriPermission);
 * - folder DISKAN otomatis untuk `NoveraBackup_*.zip` — bila ditemukan (misal
 *   setelah hapus data aplikasi atau install ulang), dialog Dark Navy + Warm Gold
 *   menawarkan pemulihan penuh (Restore Latest Backup / Choose Backup File / Skip);
 * - tanpa folder, aplikasi tetap bisa dipakai.
 */
class FolderSetupActivity : AppCompatActivity() {

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        LibraryFolder.set(this, uri)
        // v0.9.35: setelah folder terpilih, tawarkan pemulihan bila ada cadangan.
        // Tanpa cadangan → lanjut ke beranda sebagaimana biasa.
        RestoreOffer.offerIfFound(this) { goMain() }
    }

    val pickZipLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        RestoreOffer.restoreZip(this, uri) { goMain() }
    }

    fun openZipPicker() {
        pickZipLauncher.launch(arrayOf("application/zip", "*/*"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_folder_setup)
        findViewById<MaterialButton>(R.id.btnPickFolder).setOnClickListener { pickFolder.launch(null) }
        findViewById<MaterialButton>(R.id.btnSkip).setOnClickListener { goMain() }
    }

    private fun goMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
