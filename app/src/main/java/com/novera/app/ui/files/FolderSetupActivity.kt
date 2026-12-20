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
 * FOLDER SETUP (v0.9.21) — muncul sekali setelah onboarding.
 *
 * Pengguna diminta memilih folder penyimpanan naskah. Folder itu dipakai untuk cadangan
 * ZIP dan impor ZIP. Boleh dilewati: aplikasi tetap bisa dipakai, dan permintaan yang
 * sama tersedia lagi di layar Manajemen Berkas.
 */
class FolderSetupActivity : AppCompatActivity() {

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        LibraryFolder.set(this, uri)
        goMain()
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
