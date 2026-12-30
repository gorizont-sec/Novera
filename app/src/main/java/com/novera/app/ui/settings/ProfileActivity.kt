package com.novera.app.ui.settings

import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext

/** PROFILE / ACCOUNT — avatar, nama, email tersamarkan, edit profil, kelola Google (placeholder), logout. */
class ProfileActivity : SimpleSettingsActivity() {
    override val titleText get() = getString(R.string.title_profile)

    override fun build(content: android.widget.LinearLayout) {
        val u = NovelStore.user
        val hero = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        hero.addView(TextView(this).apply {
            text = Ext.initials(u.name); textSize = 22f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.gold_ink)); setBackgroundResource(R.drawable.bg_avatar_0)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(84), dp(84)))
        hero.addView(TextView(this).apply {
            text = u.name; textSize = 19f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary)); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        hero.addView(TextView(this).apply {
            text = "pen***@novera.app"; textSize = 12.5f; setTextColor(getColor(R.color.text_tertiary))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
        hero.addView(TextView(this).apply {
            text = "Status: akun lokal (belum terhubung)"; textSize = 11f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.cyan)); setBackgroundResource(R.drawable.bg_badge_demo)
            setPadding(dp(9), dp(4), dp(9), dp(4))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        content.addView(hero)

        label(content, "AKUN")
        rowLink(content, "Edit profil", "Nama tampilan & avatar") {
            Dialogs.formSheet(this, "Edit Profil", listOf(
                Triple("Nama tampilan", u.name, false)
            )) { values ->
                val name = values[0].trim()
                if (name.isNotEmpty()) {
                    // v0.9.37: BENAR-BENAR tersimpan — Beranda, sidebar, Pengaturan, dan layar ini
                    // semuanya membaca NovelStore.user yang kini memakai ProfilePrefs.
                    com.novera.app.util.ProfilePrefs.setDisplayName(this, name)
                    Ext.toast(this, "Profil diperbarui")
                    recreate()
                }
            }
        }
        rowLink(content, "Kelola akun Google", "Belum terhubung — akun lokal tersimpan di perangkat") {
            // v0.9.37: jujur + berguna — jelaskan keadaan akun, dan kirim info akun ke notifikasi
            // bila pengguna mau (logo Novera, tanpa harus membuka aplikasi lagi).
            Dialogs.info(this, "Akun lokal",
                "Novera memakai akun lokal: seluruh naskah, karakter, dan cadangan tersimpan di perangkat ini " +
                    "tanpa server. Masuk dengan Google belum tersambung; tidak ada data yang dikirim ke mana pun.",
                posText = "Kirim info ke notifikasi") {
                com.novera.app.util.NoveraNotifications.accountInfo(this)
                Ext.toast(this, "Info akun dikirim ke notifikasi")
            }
        }
        label(content, "PENYIMPANAN AKUN")
        rowLink(content, "Backup & Cloud", "Status penyimpanan akun") {
            Ext.go(this, com.novera.app.ui.tools.BackupActivity::class.java)
        }
        rowLink(content, "Keluar akun", "Konfirmasi sebelum keluar", ) {
            Dialogs.logout(this) {
                Ext.toast(this, "Keluar")
                Ext.go(this, com.novera.app.ui.auth.LoginActivity::class.java)
                finishAffinity()
            }
        }
        noteBox(content, "Kata sandi tidak pernah ditampilkan di layar profil. Tidak ada password yang diminta, disimpan, atau ditransmisikan ke mana pun.")
    }
}
