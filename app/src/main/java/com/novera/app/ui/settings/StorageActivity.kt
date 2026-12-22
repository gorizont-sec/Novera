package com.novera.app.ui.settings

import com.novera.app.R
import com.novera.app.util.Ext
import com.novera.app.util.Dialogs

/** PENYIMPANAN — status lokal, penggunaan ruang (angka contoh), cache (desain saja). */
class StorageActivity : SimpleSettingsActivity() {
    override val titleText get() = getString(R.string.title_storage)
    override fun build(content: android.widget.LinearLayout) {
        label(content, "STATUS PENYIMPANAN")
        card(content,
            "Mode" to "Tersimpan di perangkat — offline-first",
            "Sinkronisasi" to "Belum tersinkron ke cloud",
            "Lokasi data" to "Penyimpanan internal aplikasi")
        label(content, "PENGGUNAAN RUANG (CONTOH)")
        card(content,
            "Naskah & struktur" to "4,6 MB",
            "Cover & gambar" to "2,1 MB",
            "Cache sementara" to "12,0 MB",
            "Total" to "18,7 MB")
        label(content, "KEBERSIHAN")
        rowLink(content, "Bersihkan cache", "Tidak menyentuh naskah") {
            Ext.demoToast(this, "Cache dibersihkan")
        }
        rowLink(content, "Hapus semua data", "Konfirmasi ganda — tidak dapat dibatalkan") {
            Dialogs.confirm(this, "Hapus semua data?",
                "Seluruh Series, Bab, karakter, worldbuilding, dan catatan di perangkat akan dihapus. Tindakan ini tidak dapat dibatalkan.") {
                Ext.demoToast(this, "Data dihapus")
            }
        }
        noteBox(content, "Angka penggunaan ruang adalah contoh. Pembacaan nyata (StatFs/StorageManager) diaktifkan pada tahap implementasi.")
    }
}
