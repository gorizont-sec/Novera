package com.novera.app.ui.settings

import com.novera.app.R
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext

/** PRIVASI & KEAMANAN — kunci aplikasi (desain), ekspor data, dokumentasi. */
class PrivacyActivity : SimpleSettingsActivity() {
    override val titleText get() = getString(R.string.title_privacy)
    private var locked = false
    override fun build(content: android.widget.LinearLayout) {
        label(content, "KEAMANAN")
        rowSwitch(content, "Kunci aplikasi", "PIN/biometrik — desain alur, implementasi menyusul", locked) {
            locked = it
            Ext.demoToast(this, if (it) "Kunci aplikasi aktif" else "Kunci aplikasi nonaktif")
        }
        label(content, "DATA KAMU")
        rowLink(content, "Ekspor seluruh data", "Melalui Import/Export") {
            Ext.go(this, com.novera.app.ui.tools.ImportExportActivity::class.java)
        }
        rowLink(content, "Terms of Service", "Baca dokumen") {
            Dialogs.doc(this, getString(R.string.doc_tos_title), getString(R.string.doc_tos))
        }
        rowLink(content, "Privacy Policy", "Baca dokumen") {
            Dialogs.doc(this, getString(R.string.doc_privacy_title), getString(R.string.doc_privacy))
        }
        noteBox(content, "Prinsip: naskah tersimpan di perangkat (offline-first). Tidak ada data yang diunggah sebelum kamu mengaktifkan backup cloud — dan prototype ini sama sekali tidak mengunggah apa pun.")
    }
}
