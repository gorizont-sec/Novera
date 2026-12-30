package com.novera.app.ui.series

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.data.Series
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.safeIdOrNull

/** CREATE / EDIT SERIES — wizard form; input tidak hilang saat kembali (nilai disimpan saat mengetik). */
class CreateSeriesActivity : AppCompatActivity() {

    private val genres = mutableListOf<String>()
    private var editId: String? = null
    private var coverVariant = 0
    /** v0.9.37: jalur gambar sampul yang dipilih (null = gaya bawaan). */
    private var pendingCover: String? = null
    private lateinit var picker: com.novera.app.util.CoverImagePicker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_series)
        editId = intent.safeIdOrNull("editId")

        val etTitle = findViewById<EditText>(R.id.etTitle)
        val etDesc = findViewById<EditText>(R.id.etDesc)
        val etTags = findViewById<EditText>(R.id.etTags)
        val spLang = findViewById<Spinner>(R.id.spLang)
        val spStatus = findViewById<Spinner>(R.id.spStatus)
        val errTitle = findViewById<TextView>(R.id.errTitle)
        val tvTitle = findViewById<TextView>(R.id.tvTitle)
        val btnSubmit = findViewById<Button>(R.id.btnSubmit)

        spLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.languages))
        spStatus.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.status_project))

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        val w = NovelStore
        editId?.let { id ->
            w.seriesById(id)?.let { s ->
                tvTitle.text = getString(R.string.title_edit_series)
                btnSubmit.text = getString(R.string.btn_simpan)
                etTitle.setText(s.title); etDesc.setText(s.desc); etTags.setText(s.tags.joinToString(", "))
                genres.addAll(s.genre); coverVariant = s.cover; pendingCover = s.coverPath
            }
        }

        buildGenreChips()
        val preview = findViewById<com.novera.app.util.CoverArt>(R.id.coverPreview)
        preview.variant = coverVariant
        preview.title = etTitle.text.toString().ifBlank { "Pratinjau" }
        val btnRotate = findViewById<Button>(R.id.btnRotateCover)
        val btnUpload = findViewById<Button>(R.id.btnUpload)
        // v0.9.37: unggah gambar BENAR-BENAR bekerja — Photo Picker -> berkas di filesDir/covers ->
        // pratinjau langsung berubah -> tersimpan di kolom coverPath saat Simpan/Buat.
        picker = com.novera.app.util.CoverImagePicker(this, "cover_series") { path ->
            pendingCover = path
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
        etTitle.setOnTextChangedListener { preview.title = it.ifBlank { "Pratinjau" }; preview.invalidate() }

        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }
        btnSubmit.setOnClickListener {
            val title = etTitle.text.toString().trim()
            if (title.isEmpty()) {
                errTitle.visibility = View.VISIBLE
                etTitle.setBackgroundResource(R.drawable.bg_input_error)
                return@setOnClickListener
            }
            errTitle.visibility = View.GONE
            etTitle.setBackgroundResource(R.drawable.bg_input)
            val tags = etTags.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (editId != null) {
                w.seriesById(editId!!)?.let { s ->
                    s.title = title; s.desc = etDesc.text.toString().trim()
                    s.lang = spLang.selectedItem.toString(); s.status = statusKey(spStatus.selectedItemPosition)
                    s.tags = tags; s.genre = genres.toList(); s.cover = coverVariant
                    s.coverPath = pendingCover
                    w.update(s)
                }
                Ext.toast(this, "Metadata Series diperbarui")
            } else {
                w.createSeries(
                    title = title, genres = genres.toList(), tags = tags,
                    description = etDesc.text.toString().trim(),
                    status = statusKey(spStatus.selectedItemPosition),
                    language = spLang.selectedItem.toString(), cover = coverVariant, coverImagePath = pendingCover
                )
                Ext.toast(this, "Series dibuat")
            }
            finish()
        }
    }

    /** Belum ada gambar -> langsung pilih. Sudah ada -> tawarkan Ganti / Hapus. */
    private fun onUploadClicked(btnUpload: Button, btnRotate: Button, preview: com.novera.app.util.CoverArt) {
        if (pendingCover == null) { picker.pick(); return }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cover_pick_title)
            .setItems(arrayOf(getString(R.string.cover_pick_change), getString(R.string.cover_pick_remove))) { _, which ->
                if (which == 0) picker.pick() else {
                    picker.clear()
                    pendingCover = null
                    preview.imagePath = null; preview.invalidate()
                    refreshCoverButtons(btnUpload, btnRotate)
                }
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    /** Gambar nyata diutamakan CoverArt, jadi tombol gaya bawaan dinonaktifkan sementara. */
    private fun refreshCoverButtons(btnUpload: Button, btnRotate: Button) {
        val hasImage = pendingCover != null
        btnUpload.text = getString(if (hasImage) R.string.cover_pick_change else R.string.cover_pick)
        btnRotate.isEnabled = !hasImage
        btnRotate.alpha = if (hasImage) 0.45f else 1f
    }

    private fun buildGenreChips() {
        val box = findViewById<LinearLayout>(R.id.genreChips)
        box.removeAllViews()
        resources.getStringArray(R.array.genres).forEach { g ->
            val t = TextView(this)
            t.text = g
            t.setPadding(dip(12), dip(5), dip(12), dip(5))
            t.gravity = Gravity.CENTER
            t.textSize = 12f
            t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
            t.setBackgroundResource(R.drawable.bg_chip)
            t.setTextColor(getColor(if (g in genres) R.color.gold_text else R.color.text_secondary))
            t.setOnClickListener { if (g in genres) genres.remove(g) else genres.add(g); buildGenreChips() }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dip(30))
            lp.rightMargin = dip(8)
            box.addView(t, lp)
        }
    }

    private fun dip(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun statusKey(pos: Int) = when (pos) { 0->"ide"; 1->"perencanaan"; 3->"hiatus"; 4->"selesai"; else->"ditulis" }
}

private fun EditText.setOnTextChangedListener(block: (String) -> Unit) {
    addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: android.text.Editable?) { block(s?.toString() ?: "") }
    })
}
