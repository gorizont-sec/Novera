package com.novera.app.util

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

/**
 * ReactiveUi (v0.9.36) — jembatan [StoreBus] → Activity.
 *
 * Akar masalah "Volume/Season/Arc/Bab baru baru muncul setelah keluar-masuk layar":
 * layar detail (Series/Volume/Season/Arc) hanya menggambar sekali di `onCreate`
 * dan tidak pernah tahu bahwa [com.novera.app.data.NovelStore] berubah. Data
 * sendiri sudah masuk memori seketika (insert optimis), yang hilang hanyalah
 * kabar "gambar ulang".
 *
 * Kontrak:
 * - Panggil SEKALI di `onCreate` setelah tampilan pertama digambar.
 * - [render] dijalankan setiap kali versi data berubah — termasuk saat pengguna
 *   kembali ke layar ini setelah membuat sesuatu di layar lain (StateFlow
 *   memancarkan nilai terakhir saat koleksi dimulai ulang di STARTED).
 * - Hanya menggambar bila versi berbeda dari yang terakhir digambar → tidak ada
 *   render ganda; berhenti otomatis saat layar ditutup (lifecycleScope).
 */
fun AppCompatActivity.observeNovelData(render: () -> Unit) {
    var rendered = StoreBus.current
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            StoreBus.changes.collect { version ->
                if (version != rendered && !isFinishing && !isDestroyed) {
                    rendered = version
                    render()
                }
            }
        }
    }
}
