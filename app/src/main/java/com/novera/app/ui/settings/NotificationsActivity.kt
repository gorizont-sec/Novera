package com.novera.app.ui.settings

import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.novera.app.R
import com.novera.app.push.TopicSubscriber
import com.novera.app.util.NoveraNotifications
import com.novera.app.util.States
import java.util.Date

/**
 * NOTIFIKASI (v0.9.39 — pengaturan lengkap sistem hybrid):
 * - status izin + tombol minta izin (Android 13+) / buka pengaturan sistem;
 * - saklar per kategori: Sapaan & Hari Spesial, Update Aplikasi, Pengingat Menulis & Kangen,
 *   Pengumuman Online (FCM) — semuanya dipakai nyata oleh NotificationDispatcher;
 * - Jam tenang (aktif/nonaktif + jam mulai/selesai);
 * - tombol Uji Notifikasi Lokal (contoh nyata dari builder, dedupe asli tidak tersentuh);
 * - info Ketahanan latar belakang & baterai (membuka pengaturan baterai perangkat);
 * - Aktivitas terbaru dari kejadian nyata.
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
            NoveraNotifications.greetingsEnabled(this)) { NoveraNotifications.setGreetingsEnabled(this, it); syncTopics() }
        rowSwitch(content, getString(R.string.notif_toggle_updates), getString(R.string.notif_toggle_updates_sub),
            NoveraNotifications.updatesEnabled(this)) { NoveraNotifications.setUpdatesEnabled(this, it); syncTopics() }
        rowSwitch(content, getString(R.string.notif_toggle_reminders), getString(R.string.notif_toggle_reminders_sub),
            NoveraNotifications.remindersEnabled(this)) { NoveraNotifications.setRemindersEnabled(this, it) }
        rowSwitch(content, getString(R.string.notif_toggle_announcements), getString(R.string.notif_toggle_announcements_sub),
            NoveraNotifications.announcementsEnabled(this)) { NoveraNotifications.setAnnouncementsEnabled(this, it); syncTopics() }

        label(content, getString(R.string.notif_quiet_title))
        rowSwitch(content, getString(R.string.notif_quiet_title), getString(R.string.notif_quiet_sub),
            NoveraNotifications.quietEnabled(this)) { NoveraNotifications.setQuietEnabled(this, it) }
        content.addView(quietRangeRow(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        label(content, getString(R.string.notif_group_tools))
        rowLink(content, getString(R.string.notif_test_button), getString(R.string.notif_test_body)) {
            NoveraNotifications.postTest(this)
            android.widget.Toast.makeText(this, getString(R.string.notif_test_done), android.widget.Toast.LENGTH_SHORT).show()
        }
        rowLink(content, getString(R.string.notif_battery_title), getString(R.string.notif_battery_sub)) {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure {
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
        noteBox(content, getString(if (TopicSubscriber.isFirebaseAvailable(this)) R.string.notif_fcm_status_on else R.string.notif_fcm_status_off))

        label(content, getString(R.string.notif_activity_title))
        content.addView(TextView(this).apply {
            text = getString(R.string.notif_activity_clear); textSize = 12.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.string.gold_text)); minHeight = dp(40); gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { clearLog() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        renderLog()
        noteBox(content, getString(R.string.notif_note))
    }

    /** Baris jam tenang: menampilkan rentang & membuka pemilih jam sederhana. */
    private fun quietRangeRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = getDrawable(R.drawable.bg_card); setPadding(dp(16), dp(12), dp(12), dp(12))
            isClickable = true; isFocusable = true
            foreground = getDrawable(R.drawable.bg_btn_soft)?.apply { alpha = 0 }
        }
        val tv = TextView(this).apply {
            textSize = 13f; setTextColor(getColor(R.color.text_secondary))
            text = this@NotificationsActivity.getString(R.string.notif_quiet_range, NoveraNotifications.quietStart(this@NotificationsActivity), NoveraNotifications.quietEnd(this@NotificationsActivity))
        }
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_right); setColorFilter(getColor(R.color.text_tertiary))
            layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
        })
        row.setOnClickListener {
            pickHour(getString(R.string.notif_quiet_pick_start), NoveraNotifications.quietStart(this@NotificationsActivity)) { start ->
                pickHour(getString(R.string.notif_quiet_pick_end), NoveraNotifications.quietEnd(this@NotificationsActivity)) { end ->
                    NoveraNotifications.setQuietRange(this@NotificationsActivity, start, end)
                    tv.text = getString(R.string.notif_quiet_range, start, end)
                }
            }
        }
        return row
    }

    /** Pemilih jam 0–23 (MaterialAlertDialog setItems — tanpa widget tambahan). */
    private fun pickHour(title: String, current: Int, onPicked: (Int) -> Unit) {
        val hours = (0..23).map { String.format(java.util.Locale.ROOT, "%02d:00", it) }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setSingleChoiceItems(hours.toTypedArray(), current) { d, which -> d.dismiss(); onPicked(which) }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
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
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 4100)
                } else {
                    startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
    }

    private fun syncTopics() {
        // Sinkron langganan FCM topic sesuai saklar; tanpa Firebase → no-op diam-diam.
        runCatching { TopicSubscriber.sync(applicationContext) }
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
