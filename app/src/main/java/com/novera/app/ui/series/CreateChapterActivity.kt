package com.novera.app.ui.series

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.ChKind
import com.novera.app.data.Chapter
import com.novera.app.data.NovelStore
import com.novera.app.ui.editor.EditorActivity
import com.novera.app.util.Ext
import com.novera.app.util.safeIdOrNull
import com.novera.app.util.safeId

/** CREATE / EDIT CHAPTER — setelah dibuat langsung diarahkan ke editor (alur: buat → menulis). */
class CreateChapterActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var editId: String? = null
    private var vid = "v1"
    private var kind = ChKind.BAB

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_chapter)
        editId = intent.safeIdOrNull("editId")
        vid = intent.safeId("vid", "v1")
        kind = when (intent.safeIdOrNull("kind")) { "prolog" -> ChKind.PROLOG; "epilog" -> ChKind.EPILOG; else -> ChKind.BAB }

        val etNo = findViewById<EditText>(R.id.etNo)
        val etTitle = findViewById<EditText>(R.id.etTitle)
        val spSeason = findViewById<Spinner>(R.id.spSeason)
        val spArc = findViewById<Spinner>(R.id.spArc)
        val spStatus = findViewById<Spinner>(R.id.spStatus)
        val errTitle = findViewById<TextView>(R.id.errTitle)

        val seasons = world.seasonsOf(vid)
        spSeason.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("— Tanpa Season —") + seasons.map { "Season ${it.no.toString().padStart(2, '0')} — ${it.title}" })
        val arcs = world.seasonsOf(vid).flatMap { world.arcsOf(it.id) }
        spArc.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("— Bab tanpa Arc —") + arcs.map { "Arc ${it.no.toString().padStart(2, '0')} — ${it.title}" })
        spStatus.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.status_chapter))

        val tvTitle = findViewById<TextView>(R.id.tvTitle)
        if (kind != ChKind.BAB) {
            findViewById<View>(R.id.etNo).visibility = View.GONE
            findViewById<View>(R.id.lblNo).visibility = View.GONE
            tvTitle.text = if (kind == ChKind.PROLOG) "Buat Prolog" else "Buat Epilog"
        }

        editId?.let { id ->
            world.chapter(id)?.let { c ->
                vid = c.volId
                kind = c.kind
                tvTitle.text = when (c.kind) {
                    ChKind.PROLOG -> "Edit Prolog"
                    ChKind.EPILOG -> "Edit Epilog"
                    else -> getString(R.string.title_edit_chapter)
                }
                etNo.setText((c.no ?: 0).toString()); etTitle.setText(c.title)
                findViewById<EditText>(R.id.etSyn).setText(c.synopsis)
                etNo.visibility = if (c.kind == ChKind.BAB) View.VISIBLE else View.GONE
                if (c.kind != ChKind.BAB) findViewById<View>(R.id.lblNo).visibility = View.GONE
                spStatus.setSelection(statusPos(c.status))
                c.seasonId?.let { sid ->
                    val i = seasons.indexOfFirst { it.id == sid }
                    if (i >= 0) spSeason.setSelection(i + 1)
                }
                c.arcId?.let { aid ->
                    val i = arcs.indexOfFirst { it.id == aid }
                    if (i >= 0) spArc.setSelection(i + 1)
                }
                findViewById<TextView>(R.id.btnSubmit).text = "Simpan Perubahan"
            }
        } ?: run {
            etNo.setText(world.nextNo(vid).toString())
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSubmit).setOnClickListener {
            val title = etTitle.text.toString().trim()
            if (title.isEmpty()) { errTitle.visibility = View.VISIBLE
                etTitle.setBackgroundResource(R.drawable.bg_input_error); return@setOnClickListener }
            val seasonSel = spSeason.selectedItemPosition
            val arcSel = spArc.selectedItemPosition
            val seasonId = if (seasonSel > 0) seasons[seasonSel - 1].id else null
            val arcId = if (arcSel > 0) arcs[arcSel - 1].id else null
            if (editId != null) {
                world.chapter(editId!!)?.let { c ->
                    c.title = title; c.synopsis = findViewById<EditText>(R.id.etSyn).text.toString().trim()
                    c.status = statusKey(spStatus.selectedItemPosition)
                    if (c.kind == ChKind.BAB) {
                        c.no = etNo.text.toString().toIntOrNull() ?: c.no
                        c.seasonId = seasonId
                        c.arcId = arcId
                    }
                    world.update(c)
                }
                Ext.toast(this, "Bab diperbarui")
                finish()
            } else {
                val no = if (kind == ChKind.BAB) (etNo.text.toString().toIntOrNull() ?: world.nextNo(vid)) else null
                val chapter = world.createChapter(
                    volumeId = vid, seasonId = seasonId, arcId = arcId, kind = kind, number = no,
                    title = title, synopsis = findViewById<EditText>(R.id.etSyn).text.toString().trim(),
                    status = statusKey(spStatus.selectedItemPosition)
                )
                Ext.toast(this, "Bab dibuat — lanjut menulis")
                Ext.go(this, EditorActivity::class.java, "cid" to chapter.id)
                finish()
            }
        }
    }

    private fun statusPos(k: String) = when (k) { "selesai"->3; "revisi"->2; "draft"->1; else->0 }
    private fun statusKey(pos: Int) = when (pos) { 3->"selesai"; 2->"revisi"; 1->"draft"; else->"ide" }
}
