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
    /** v0.9.37: jalur gambar sampul yang dipilih (null = gaya bawaan). */
    private var pendingCover: String? = null
    private lateinit var picker: com.novera.app.util.CoverImagePicker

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
                etNotes.setText(""); coverVariant = v.cover; pendingCover = v.coverPath
                spStatus.setSelection(statusPos(v.status))
            }
        } ?: run {
            etNo.setText(world.nextNo(sid).toString())
        }
        findViewById<TextView>(R.id.tvSub).text = world.seriesById(sid)?.title ?: ""

        val preview = findViewById<com.novera.app.util.CoverArt>(R.id.coverPreview)
        preview.variant = coverVariant; preview.title = etTitle.text.toString().ifBlank { "Pratinjau" }
        val btnRotate = findViewById<android.widget.Button>(R.id.btnRotateCover)
        val btnUpload = findViewById<android.widget.Button>(R.id.btnUpload)
        // v0.9.37: unggah gambar BENAR-BENAR bekerja (Photo Picker -> filesDir/covers -> pratinjau
        // langsung -> tersimpan di coverPath saat Simpan/Buat).
        picker = com.novera.app.util.CoverImagePicker(this, "cover_volume") { path ->
            pendingCover = path; dirty = true
            preview.imagePath = path; preview.invalidate()
            refreshCoverButtons(btnUpload, btnRotate)
        }
        picker.restore(pendingCover)
        preview.imagePath = pendingCover
        refreshCoverButtons(btnUpload, btnRotate)
        btnRotate.setOnClickListener {
            coverVariant = (coverVariant + 1) % 4
            preview.variant = coverVariant; preview.title = etTitle.text.toString().ifBlank { "Pratinjau" }
            preview.invalidate()
        }
        btnUpload.setOnClickListener { onUploadClicked(btnUpload, btnRotate, preview) }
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
                    v.coverPath = pendingCover
                    world.update(v)
                }
                Ext.toast(this, "Volume diperbarui")
            } else {
                world.createVolume(sid, no, title, etSyn.text.toString().trim(),
                    statusKey(spStatus.selectedItemPosition), coverVariant, coverImagePath = pendingCover)
                Ext.toast(this, "Volume dibuat")
            }
            finish()
        }
    }

    /** Belum ada gambar -> langsung pilih. Sudah ada -> tawarkan Ganti / Hapus. */
    private fun onUploadClicked(btnUpload: android.widget.Button, btnRotate: android.widget.Button, preview: com.novera.app.util.CoverArt) {
        if (pendingCover == null) { picker.pick(); return }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cover_pick_title)
            .setItems(arrayOf(getString(R.string.cover_pick_change), getString(R.string.cover_pick_remove))) { _, which ->
                if (which == 0) picker.pick() else {
                    picker.clear()
                    pendingCover = null; dirty = true
                    preview.imagePath = null; preview.invalidate()
                    refreshCoverButtons(btnUpload, btnRotate)
                }
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    /** Gambar nyata diutamakan CoverArt, jadi tombol gaya bawaan dinonaktifkan sementara. */
    private fun refreshCoverButtons(btnUpload: android.widget.Button, btnRotate: android.widget.Button) {
        val hasImage = pendingCover != null
        btnUpload.text = getString(if (hasImage) R.string.cover_pick_change else R.string.cover_pick)
        btnRotate.isEnabled = !hasImage
        btnRotate.alpha = if (hasImage) 0.45f else 1f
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
