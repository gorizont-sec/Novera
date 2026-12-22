package com.novera.app.ui.tools

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.materialswitch.MaterialSwitch
import com.novera.app.R
import com.novera.app.data.BackupState
import com.novera.app.data.NovelStore
import com.novera.app.ui.adapters.BackupAdapter
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext

/**
 * BACKUP & CLOUD CENTER — seluruh status adalah SIMULASI.
 * Jangan pernah menampilkan "Drive terhubung" atau "Backup berhasil" sebagai status nyata.
 */
class BackupActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_backup)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        val spFreq = findViewById<Spinner>(R.id.spFreq)
        spFreq.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.backup_freq))
        spFreq.setSelection(BackupState.freqIdx)

        val swAuto = findViewById<MaterialSwitch>(R.id.swAuto)
        val swWifi = findViewById<MaterialSwitch>(R.id.swWifi)
        swAuto.isChecked = BackupState.auto; swWifi.isChecked = BackupState.wifiOnly
        swAuto.setOnCheckedChangeListener { _, c -> BackupState.auto = c }
        swWifi.setOnCheckedChangeListener { _, c -> BackupState.wifiOnly = c }

        val badge = findViewById<TextView>(R.id.badgeDrive)
        val tvStatus = findViewById<TextView>(R.id.tvDriveStatus)
        val icDrive = findViewById<ImageView>(R.id.icDrive)
        val btnConnect = findViewById<TextView>(R.id.btnConnect)
        fun renderState() {
            if (BackupState.connected) {
                tvStatus.text = "Google Drive — Terhubung"
                badge.text = "Lokal"; badge.setTextColor(getColor(R.color.cyan))
                badge.setBackgroundResource(R.drawable.bg_badge_demo)
                icDrive.setImageResource(R.drawable.ic_cloud)
                btnConnect.text = "Putuskan"
            } else {
                tvStatus.text = "Google Drive — Belum terhubung"
                badge.text = getString(R.string.demo_belum_terhubung)
                badge.setTextColor(getColor(R.color.warning))
                badge.setBackgroundResource(R.drawable.bg_badge_revisi)
                icDrive.setImageResource(R.drawable.ic_cloud_off)
                btnConnect.text = "Hubungkan akun Google"
            }
            findViewById<TextView>(R.id.tvLast).text = BackupState.last
            findViewById<TextView>(R.id.tvSize).text = BackupState.size
        }
        renderState()

        btnConnect.setOnClickListener {
            if (!BackupState.connected) {
                Dialogs.info(this, "Hubungkan Google Drive",
                    "Sinkronisasi Google Drive belum aktif di versi ini. Tidak ada kredensial yang diminta atau disimpan.") {
                    renderState()
                }
            } else {
                BackupState.connected = false
                Ext.demoToast(this, "Drive diputus")
                renderState()
            }
        }

        findViewById<View>(R.id.btnBackupNow).setOnClickListener {
            Ext.demoToast(this, "Backup berjalan…")
            btnConnect.postDelayed({
                val entry = com.novera.app.data.BackupEntry("Hari ini · ${android.text.format.DateFormat.format("HH.mm", System.currentTimeMillis())}",
                    "4,3 MB", "Manual")
                BackupState.history.add(0, entry)
                BackupState.last = entry.whenStr
                BackupState.size = "4,3 MB"
                renderState()
                renderHistory()
                Ext.demoToast(this, "Backup selesai — 4,3 MB")
            }, 1200)
        }

        renderHistory()
    }

    private fun renderHistory() {
        val rv = findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvHistory)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = BackupAdapter(BackupState.history.toList()) { idx ->
            val e = BackupState.history[idx]
            Dialogs.confirm(this, "Restore dari backup?",
                "Data lokal akan ditimpa dengan backup \u201c${e.whenStr}\u201d (${e.size}). Tindakan ini dapat memengaruhi data yang belum dibackup.",
                "Restore", danger = true) {
                Ext.demoToast(this, "Restore selesai")
            }
        }
    }
}
