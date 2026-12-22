package com.novera.app.ui.music

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/**
 * MusicHubActivity (v0.9.28) — kini REDIRECTOR tipis ke MusicHomeActivity (shell
 * Material 3 Expressive dengan 5 tab keep-alive, mini-player mengambang, dan pil
 * indikator gold yang meluncur). Kelas + registrasi manifest DIPERTAHANKAN supaya
 * SEMUA pintu masuk lama tetap berfungsi tanpa perubahan:
 *  - HomeFragment (tombol musik di bar atas + kartu pintasan)
 *  - Panel Writing Ambience di Editor (MusicSheets.panelOpenHub)
 *  - MusicPermissionActivity dan MusicQueueActivity (tombol kembali ke hub)
 * Logika gerbang izin/pindai yang sudah teruji pindah UTUH ke MusicHomeActivity;
 * tidak ada alur yang hilang — pengguna lama otomatis mendapat shell baru.
 */
class MusicHubActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MusicHomeActivity::class.java))
        finish()
    }
}
