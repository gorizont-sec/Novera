package com.novera.app.ui.notes

import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.data.Note
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.safeIdOrNull

/** EDITOR CATATAN — judul, isi, pin, relasi ke Series/Bab/Karakter/World (demo). */
class NoteEditActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var nid: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_note_edit)
        nid = intent.safeIdOrNull("nid")
        val etTitle = findViewById<android.widget.EditText>(R.id.etTitle)
        val etBody = findViewById<android.widget.EditText>(R.id.etBody)
        val tvRel = findViewById<TextView>(R.id.tvRel)
        val ivPin = findViewById<ImageView>(R.id.btnPin)   // btnPin = ImageButton (subclass ImageView)
        var pinned = false
        pinnedState = pinned

        nid?.let { id ->
            world.notes.find { it.id == id }?.let { n ->
                etTitle.setText(n.title); etBody.setText(n.body); pinned = n.pinned
                tvRel.text = (if (n.labels.isNotEmpty()) "Label: ${n.labels.joinToString(", ")}\n" else "") +
                    (if (n.rel.isNotEmpty()) "Terkait: ${n.rel.joinToString(" · ")}" else "")
            }
        }

        ivPin.setColorFilter(getColor(if (pinned) R.color.gold_text else R.color.text_secondary))
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnDelete).setOnClickListener { confirmDelete() }
        findViewById<View>(R.id.btnPin).setOnClickListener {
            pinned = !pinned
            pinnedState = pinned
            ivPin.setColorFilter(getColor(if (pinned) R.color.gold_text else R.color.text_secondary))
            Ext.demoToast(this, if (pinned) "Catatan disematkan" else "Sematan dilepas")
        }
        findViewById<View>(R.id.btnLink).setOnClickListener {
            Dialogs.info(this, "Hubungkan catatan",
                "Pemilih relasi (Series / Volume / Season / Arc / Bab / karakter / worldbuilding) akan aktif pada tahap implementasi. Pada demo, relasi sudah tercantum di bawah.")
        }
        etTitle.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        // Catatan baru langsung dibuat di Room; perubahan disimpan saat keluar (onPause/onStop).
        val note = nid?.let { id -> world.notes.find { n -> n.id == id } }
            ?: world.addNote("", "", pinned)
        note.title = etTitle.text.toString()
        note.body = etBody.text.toString()
        currentNote = note
        etTitle.addTextChangedListener(simpleWatcher { note.title = it })
        etBody.addTextChangedListener(simpleWatcher { note.body = it })
    }

    private var currentNote: Note? = null

    /** v0.9.24: hapus Catatan = pindah ke Tempat Sampah, masih bisa dipulihkan. */
    private fun confirmDelete() {
        val note = currentNote
        if (note == null) {
            finish()
            return
        }
        Dialogs.confirm(
            this,
            getString(R.string.note_delete_title),
            getString(R.string.note_delete_body)
        ) {
            currentNote = null
            world.deleteNote(note.id)
            android.widget.Toast.makeText(
                this,
                getString(R.string.note_deleted_to_trash),
                android.widget.Toast.LENGTH_SHORT
            ).show()
            finish()
        }
    }

    private fun persistNote() {
        currentNote?.let { note ->
            note.pinned = pinnedState
            world.updateNote(note)
        }
    }

    override fun onPause() {
        super.onPause()
        persistNote()
    }

    override fun onStop() {
        super.onStop()
        persistNote()
    }

    private var pinnedState = false

    private fun simpleWatcher(block: (String) -> Unit) = object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: android.text.Editable?) { block(s?.toString() ?: "") }
    }
}
