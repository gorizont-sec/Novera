package com.novera.app.ui.series

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.LinearLayoutManager
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.ui.adapters.ChapterAdapter
import com.novera.app.ui.characters.CharacterProfileActivity
import com.novera.app.ui.editor.EditorActivity
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.States
import com.novera.app.util.safeId
import com.novera.app.util.observeNovelData

/** ARC DETAIL — field detail Arc, karakter & lokasi terlibat, daftar Bab, tambah Bab (ada/baru). */
class ArcActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var aid = "a1"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_arc)
        aid = intent.safeId("aid", "a1")
        val a = world.arc(aid) ?: run { finish(); return }
        val se = world.season(a.seasonId)
        val v = se?.let { world.volume(it.volId) } ?: a.volumeId?.let { world.volume(it) }
        if (v == null) { finish(); return }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvTopTitle).text = "Arc ${a.no.toString().padStart(2, '0')} — ${a.title}"
        findViewById<TextView>(R.id.tvTopSub).text = if (se != null)
            "${v.title} / Season ${se.no.toString().padStart(2, '0')}" else v.title
        Ext.setBadge(findViewById(R.id.badge), a.status)
        findViewById<TextView>(R.id.tvNo).text = "Arc ${a.no.toString().padStart(2, '0')}"
        findViewById<TextView>(R.id.tvSummary).text = a.summary.ifBlank { "— belum ada ringkasan —" }
        findViewById<TextView>(R.id.tvGoal).text = a.goal.ifBlank { "— belum ada tujuan konflik —" }
        findViewById<TextView>(R.id.tvPeriod).text = a.period.ifBlank { "— periode belum diatur —" }
        findViewById<TextView>(R.id.tvNotes).text = if (a.notes.isBlank())
            "Catatan internal: belum ada." else "Catatan internal: ${a.notes}"

        findViewById<View>(R.id.btnMenu).setOnClickListener { view -> menu(view, a.title) }
        findViewById<View>(R.id.btnAddBab).setOnClickListener { addChapterSheet(v.id) }
        renderAll()
        // v0.9.36: reaktif — Bab yang ditambahkan/dipindahkan ke Arc ini langsung tampil.
        observeNovelData { renderAll() }
    }

    private fun renderAll() {
        // Pengaman: bila Arc/Volume dihapus dari layar lain, tutup rapi (bukan crash).
        val a = world.arc(aid) ?: run { finish(); return }
        val se = world.season(a.seasonId)
        val v = se?.let { world.volume(it.volId) } ?: a.volumeId?.let { world.volume(it) } ?: run { finish(); return }
        renderChars(a)
        renderLocs(a)
        renderChapters(v.id)
    }

    private fun renderChars(a: com.novera.app.data.Arc) {
        val box = findViewById<LinearLayout>(R.id.charChips)
        box.removeAllViews()
        if (a.chars.isEmpty()) {
            box.addView(hintText("Belum ada karakter terlibat.")); return
        }
        a.chars.forEach { cid ->
            val c = world.character(cid) ?: return@forEach
            val row = chipRow()
            val t = TextView(this).apply { text = c.name; textSize = 13.5f; setTypeface(typeface, android.graphics.Typeface.BOLD); setTextColor(getColor(R.color.text_primary)) }
            row.addView(t)
            row.setOnClickListener { Ext.go(this, CharacterProfileActivity::class.java, "chid" to cid) }
            box.addView(row)
        }
    }

    private fun renderLocs(a: com.novera.app.data.Arc) {
        val box = findViewById<LinearLayout>(R.id.locChips)
        box.removeAllViews()
        if (a.locs.isEmpty()) { box.addView(hintText("Belum ada lokasi penting.")); return }
        a.locs.forEach { loc ->
            val row = chipRow()
            val t = TextView(this).apply { text = loc; textSize = 13.5f; setTextColor(getColor(R.color.text_secondary)) }
            row.addView(t)
            box.addView(row)
        }
    }

    private fun chipRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = getDrawable(R.drawable.bg_card)
            setPadding(dip(14), dip(10), dip(14), dip(10))
            foreground = getDrawable(R.drawable.bg_btn_soft)?.apply { alpha = 0 }
        }
        row.addView(TextView(this).apply {
            text = "▸"; textSize = 13f; setTextColor(getColor(R.color.gold_text))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dip(8) })
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dip(6)
        row.layoutParams = lp
        return row
    }

    private fun hintText(s: String): TextView = TextView(this).apply {
        text = s; textSize = 12f; setTextColor(getColor(R.color.text_tertiary))
        setPadding(dip(4), dip(2), 0, dip(2))
    }

    private fun renderChapters(vid: String) {
        world.arc(aid) ?: run { finish(); return }
        val chs = world.chaptersOfArc(aid)
        findViewById<TextView>(R.id.tvChCount).text = "Bab di Arc ini (${chs.size})"
        val rv = findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvChapters)
        val empty = findViewById<LinearLayout>(R.id.chEmpty)
        if (chs.isEmpty()) {
            rv.visibility = View.GONE; empty.visibility = View.VISIBLE
            States.show(empty, States.empty(this, R.drawable.ic_file_text, "Belum ada Bab",
                "Tambahkan Bab yang sudah ada (tanpa Arc), atau buat Bab baru langsung di dalam Arc ini.",
                "+ Tambah Bab") { addChapterSheet(vid) })
        } else {
            rv.visibility = View.VISIBLE; empty.visibility = View.GONE
            rv.layoutManager = LinearLayoutManager(this)
            rv.adapter = ChapterAdapter(chs) { cid -> Ext.go(this, EditorActivity::class.java, "cid" to cid) }
        }
    }

    /** Tambah Bab: pilih Bab yang sudah ada (tanpa Arc) atau buat baru. */
    private fun addChapterSheet(vid: String) {
        val loose = world.looseChapters(vid)
        val items = mutableListOf("Buat Bab baru")
        loose.forEach { items.add("Pakai Bab yang ada: ${chapterLabelOf(it)} — ${it.title}") }
        val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
        builder.setTitle("Tambah Bab di Arc ini")
        builder.setItems(items.toTypedArray()) { _, which ->
            if (which == 0) {
                Ext.go(this, CreateChapterActivity::class.java, "vid" to vid, "aid" to aid)
            } else {
                val ch = loose[which - 1]
                ch.arcId = aid
                world.update(ch)
                Ext.toast(this, "Bab dipindahkan ke Arc")
                renderChapters(vid)
            }
        }
        builder.show()
    }

    private fun chapterLabelOf(c: com.novera.app.data.Chapter) = when (c.kind) {
        com.novera.app.data.ChKind.PROLOG -> "Prolog"; com.novera.app.data.ChKind.EPILOG -> "Epilog"
        else -> "Bab ${(c.no ?: 0).toString().padStart(2, '0')}"
    }

    private fun menu(v: View, title: String) {
        val pm = PopupMenu(this, v)
        pm.menu.add("Edit detail Arc…").setOnMenuItemClickListener {
            Dialogs.formSheet(this, "Edit Arc", listOf(
                Triple("Nama Arc", world.arc(aid)?.title ?: "", false),
                Triple("Tujuan konflik", world.arc(aid)?.goal ?: "", true),
                Triple("Periode timeline", world.arc(aid)?.period ?: "", false)
            )) { values ->
                world.arc(aid)?.let { a ->
                    if (values[0].isNotBlank()) a.title = values[0]
                    a.goal = values[1]; a.period = values[2]
                    world.update(a)
                }
                Ext.toast(this, "Arc diperbarui")
                recreate()
            }; true
        }
        pm.menu.add("Hapus Arc…").setOnMenuItemClickListener {
            Dialogs.confirm(this, "Hapus Arc?",
                "Arc \u201c$title\u201d akan dihapus sebagai pengelompokan. Bab di dalamnya TIDAK ikut terhapus — mereka berpindah ke daftar \u201cBab tanpa Arc\u201d.") {
                world.deleteArc(aid)
                Ext.toast(this, "Arc dihapus — Bab aman")
                finish()
            }; true
        }
        pm.show()
    }

    private fun dip(x: Int) = (x * resources.displayMetrics.density).toInt()
}
