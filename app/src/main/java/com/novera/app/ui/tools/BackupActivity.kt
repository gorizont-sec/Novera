package com.novera.app.ui.tools

import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import android.util.TypedValue
import com.google.android.material.materialswitch.MaterialSwitch
import com.novera.app.R
import com.novera.app.util.BackupPrefs
import com.novera.app.util.BackupRunner
import com.novera.app.util.BackupScheduler
import com.novera.app.util.Ext
import com.novera.app.util.LibraryArchive
import com.novera.app.util.LibraryFolder
import com.novera.app.util.NoveraBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date

/**
 * CADANGAN & CLOUD (v0.9.35 — dibangun ulang, NYATA bukan simulasi).
 *
 * - Folder penyimpanan SAF ditampilkan dengan status izin nyata + tombol ganti.
 * - Auto-backup ON/OFF + frekuensi (15 mnt…Mingguan + Manual saja) — setiap
 *   perubahan TERSIMPAN dan langsung MENYUSUN ULANG WorkManager.
 * - Retensi otomatis (5/10/20/30/Tanpa batas) — hanya menyentuh `*_auto.zip`.
 * - "Backup hanya saat berubah" + "Backup cepat saat menulis (5/10/15 menit)".
 * - Backup Now: ZIP manual nyata ke folder, lalu status & daftar langsung segar.
 * - Daftar cadangan: ZIP nyata di folder dengan badge AUTO/MANUAL + aksi
 *   Restore / Inspect / Share / Delete (meniru Manajemen Berkas).
 * - Google Drive: masih belum tersambung — status dinyatakan jujur, tidak ada
 *   tombol "Hubungkan" palsu.
 */
class BackupActivity : AppCompatActivity() {

