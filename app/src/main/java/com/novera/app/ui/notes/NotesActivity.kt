package com.novera.app.ui.notes

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.ui.adapters.NoteAdapter
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.States

/** NOTES / RESEARCH CENTER — pin, label, relasi ke bagian proyek, editor sederhana. */
class NotesActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var label = "Semua"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notes)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSearch).setOnClickListener { Ext.go(this, com.novera.app.ui.discover.SearchActivity::class.java) }
        buildChips()
        render()
    }

    private fun dip(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildChips() {
        val box = findViewById<LinearLayout>(R.id.noteChips)
        box.removeAllViews()
        val labels = mutableListOf("Semua", "Tersemat")
        world.notes.forEach { it.labels.forEach { l -> if (!labels.contains(l)) labels.add(l) } }
        labels.forEach { l ->
            val t = TextView(this)
            t.text = l
            t.setPadding(dip(13), dip(6), dip(13), dip(6))
            t.minWidth = dip(34); t.gravity = Gravity.CENTER
            t.textSize = 13f; t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
            t.setBackgroundResource(R.drawable.bg_chip)
            t.setTextColor(getColor(if (l == label) R.color.gold_text else R.color.text_secondary))
            t.setOnClickListener { label = l; buildChips(); render() }
            box.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dip(34)).apply { rightMargin = dip(8) })
        }
    }

    private fun render() {
        val body = findViewById<android.view.ViewGroup>(R.id.notesBody)
        val rv = findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvNotes)
        val state = findViewById<LinearLayout>(R.id.notesState)
        val notes = when (label) {
            "Semua" -> world.notes.sortedByDescending { it.pinned }
            "Tersemat" -> world.notes.filter { it.pinned }
            else -> world.notes.filter { label in it.labels }
        }
        if (notes.isEmpty()) {
            rv.visibility = View.GONE; state.visibility = View.VISIBLE
            States.show(state, States.empty(this, R.drawable.ic_note, "Belum ada catatan",
                "Tempat untuk ide, referensi, potongan dialog, dan daftar hal yang perlu diperiksa. Catatan bisa dihubungkan ke Series, Bab, atau karakter.",
                "+ Tambah Catatan") { Ext.go(this, NoteEditActivity::class.java) })
        } else {
            rv.visibility = View.VISIBLE; state.visibility = View.GONE
            rv.layoutManager = LinearLayoutManager(this)
            rv.adapter = NoteAdapter(notes, onDelete = { n -> confirmDelete(n) }) { nid ->
                Ext.go(this, NoteEditActivity::class.java, "nid" to nid)
            }
        }
    }

    /** v0.9.25: hapus langsung dari daftar = pindah ke Tempat Sampah, setelah konfirmasi. */
    private fun confirmDelete(note: com.novera.app.data.Note) {
        Dialogs.confirm(
            this,
            getString(R.string.note_delete_title),
            getString(R.string.note_delete_body)
        ) {
            world.deleteNote(note.id)
            android.widget.Toast.makeText(
                this,
                getString(R.string.note_deleted_to_trash),
                android.widget.Toast.LENGTH_SHORT
            ).show()
            buildChips()
            render()
        }
    }
}
