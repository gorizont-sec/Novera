package com.novera.app.ui.series

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.data.Volume
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.safeIdOrNull
import com.novera.app.util.safeId

/** CREATE / EDIT VOLUME — cover 2:3, validasi judul, konfirmasi keluar bila ada perubahan (simulasi). */
class CreateVolumeActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var editId: String? = null
    private var sid = "s1"
    private var coverVariant = 0
    private var dirty = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_volume)
        editId = intent.safeIdOrNull("editId")
        sid = intent.safeId("sid", "s1")

        val etNo = findViewById<EditText>(R.id.etNo)
        val etTitle = findViewById<EditText>(R.id.etTitle)
        val etSyn = findViewById<EditText>(R.id.etSyn)
        val etNotes = findViewById<EditText>(R.id.etNotes)
        val spStatus = findViewById<Spinner>(R.id.spStatus)
        val errTitle = findViewById<TextView>(R.id.errTitle)
        val btnSubmit = findViewById<android.widget.Button>(R.id.btnSubmit)

        spStatus.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.status_chapter))

        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { dirty = true }
            override fun afterTextChanged(s: android.text.Editable?) {}
        }
        listOf(etNo, etTitle, etSyn, etNotes).forEach { it.addTextChangedListener(watcher) }

        editId?.let { id ->
            world.volume(id)?.let { v ->
                sid = v.seriesId
                findViewById<TextView>(R.id.tvTitle).text = "Edit Volume"
                btnSubmit.text = getString(R.string.btn_simpan)
                etNo.setText(v.no.toString()); etTitle.setText(v.title); etSyn.setText(v.synopsis)
                etNotes.setText(""); coverVariant = v.cover
                spStatus.setSelection(statusPos(v.status))
            }
        } ?: run {
            etNo.setText(world.nextNo(sid).toString())
        }
        findViewById<TextView>(R.id.tvSub).text = world.seriesById(sid)?.title ?: ""

        val preview = findViewById<com.novera.app.util.CoverArt>(R.id.coverPreview)
        preview.variant = coverVariant; preview.title = etTitle.text.toString().ifBlank { "Pratinjau" }
        findViewById<android.widget.Button>(R.id.btnRotateCover).setOnClickListener {
            coverVariant = (coverVariant + 1) % 4
            preview.variant = coverVariant; preview.title = etTitle.text.toString().ifBlank { "Pratinjau" }
            preview.invalidate()
        }
        findViewById<android.widget.Button>(R.id.btnUpload).setOnClickListener { Dialogs.coverPickerDemo(this) }
        etTitle.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { dirty = true }
            override fun afterTextChanged(s: android.text.Editable?) {
                preview.title = s?.toString()?.ifBlank { "Pratinjau" } ?: "Pratinjau"; preview.invalidate()
            }
        })

        findViewById<View>(R.id.btnCancel).setOnClickListener { exitOrClose() }
        findViewById<View>(R.id.btnBack).setOnClickListener { exitOrClose() }
        btnSubmit.setOnClickListener {
            val title = etTitle.text.toString().trim()
            if (title.isEmpty()) { errTitle.visibility = View.VISIBLE
                etTitle.setBackgroundResource(R.drawable.bg_input_error); return@setOnClickListener }
            val no = etNo.text.toString().toIntOrNull() ?: world.nextNo(sid)
            if (editId != null) {
                world.volume(editId!!)?.let { v ->
                    v.no = no; v.title = title; v.synopsis = etSyn.text.toString().trim()
                    v.status = statusKey(spStatus.selectedItemPosition); v.cover = coverVariant
                    world.update(v)
                }
                Ext.demoToast(this, "Volume diperbarui")
            } else {
                world.createVolume(sid, no, title, etSyn.text.toString().trim(),
                    statusKey(spStatus.selectedItemPosition), coverVariant)
                Ext.demoToast(this, "Volume dibuat")
            }
            finish()
        }
    }

    private fun exitOrClose() {
        if (dirty) {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Keluar tanpa menyimpan?")
                .setMessage("Ada perubahan yang belum disimpan pada Volume ini. Perubahan akan hilang bila keluar sekarang.")
                .setNegativeButton("Tetap di sini", null)
                .setPositiveButton("Keluar") { _, _ -> finish() }
                .show()
        } else finish()
    }

    private fun statusPos(k: String) = when (k) { "selesai"->3; "revisi"->2; "draft"->1; else->0 }
    private fun statusKey(pos: Int) = when (pos) { 3->"selesai"; 2->"revisi"; 1->"draft"; else->"ide" }
}