    private var busy = false

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        LibraryFolder.set(this, uri)
        BackupScheduler.schedule(this)
        renderStatus()
        renderList()
        Ext.toast(this, getString(R.string.files_folder_ok, LibraryFolder.name))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_backup)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        val swAuto = findViewById<MaterialSwitch>(R.id.swAuto)
        val swOnlyChanged = findViewById<MaterialSwitch>(R.id.swOnlyChanged)
        val swEditQuick = findViewById<MaterialSwitch>(R.id.swEditQuick)
        val prefs = BackupPrefs.get(this)
        swAuto.isChecked = prefs.autoEnabled
        swOnlyChanged.isChecked = prefs.onlyWhenChanged
        swEditQuick.isChecked = prefs.editQuickBackup

        swAuto.setOnCheckedChangeListener { _, checked ->
            BackupPrefs.save(this, autoEnabled = checked)
            renderStatus()
        }
        swOnlyChanged.setOnCheckedChangeListener { _, checked ->
            BackupPrefs.save(this, onlyWhenChanged = checked)
        }
        swEditQuick.setOnCheckedChangeListener { _, checked ->
            val next = BackupPrefs.save(this, editQuickBackup = checked)
            findViewById<View>(R.id.rowEditMin).visibility =
                if (checked && next.editBackupMinutes > 0) View.VISIBLE else View.GONE
        }

        findViewById<View>(R.id.rowFreq).setOnClickListener { chooseFrequency() }
        findViewById<View>(R.id.rowRetention).setOnClickListener { chooseRetention() }
        findViewById<View>(R.id.rowEditMin).setOnClickListener { chooseEditMinutes() }
        findViewById<View>(R.id.btnChangeFolder).setOnClickListener { pickFolder.launch(null) }
        findViewById<View>(R.id.btnBackupNow).setOnClickListener { backupNow() }

        renderStatus()
        renderList()
    }

    override fun onResume() {
        super.onResume()
        renderStatus()
        renderList()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------- status

    private fun renderStatus() {
        val prefs = BackupPrefs.get(this)
        val tvFolder = findViewById<TextView>(R.id.tvFolder)
        val badge = findViewById<TextView>(R.id.badgeFolder)
        val icFolder = findViewById<ImageView>(R.id.icFolder)
        val valid = LibraryFolder.isSet && BackupRunner.folderValid(this)
        tvFolder.text = if (LibraryFolder.isSet) LibraryFolder.name else getString(R.string.files_folder_unset)
        when {
            !LibraryFolder.isSet -> {
                badge.text = getString(R.string.bk_folder_unset); badge.setTextColor(getColor(R.color.warning))
                badge.setBackgroundResource(R.drawable.bg_badge_revisi)
                icFolder.setImageResource(R.drawable.ic_folder); icFolder.setColorFilter(getColor(R.color.warning))
            }
            !valid -> {
                badge.text = getString(R.string.bk_folder_revoke); badge.setTextColor(getColor(R.color.error))
                badge.setBackgroundResource(R.drawable.bg_badge_draft)
                icFolder.setImageResource(R.drawable.ic_alert); icFolder.setColorFilter(getColor(R.color.error))
            }
            else -> {
                badge.text = getString(R.string.bk_folder_ok); badge.setTextColor(getColor(R.color.gold_ink))
                badge.setBackgroundResource(R.drawable.bg_badge_selesai)
                icFolder.setImageResource(R.drawable.ic_folder); icFolder.setColorFilter(getColor(R.color.gold))
            }
        }
        findViewById<TextView>(R.id.tvLast).text =
            if (prefs.lastBackupEpochMs > 0) getString(
                R.string.bk_last_line,
                DateFormat.format("d MMM yyyy · HH:mm", Date(prefs.lastBackupEpochMs)).toString(),
                LibraryArchive.sizeLabel(prefs.lastBackupSizeBytes),
                if (BackupPrefs.lastBackupMode(this) == BackupPrefs.BackupMode.AUTO) "AUTO" else "MANUAL"
            ) else getString(R.string.bk_last_none)
        findViewById<TextView>(R.id.tvSchedule).text =
            if (prefs.autoEnabled && prefs.freq != BackupPrefs.Freq.MANUAL) {
                getString(R.string.bk_next_line, prefs.freq.label)
            } else getString(R.string.bk_next_manual)
        findViewById<TextView>(R.id.tvSize).text = getString(R.string.bk_zip_stats_hint)
        findViewById<TextView>(R.id.tvFreq).text = prefs.freq.label
        findViewById<TextView>(R.id.tvRetention).text = retentionLabel(prefs.retentionCount)
        findViewById<TextView>(R.id.tvEditMin).text = editMinLabel(prefs.editBackupMinutes)
        findViewById<View>(R.id.rowEditMin).visibility =
            if (prefs.editQuickBackup && prefs.editBackupMinutes > 0) View.VISIBLE else View.GONE
    }

    private fun retentionLabel(v: Int): String = when (v) {
        0 -> getString(R.string.bk_retention_unlimited)
        else -> getString(R.string.bk_retention_n, v)
    }

    private fun editMinLabel(v: Int): String = when (v) {
        0 -> getString(R.string.bk_editmin_off)
        else -> getString(R.string.bk_editmin_n, v)
    }

    // ----------------------------------------------------------- pilihan

    private fun chooseFrequency() {
        val freqs = BackupPrefs.Freq.entries
        val labels = freqs.map { it.label }.toTypedArray()
        val current = BackupPrefs.get(this).freq
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.bk_freq_title)
            .setSingleChoiceItems(labels, freqs.indexOf(current)) { dialog, which ->
                BackupPrefs.save(this, freq = freqs[which])
                dialog.dismiss()
                renderStatus()
                Ext.toast(this, getString(R.string.bk_freq_saved, freqs[which].label))
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    private fun chooseRetention() {
        val options = listOf(5, 10, 20, 30, 0)
        val labels = options.map { retentionLabel(it) }.toTypedArray()
        val current = BackupPrefs.get(this).retentionCount
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.bk_retention_title)
            .setSingleChoiceItems(labels, options.indexOf(current)) { dialog, which ->
                BackupPrefs.save(this, retentionCount = options[which])
                dialog.dismiss()
                renderStatus()
                Ext.toast(this, getString(R.string.bk_retention_saved, labels[which]))
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    private fun chooseEditMinutes() {
        val options = listOf(5, 10, 15)
        val labels = options.map { getString(R.string.bk_editmin_n, it) }.toTypedArray()
        val current = BackupPrefs.get(this).editBackupMinutes
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.bk_editmin_title)
            .setSingleChoiceItems(labels, options.indexOf(current).takeIf { it >= 0 } ?: 0) { dialog, which ->
                BackupPrefs.save(this, editBackupMinutes = options[which])
                dialog.dismiss()
                renderStatus()
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    // ------------------------------------------------------- Backup Now

    private fun backupNow() {
        if (busy) return
        if (!LibraryFolder.isSet) { pickFolder.launch(null); return }
        if (!BackupRunner.folderValid(this)) {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bk_folder_revoke_title)
                .setMessage(R.string.bk_folder_revoke_body)
                .setPositiveButton(R.string.bk_change_folder) { _, _ -> pickFolder.launch(null) }
                .setNegativeButton(R.string.btn_batal, null)
                .show()
            return
        }
        busy = true
        Ext.toast(this, getString(R.string.bk_running))
        lifecycleScope.launch(Dispatchers.IO) {
            val result = BackupRunner.runBackup(this@BackupActivity, BackupPrefs.BackupMode.MANUAL)
            withContext(Dispatchers.Main) {
                busy = false
                result.fold(
                    onSuccess { (name, size) ->
                        Ext.toast(this@BackupActivity, getString(R.string.bk_backup_ok, name, LibraryArchive.sizeLabel(size)))
                        renderStatus()
                        renderList()
                    },
                    onFailure { Ext.toast(this@BackupActivity, getString(R.string.files_export_fail)) }
                )
            }
        }
    }

    // -------------------------------------------------------- daftar ZIP

    private fun renderList() {
        val box = findViewById<LinearLayout>(R.id.listBackups)
        box.removeAllViews()
        lifecycleScope.launch(Dispatchers.IO) {
            val files = runCatching { BackupRunner.listBackups(this@BackupActivity) }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                box.removeAllViews()
                if (files.isEmpty()) {
                    box.addView(TextView(this@BackupActivity).apply {
                        text = getString(R.string.bk_zip_empty_hint)
                        textSize = 12f
                        setTextColor(getColor(R.color.text_tertiary))
                        setPadding(dp(4), dp(8), dp(4), dp(8))
                    })
                    return@withContext
                }
                files.take(12).forEach { f ->
                    box.addView(rowFor(f))
                }
            }
        }
    }

    private fun rowFor(f: NoveraBackup.BackupFile): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(8), dp(12))
            setBackgroundResource(R.drawable.bg_card)
            isClickable = true; isFocusable = true
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                foreground = ContextCompat.getDrawable(this@BackupActivity, tv.resourceId)
            }
        }
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_archive)
            setColorFilter(getColor(R.color.gold_text))
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(10) }
        })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = f.name
            textSize = 12.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        col.addView(TextView(this).apply {
            text = buildString {
                if (f.epochMs > 0) append(DateFormat.format("d MMM yyyy · HH:mm", Date(f.epochMs)))
                append(" · ").append(LibraryArchive.sizeLabel(f.sizeBytes))
            }
            textSize = 11f
            setTextColor(getColor(R.color.text_tertiary))
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = if (f.mode == BackupPrefs.BackupMode.AUTO) "AUTO" else "MANUAL"
            textSize = 9.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.gold_ink))
            setBackgroundResource(R.drawable.bg_badge_selesai)
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(8)
        })
        row.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_more)
            setColorFilter(getColor(R.color.text_secondary))
            background = null
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
            contentDescription = getString(R.string.cd_more)
            setOnClickListener { v -> zipMenu(v, f.name) }
        })
        row.setOnClickListener { v -> zipMenu(v, f.name) }
        return row
    }

    private fun zipMenu(anchor: View, name: String) {
        val pm = androidx.appcompat.widget.PopupMenu(this, anchor)
        pm.menu.add(R.string.bk_zip_restore).setOnMenuItemClickListener {
            com.novera.app.ui.files.RestoreOffer.restoreZip(this, BackupRunner.documentUriOf(name)) { renderList() }
            true
        }
        pm.menu.add(R.string.bk_zip_share).setOnMenuItemClickListener {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { BackupRunner.listBackups(this@BackupActivity) }.getOrDefault(emptyList())
                val ok = BackupRunner.shareBackup(this@BackupActivity, name)
                withContext(Dispatchers.Main) { if (!ok) Ext.toast(this@BackupActivity, getString(R.string.bk_share_fail)) }
            }
            true
        }
        pm.menu.add(R.string.bk_zip_delete).setOnMenuItemClickListener {
            com.novera.app.util.Dialogs.confirm(this, getString(R.string.bk_zip_delete),
                getString(R.string.bk_zip_delete_body, name)) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val ok = BackupRunner.deleteBackup(this@BackupActivity, name)
                    withContext(Dispatchers.Main) {
                        Ext.toast(this@BackupActivity, if (ok) getString(R.string.bk_zip_deleted) else getString(R.string.bk_zip_delete_fail))
                        renderStatus()
                        renderList()
                    }
                }
            }
            true
        }
        pm.show()
    }
}
