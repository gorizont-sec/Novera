package com.novera.app.ui.settings

import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.novera.app.BuildConfig
import com.novera.app.R
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext

/** ABOUT / HELP — logo, versi, deskripsi, FAQ, dukungan (placeholder), Terms/Privacy. */
class AboutActivity : SimpleSettingsActivity() {
    override val titleText get() = getString(R.string.title_about)
    override fun build(content: android.widget.LinearLayout) {
        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        // Logo resmi Novera (emblem lintasan) — sama dengan splash screen & launcher,
        // bukan lagi huruf "N" polos.
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.splash_logo)
            contentDescription = getString(R.string.app_name)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(96), dp(96)))
        header.addView(TextView(this).apply {
            text = "Novera"; textSize = 24f
            setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD))
            setTextColor(getColor(R.color.text_primary)); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        header.addView(TextView(this).apply {
            text = "Build worlds. Write stories."; textSize = 12.5f
            setTextColor(getColor(R.color.gold_text)); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        header.addView(TextView(this).apply {
            // Versi selalu ikut `versionName` di app/build.gradle.kts — tidak di-hardcode.
            text = "Versi ${BuildConfig.VERSION_NAME}"; textSize = 11.5f
            setTextColor(getColor(R.color.text_tertiary)); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        content.addView(header)

        card(content, "" to getString(R.string.app_desc))

        label(content, "FAQ")
        val faqs = listOf(
            "Apakah naskahku aman tanpa internet?" to "Ya — konsep offline-first: menulis tetap berjalan dan tersimpan di perangkat. Sinkronisasi cloud baru berjalan setelah kamu menghubungkan akun.",
            "Apa bedanya Arc dan Bab?" to "Arc adalah pengelompokan alur yang memuat beberapa Bab. Isi naskah selalu ada di Bab, tidak digandakan di Arc.",
            "Apakah Season wajib?" to "Tidak. Kamu bisa menulis langsung dengan Bab di bawah Volume, atau memakai Season bila strukturnya kompleks.",
            "Bisakah karakter dipakai di banyak Volume?" to "Bisa. Character Library global tingkat Series menyimpan profil utama; setiap Volume cukup memilih karakternya, termasuk versi penampilan per Volume.")
        faqs.forEach { (q, a) ->
            rowLink(content, q, "Ketuk untuk jawaban") { Dialogs.info(this, q, a) }
        }

        label(content, "DUKUNGAN")
        rowLink(content, "Hubungi dukungan", "Belum tersedia — kanal dukungan dibuka saat rilis") {
            Ext.demoToast(this, "Kanal dukungan")
        }
        label(content, "LEGAL")
        rowLink(content, "Terms of Service", "Baca dokumen") {
            Dialogs.doc(this, getString(R.string.doc_tos_title), getString(R.string.doc_tos))
        }
        rowLink(content, "Privacy Policy", "Baca dokumen") {
            Dialogs.doc(this, getString(R.string.doc_privacy_title), getString(R.string.doc_privacy))
        }
        noteBox(content, "Lisensi & kredit: daftar pustaka open-source (Kotlin, AndroidX, Material Components) dicantumkan lengkap saat rilis implementasi.")
    }
}
