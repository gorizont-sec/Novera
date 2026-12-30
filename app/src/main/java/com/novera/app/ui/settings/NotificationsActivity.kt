package com.novera.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.novera.app.R
import com.novera.app.util.NoveraNotifications
import com.novera.app.util.States
import java.util.Date

/**
 * NOTIFIKASI (v0.9.37 — pengaturan NYATA, bukan "activity center simulasi").
 *
 * - Status izin notifikasi sistem + tombol membuka pengaturan aplikasi bila dimatikan.
 * - Saklar kategori yang BENAR-BENAR dipakai [NoveraNotifications]/[com.novera.app.util.UpdateNotifications]:
 *   Info & tips, Cadangan, Pembaruan — tersimpan persisten.
 * - Daftar "Aktivitas terbaru" berisi kejadian nyata (sambutan, auto-backup, update) yang
 *   dicatat saat notifikasi dikirim; tombol bersihkan menghapus riwayat.
 */
class NotificationsActivity : SimpleSettingsActivity() {
    override val titleText get() = getString(R.string.title_notifications)

    private lateinit var listBox: LinearLayout
    private lateinit var statusCard: LinearLayout

    override fun build(content: LinearLayout) {
        NoveraNotifications.ensureChannels(this)
        statusCard = LinearLayout(this).also { content.addView(it, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
        refreshStatus()

        label(content, getString(R.string.notif_group_categories))
        rowSwitch(content, getString(R.string.notif_toggle_info), getString(R.string.notif_toggle_info_sub),
            NoveraNotifications.infoEnabled(this)) { NoveraNotifications.setInfoEnabled(this, it) }
        rowSwitch(content, getString(R.string.notif_toggle_backup), getString(R.string.notif_toggle_backup_sub),
            NoveraNotifications.backupEnabled(this)) { NoveraNotifications.setBackupEnabled(this, it) }
        rowSwitch(content, getString(R.string.notif_toggle_updates), getString(R.string.notif_toggle_updates_sub),
            NoveraNotifications.updatesEnabled(this)) { NoveraNotifications.setUpdatesEnabled(this, it) }

        label(content, getString(R.string.notif_activity_title))
        content.addView(TextView(this).apply {
            text = getString(R.string.notif_activity_clear); textSize = 12.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.gold_text)); minHeight = dp(40); gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { clearLog() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        renderLog()
        noteBox(content, getString(R.string.notif_note))
    }

    override fun onResume() {
        super.onResume()
        if (::statusCard.isInitialized) refreshStatus()
    }

    private fun refreshStatus() {
        statusCard.removeAllViews()
        val granted = NoveraNotifications.canPost(this)
        noteBox(statusCard, getString(if (granted) R.string.notif_status_on else R.string.notif_status_off), gold = !granted)
        if (!granted) {
            rowLink(statusCard, getString(R.string.notif_open_system), getString(R.string.notif_open_system_sub)) {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    private fun clearLog() {
        getSharedPreferences("novera_notifications", MODE_PRIVATE).edit().remove("activity_log").apply()
        renderLog()
    }

    private fun renderLog() {
        listBox.removeAllViews()
        val events = NoveraNotifications.readLog(this)
        if (events.isEmpty()) {
            listBox.addView(States.empty(this, R.drawable.ic_bell,
                getString(R.string.notif_activity_empty), getString(R.string.notif_activity_empty_sub)))
            return
        }
        events.forEach { e ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = getDrawable(R.drawable.bg_card)
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }
            row.addView(TextView(this).apply {
                text = e.title; textSize = 13.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.text_primary))
            })
            row.addView(TextView(this).apply {
                text = e.body; textSize = 12f; setTextColor(getColor(R.color.text_secondary))
                setPadding(0, dp(2), 0, dp(2))
            })
            row.addView(TextView(this).apply {
                text = DateFormat.format("d MMM yyyy · HH:mm", Date(e.time)).toString()
                textSize = 10.5f; setTextColor(getColor(R.color.text_tertiary))
            })
            listBox.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        }
    }
}
