package com.novera.app.ui.settings

import com.novera.app.R
import com.novera.app.data.Flags
import com.novera.app.util.Ext

/** MODE DEMO PROTOTYPE — saklar keadaan UI untuk reviewer (spesifikasi §9 Keadaan prototype). */
class DemoStateActivity : SimpleSettingsActivity() {
    override val titleText get() = getString(R.string.title_demo_state)
    override fun build(content: android.widget.LinearLayout) {
        label(content, "UJI KEADAAN")
        rowSwitch(content, "Mode pengguna baru", "Empty state di Home/Library/Characters/Notes/Volume", Flags.freshMode) {
            Flags.freshMode = it
            Ext.demoToast(this, if (it) "Mode pengguna baru aktif" else "Mode pengguna baru nonaktif")
        }
        rowSwitch(content, "Offline (perangkat)", "Banner offline + status editor berubah", Flags.offline) {
            Flags.offline = it
            Ext.demoToast(this, if (it) "Offline aktif" else "Offline nonaktif")
        }
        rowSwitch(content, "Gagal memuat", "Library menampilkan panel error + retry", Flags.failLoad) {
            Flags.failLoad = it
            Ext.demoToast(this, if (it) "Gagal memuat aktif" else "Gagal memuat nonaktif")
        }
        noteBox(content, "Keadaan lain tersedia dari alur nyata: validasi form (Login/Buat Series), dialog hapus/restore, tidak ada hasil pencarian (cari teks acak), dan tema berubah (Tampilan).", gold = true)
        noteBox(content, "Semua keadaan hanya memengaruhi UI; data mock tidak benar-benar diubah.")
    }
}
