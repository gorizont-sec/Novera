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
import com.novera.app.ui.adapters.SeasonAdapter
import com.novera.app.ui.characters.VolumeCharactersActivity
import com.novera.app.ui.editor.EditorActivity
import com.novera.app.ui.notes.NoteEditActivity
import com.novera.app.ui.timeline.TimelineActivity
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.States
import com.novera.app.util.safeId
import com.novera.app.util.observeNovelData

/** VOLUME OVERVIEW — cover 2:3, sinopsis, progres, Season (opsional), roster karakter, tautan cepat. */
class VolumeActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var vid = "v1"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_volume)
        vid = intent.safeId("vid", "v1")
        val v = world.volume(vid) ?: run { finish(); return }
        val sr = world.seriesById(v.seriesId) ?: run { finish(); return }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvTopTitle).text = "Volume ${v.no.toString().padStart(2, '0')}"
        findViewById<TextView>(R.id.tvTopSub).text = sr.title
        findViewById<com.novera.app.util.CoverArt>(R.id.cover).apply { variant = v.cover; title = v.title }
        findViewById<TextView>(R.id.tvVolNo).text = "VOLUME ${v.no.toString().padStart(2, '0')}"
        findViewById<TextView>(R.id.tvVolTitle).text = v.title
        Ext.setBadge(findViewById(R.id.badge), v.status)
        findViewById<TextView>(R.id.tvDates).text = "Dibuat ${v.created} · Diperbarui ${v.updated}"
        findViewById<TextView>(R.id.tvSyn).text = v.synopsis.ifBlank { "Sinopsis Volume belum ditulis." }

        findViewById<View>(R.id.btnMenu).setOnClickListener { view -> menu(view, v) }
        findViewById<View>(R.id.btnRoster).setOnClickListener {
            Ext.go(this, VolumeCharactersActivity::class.java, "vid" to vid)
        }
        findViewById<View>(R.id.rowNotes).setOnClickListener { Ext.go(this, NoteEditActivity::class.java) }
        findViewById<View>(R.id.rowTimeline).setOnClickListener { Ext.go(this, TimelineActivity::class.java) }
        renderAll()
        // v0.9.36: layar detail kini reaktif — Season/Arc/Bab yang baru dibuat langsung
        // tampil tanpa keluar-masuk Volume (dulu hanya digambar sekali di onCreate).
        observeNovelData { renderAll() }
    }

    /** v0.9.36: gambar ulang progres, Season, Bab langsung, dan roster dari snapshot terbaru. */
    private fun renderAll() {
        val v = world.volume(vid) ?: run { finish(); return }
        val chs = world.chaptersOfVol(vid)
        val done = chs.count { it.status == "selesai" }
        val pct = if (chs.isNotEmpty()) done * 100 / chs.size else 0
        findViewById<TextView>(R.id.tvPct).text = "$pct%"
        findViewById<android.widget.ProgressBar>(R.id.pbVol).progress = pct
        findViewById<TextView>(R.id.tvProgressMeta).text =
            "$done dari ${chs.size} dokumen selesai · ${Ext.fmt(chs.sumOf { it.words })} kata"
        renderSeasons(v)
        renderRoster(v)
    }

    private fun renderSeasons(v: com.novera.app.data.Volume) {
        val seasons = world.seasonsOf(vid)
        val rv = findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvSeasons)
        val block = findViewById<LinearLayout>(R.id.seasonBlock)
        val direct = findViewById<View>(R.id.directBlock)
        if (v.useSeason) {
            direct.visibility = View.GONE
            if (seasons.isEmpty()) {
                rv.visibility = View.GONE; block.visibility = View.VISIBLE
                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                box.addView(States.empty(this, R.drawable.ic_layers, "Belum ada Season",
                    "Season bersifat opsional: gunakan bila struktur ceritamu terbagi menjadi fase besar. Kamu juga bisa menulis tanpa Season.",
                    null, null))
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
                val b1 = TextView(this).apply {
                    text = "Buat Season"; minHeight = dip(40); gravity = Gravity.CENTER
                    setPadding(dip(16), 0, dip(16), 0)
                    setBackgroundResource(R.drawable.bg_btn_primary)
                    setTextColor(getColor(R.color.gold_ink)); textSize = 13.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setOnClickListener { Ext.go(this@VolumeActivity, CreateSeasonActivity::class.java, "vid" to vid) }
                }
                val b2 = TextView(this).apply {
                    text = "Tulis tanpa Season"; minHeight = dip(40); gravity = Gravity.CENTER
                    setPadding(dip(16), 0, dip(16), 0)
                    setBackgroundResource(R.drawable.bg_btn_soft)
                    setTextColor(getColor(R.color.text_primary)); textSize = 13.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setOnClickListener {
                        v.useSeason = false
                        world.update(v)
                        Ext.toast(this@VolumeActivity, "Volume kini tanpa Season — Bab langsung")
                        renderSeasons(v)
                    }
                }
                row.addView(b1); row.addView(b2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dip(10) })
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.topMargin = dip(10); lp.gravity = Gravity.CENTER; lp.bottomMargin = dip(8)
                box.addView(row, lp)
                block.removeAllViews(); block.addView(box)
            } else {
                rv.visibility = View.VISIBLE; block.visibility = View.GONE
                rv.layoutManager = LinearLayoutManager(this)
                rv.adapter = SeasonAdapter(seasons) { seid -> Ext.go(this, SeasonActivity::class.java, "seid" to seid) }
            }
            findViewById<TextView>(R.id.btnSeasonAction).text = "+ Tambah Season"
            findViewById<View>(R.id.btnSeasonAction).setOnClickListener {
                Ext.go(this, CreateSeasonActivity::class.java, "vid" to vid)
            }
        } else {
            rv.visibility = View.GONE; block.visibility = View.GONE
            direct.visibility = View.VISIBLE
            findViewById<TextView>(R.id.btnSeasonAction).text = "Gunakan Season"
            findViewById<View>(R.id.btnSeasonAction).setOnClickListener {
                v.useSeason = true
                world.update(v)
                Ext.toast(this, "Mode Season diaktifkan")
                renderSeasons(v)
            }
            val dir = world.looseChapters(vid)
            val rvDir = findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvDirect)
            rvDir.layoutManager = LinearLayoutManager(this)
            rvDir.adapter = ChapterAdapter(dir) { cid -> Ext.go(this, EditorActivity::class.java, "cid" to cid) }
            findViewById<View>(R.id.btnAddBab).setOnClickListener {
                Ext.go(this, CreateChapterActivity::class.java, "vid" to vid)
            }
        }
    }

    private fun renderRoster(v: com.novera.app.data.Volume) {
        val box = findViewById<LinearLayout>(R.id.rosterAvatars)
        box.removeAllViews()
        val roster = world.volChars.filter { it.volId == vid }
        if (roster.isEmpty()) {
            findViewById<TextView>(R.id.tvRosterMeta).text =
                "Belum ada karakter dipilih. Pilih dari Character Library global — profil utama tidak akan digandakan."
        } else {
            findViewById<TextView>(R.id.tvRosterMeta).text =
                "${roster.size} karakter muncul di Volume ini. Menghapus dari roster tidak menghapus profil dari Library."
            roster.forEach { rc ->
                val c = world.character(rc.chId) ?: return@forEach
                val t = TextView(this).apply {
                    text = Ext.initials(c.name)
                    gravity = Gravity.CENTER; textSize = 15f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(getColor(R.color.gold_ink))
                    val bgs = intArrayOf(R.drawable.bg_avatar_0, R.drawable.bg_avatar_1, R.drawable.bg_avatar_2,
                        R.drawable.bg_avatar_3, R.drawable.bg_avatar_4)
                    setBackgroundResource(bgs[c.portrait % bgs.size])
                    setOnClickListener { Ext.go(this@VolumeActivity, com.novera.app.ui.characters.CharacterProfileActivity::class.java, "chid" to c.id) }
                }
                box.addView(t, LinearLayout.LayoutParams(dip(46), dip(46)))
            }
        }
    }

    private fun menu(v: View, vol: com.novera.app.data.Volume) {
        val pm = PopupMenu(this, v)
        pm.menu.add("Edit Volume").setOnMenuItemClickListener {
            Ext.go(this, CreateVolumeActivity::class.java, "vid" to vid, "editId" to vid); true
        }
        pm.menu.add(if (vol.useSeason) "Tulis tanpa Season" else "Gunakan Season").setOnMenuItemClickListener {
            vol.useSeason = !vol.useSeason
            world.update(vol)
            renderSeasons(vol); true
        }
        pm.menu.add("Hapus Volume…").setOnMenuItemClickListener {
            Dialogs.confirm(this, "Hapus Volume?",
                "Volume \u201c${vol.title}\u201d beserta Season, Arc, dan Bab di dalamnya akan dihapus dari perangkat. Tindakan ini tidak dapat dibatalkan.") {
                world.deleteVolume(vid)
                Ext.toast(this, "Volume dihapus dari perangkat")
                finish()
            }; true
        }
        pm.show()
    }

    private fun dip(x: Int) = (x * resources.displayMetrics.density).toInt()
}
