package com.novera.app.ui.tools

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.util.Ext
import android.os.Bundle

/** IMPORT / EXPORT CENTER — desain alur; eksekusi file nyata di tahap engineering. Semua berlabel Demo. */
class ImportExportActivity : AppCompatActivity() {

    private var tab = 0 // 0 export, 1 import
    private var fmtIdx = 2 // DOCX default
    private val fmts = listOf("TXT", "MD", "DOCX", "PDF")
    private var scopeVol = true // true: Volume 01, false: seluruh Series

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_import_export)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        val segExport = findViewById<TextView>(R.id.segExport)
        val segImport = findViewById<TextView>(R.id.segImport)
        fun renderTab() {
            segExport.setBackgroundResource(if (tab == 0) R.drawable.bg_btn_primary else R.drawable.bg_btn_soft)
            segExport.setTextColor(getColor(if (tab == 0) R.color.gold_ink else R.color.text_primary))
            segImport.setBackgroundResource(if (tab == 1) R.drawable.bg_btn_primary else R.drawable.bg_btn_soft)
            segImport.setTextColor(getColor(if (tab == 1) R.color.gold_ink else R.color.text_primary))
            findViewById<View>(R.id.exportBlock).visibility = if (tab == 0) View.VISIBLE else View.GONE
            findViewById<View>(R.id.importBlock).visibility = if (tab == 1) View.VISIBLE else View.GONE
        }
        segExport.setOnClickListener { tab = 0; renderTab() }
        segImport.setOnClickListener { tab = 1; renderTab() }
        renderTab()

        val w = NovelStore
        fun renderScope() {
            // Basis data lokal tidak di-seed otomatis: Series bisa kosong. Jangan panggil first().
            val firstSeries = w.series.firstOrNull()
            findViewById<TextView>(R.id.tvScope).text = when {
                firstSeries == null -> "Belum ada Series — buat Series dulu sebelum mengekspor."
                scopeVol -> "The Infinite Chronicle → Volume 01 — The Beginning (5 dokumen)"
                else -> "The Infinite Chronicle — seluruh Series (2 Volume, 5 dokumen)"
            }
            findViewById<TextView>(R.id.tvFileName).text = if (firstSeries == null) "—"
                else "${firstSeries.title.replace(" ", "-")}_${if (scopeVol) "Vol-01" else "Series"}.${fmts[fmtIdx].lowercase()}"
            findViewById<View>(R.id.btnChangeScope).isEnabled = firstSeries != null
            findViewById<View>(R.id.btnExport).isEnabled = firstSeries != null
        }
        findViewById<View>(R.id.btnChangeScope).setOnClickListener {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setTitle("Cakupan ekspor")
                .setItems(arrayOf("Volume 01 — The Beginning", "Seluruh Series")) { _, which ->
                    scopeVol = which == 0; renderScope()
                }.show()
        }
        renderScope()

        // chips format (EPUB = direncanakan)
        val chips = findViewById<LinearLayout>(R.id.fmtChips)
        fun renderChips() {
            chips.removeAllViews()
            val dip = (resources.displayMetrics.density)
            fun chip(label: String, idx: Int, planned: Boolean = false) {
                val t = TextView(this)
                t.text = if (planned) "$label · Direncanakan" else label
                t.setPadding((13 * dip).toInt(), (6 * dip).toInt(), (13 * dip).toInt(), (6 * dip).toInt())
                t.gravity = Gravity.CENTER
                t.textSize = 12.5f; t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
                t.setBackgroundResource(R.drawable.bg_chip)
                t.setTextColor(getColor(if (idx == fmtIdx && !planned) R.color.gold_text else R.color.text_secondary))
                t.setOnClickListener {
                    if (planned) Ext.demoToast(this, "EPUB direncanakan — menunggu konfirmasi engineering")
                    else { fmtIdx = idx; renderChips(); renderScope() }
                }
                chips.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = (8 * dip).toInt() })
            }
            fmts.forEachIndexed { i, f -> chip(f, i) }
            chip("EPUB", -1, planned = true)
        }
        renderChips()

        findViewById<View>(R.id.btnExport).setOnClickListener {
            val progress = LinearProgressIndicator(this)
            val dlg = MaterialAlertDialogBuilder(this)
                .setTitle("Mengekspor…")
                .setView(progress).setCancelable(false).create()
            dlg.show()
            var p = 0
            val h = android.os.Handler(android.os.Looper.getMainLooper())
            val r = object : Runnable {
                override fun run() {
                    p += 25; progress.progress = p
                    if (p >= 100) {
                        dlg.dismiss()
                        com.google.android.material.dialog.MaterialAlertDialogBuilder(this@ImportExportActivity)
                            .setTitle("Ekspor selesai")
                            .setMessage("Berkas \u201c${findViewById<TextView>(R.id.tvFileName).text}\u201d belum ditulis ke penyimpanan pada versi ini.")
                            .setPositiveButton("Tutup", null).show()
                    } else h.postDelayed(this, 350)
                }
            }
            h.postDelayed(r, 350)
        }

        findViewById<View>(R.id.btnImport).setOnClickListener {
            Ext.demoToast(this, "Pemilih file perangkat (SAF) aktif pada tahap implementasi")
            findViewById<TextView>(R.id.tvImportFile).text = "naskah-impor.docx (contoh)"
        }
    }
}
