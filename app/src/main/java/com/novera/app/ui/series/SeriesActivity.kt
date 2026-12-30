package com.novera.app.ui.series

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.tabs.TabLayout
import androidx.lifecycle.lifecycleScope
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.ui.adapters.ActivityAdapter
import com.novera.app.ui.adapters.CharacterGridAdapter
import com.novera.app.ui.adapters.NoteAdapter
import com.novera.app.ui.adapters.TimelineAdapter
import com.novera.app.ui.adapters.TreeAdapter
import com.novera.app.ui.adapters.VolumeAdapter
import com.novera.app.ui.adapters.WorldCatAdapter
import com.novera.app.ui.characters.CharacterProfileActivity
import com.novera.app.ui.characters.EditCharacterActivity
import com.novera.app.ui.notes.NoteEditActivity
import com.novera.app.ui.timeline.TimelineActivity
import com.novera.app.ui.world.WorldListActivity
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.LibraryArchive
import com.novera.app.util.LibraryFolder
import com.novera.app.util.NovelArchive
import com.novera.app.util.States
import com.novera.app.util.safeId
import com.novera.app.util.safeText
import com.novera.app.util.observeNovelData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SERIES DETAIL — tab internal: Overview, Structure, Characters, World, Timeline, Notes.
 * Series adalah wadah utama; Volume berada di bawahnya (hierarki terlihat jelas).
 */
class SeriesActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var sid = "s1"
    private val tabs = listOf("overview", "structure", "characters", "world", "timeline", "notes")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_series)
        sid = intent.safeId("sid", "s1")
        if (world.seriesById(sid) == null) { finish(); return }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<View>(R.id.btnMenu).setOnClickListener { v -> overflowMenu(v, world.seriesById(sid)?.title ?: "") }

        val tabsBar = findViewById<TabLayout>(R.id.tabs)
        val flipper = findViewById<android.widget.ViewFlipper>(R.id.flipper)

        listOf("Overview", "Structure", "Characters", "World", "Timeline", "Notes").forEach {
            tabsBar.addTab(tabsBar.newTab().setText(it))
        }
        tabsBar.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(t: TabLayout.Tab) {
                flipper.displayedChild = t.position
                // v0.9.15: konten tab masuk dengan fade + geser kecil (GPU).
                flipper.currentView?.let { animateTabContent(it) }
                // Label tab di tengah layar: auto-scroll smooth, tidak terpotong kaku.
                tabsBar.post { centerTab(tabsBar, t.position) }
            }
            override fun onTabUnselected(t: TabLayout.Tab) {}
            override fun onTabReselected(t: TabLayout.Tab) {}
        })

        bindCharacters()                 // pasang watcher & tombol SEKALI
        renderAll()                      // gambar semua tab
        // v0.9.36: layar detail kini reaktif — Volume/Season/Arc/Bab yang baru dibuat
        // langsung tampil tanpa keluar-masuk Series (dulu hanya digambar sekali di onCreate).
        observeNovelData { renderAll() }

        val initial = intent.safeText("tab", "overview")
        tabsBar.selectTab(tabsBar.getTabAt(tabs.indexOf(initial)))
    }

    /** v0.9.36: gambar ulang header + seluruh tab dari snapshot NovelStore terbaru. */
    private fun renderAll() {
        val series = world.seriesById(sid) ?: run { finish(); return }
        findViewById<TextView>(R.id.tvPath).text = "Library / ${series.title}"
        findViewById<com.novera.app.util.CoverArt>(R.id.cover).apply { variant = series.cover; title = ""; imagePath = series.coverPath }
        findViewById<TextView>(R.id.tvSeriesTitle).text = series.title
        findViewById<TextView>(R.id.tvGenre).text = series.genre.joinToString(" · ")
        Ext.setBadge(findViewById(R.id.badge), series.status)
        findViewById<TextView>(R.id.tvMeta).text =
            "${world.volOf(sid).size} Volume · ${world.docsOf(sid).size} dokumen · ${Ext.fmt(world.wordsOf(sid))} kata"
        bindOverview()
        bindStructure()
        renderCharacters()
        bindWorld()
        bindTimeline()
        bindNotes()
    }

    private fun overflowMenu(v: View, title: String) {
        val pm = PopupMenu(this, v)
        pm.menu.add("Edit metadata").setOnMenuItemClickListener {
            Ext.go(this, CreateSeriesActivity::class.java, "editId" to sid); true
        }
        // v0.9.37: menu "Arsipkan" (toast palsu) dihapus; "Ekspor" kini BENAR-BENAR menulis
        // ZIP Series (hierarki Volume/Season/Arc/Bab) ke folder SAF pilihan pengguna.
        pm.menu.add(R.string.series_export_zip).setOnMenuItemClickListener { exportSeriesZip(title); true }
        pm.menu.add("Hapus…").setOnMenuItemClickListener {
            Dialogs.confirm(this, "Hapus Series?",
                "Seluruh Volume, Season, Arc, Bab, dan dokumen di dalam \u201c$title\u201d akan ikut dihapus dari perangkat. Tindakan ini tidak dapat dibatalkan.") {
                world.deleteSeries(sid)
                Ext.toast(this, "Series dihapus dari perangkat")
                finish()
            }; true
        }
        pm.show()
    }

    /** Ekspor satu Series sebagai ZIP ke folder SAF (tanpa gambar bila belum dipilih folder). */
    private fun exportSeriesZip(title: String) {
        val series = world.seriesById(sid) ?: return
        val folder = LibraryFolder.uri
        if (folder == null) {
            Ext.toast(this, getString(R.string.files_need_folder))
            Ext.go(this, com.novera.app.ui.files.FolderSetupActivity::class.java)
            return
        }
        val vols = world.volOf(sid)
        val volIds = vols.map { it.id }.toSet()
        val entries = NovelArchive.plan(
            listOf(series), vols,
            world.seasons.filter { it.volId in volIds },
            world.arcs.filter { it.volumeId in volIds },
            world.docsOf(sid)
        )
        if (entries.isEmpty()) { Ext.toast(this, getString(R.string.files_export_empty)); return }
        val name = NovelArchive.backupName(System.currentTimeMillis())
            .replace("Novera-backup-", "Novera-${NovelArchive.clean(title).take(24)}-")
        Ext.toast(this, getString(R.string.files_busy))
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching { LibraryArchive.export(this@SeriesActivity, folder, name, entries) }
            withContext(Dispatchers.Main) {
                result.onSuccess { Ext.toast(this@SeriesActivity, getString(R.string.files_export_ok, it, entries.size)) }
                    .onFailure { Ext.toast(this@SeriesActivity, getString(R.string.files_export_fail)) }
            }
        }
    }

    // ---------- Overview ----------
    private fun bindOverview() {
        val series = world.seriesById(sid) ?: return
        val view = findViewById<View>(R.id.viewOverview)
        view.findViewById<TextView>(R.id.tvDesc).text = series.desc.ifBlank { "Belum ada sinopsis." }
        val done = world.doneOf(sid); val tot = world.docsOf(sid).size
        val pct = if (tot > 0) done * 100 / tot else 0
        view.findViewById<TextView>(R.id.tvPct).text = "$pct%"
        view.findViewById<android.widget.ProgressBar>(R.id.pbSeries).progress = pct
        view.findViewById<TextView>(R.id.tvProgressMeta).text =
            "$done dari $tot dokumen selesai · ${Ext.fmt(world.wordsOf(sid))} kata ditulis"
        val rv = view.findViewById<RecyclerView>(R.id.rvVolumes)
        val vols = world.volOf(sid)
        val emptyBox = view.findViewById<LinearLayout>(R.id.volEmpty)
        if (vols.isEmpty()) {
            rv.visibility = View.GONE; emptyBox.visibility = View.VISIBLE
            States.show(emptyBox, States.empty(this, R.drawable.ic_layers, "Belum ada Volume",
                "Pisahkan cerita besar menjadi Volume — masing-masing dengan cover, status, dan Season sendiri.",
                getString(R.string.btn_tambah_volume)) { addVolume() })
        } else {
            rv.visibility = View.VISIBLE; emptyBox.visibility = View.GONE
            rv.layoutManager = LinearLayoutManager(this)
            rv.adapter = VolumeAdapter(vols) { vid -> Ext.go(this, VolumeActivity::class.java, "vid" to vid) }
        }
        view.findViewById<View>(R.id.btnAddVolume).setOnClickListener { addVolume() }
        view.findViewById<RecyclerView>(R.id.rvActivity).apply {
            layoutManager = LinearLayoutManager(this@SeriesActivity)
            adapter = ActivityAdapter(world.activity)
        }
        view.findViewById<View>(R.id.quickStructure).setOnClickListener { selectTab(1) }
        view.findViewById<View>(R.id.quickTimeline).setOnClickListener { selectTab(4) }
    }

    private fun addVolume() { Ext.go(this, CreateVolumeActivity::class.java, "sid" to sid) }

    // ---------- Structure ----------
    private fun bindStructure() {
        val view = findViewById<View>(R.id.viewStructure)
        val rv = view.findViewById<RecyclerView>(R.id.rvTree)
        val empty = view.findViewById<LinearLayout>(R.id.treeEmpty)
        if (world.volOf(sid).isEmpty()) {
            rv.visibility = View.GONE; empty.visibility = View.VISIBLE
            States.show(empty, States.empty(this, R.drawable.ic_layers, "Belum ada struktur",
                "Tambahkan Volume terlebih dahulu untuk menyusun Season, Arc, dan Bab.",
                getString(R.string.btn_tambah_volume)) { addVolume() })
            return
        }
        rv.visibility = View.VISIBLE; empty.visibility = View.GONE
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = TreeAdapter(world, sid) { }
    }

    // ---------- Characters ----------
    private fun bindCharacters() {
        val view = findViewById<View>(R.id.viewCharacters)
        val et = view.findViewById<android.widget.EditText>(R.id.etCharSearch)
        // v0.9.36: watcher & tombol dipasang SEKALI; renderCharacters() aman dipanggil ulang
        // setiap kali data novel berubah (dulu watcher ikut dipasang ulang tiap render).
        et.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { renderCharacters() }
        })
        view.findViewById<View>(R.id.btnAddChar).setOnClickListener {
            Ext.go(this, EditCharacterActivity::class.java, "sid" to sid)
        }
        renderCharacters()
    }

    private fun renderCharacters() {
        val view = findViewById<View>(R.id.viewCharacters)
        val rv = view.findViewById<RecyclerView>(R.id.rvChars)
        val empty = view.findViewById<LinearLayout>(R.id.charsEmpty)
        val q = view.findViewById<android.widget.EditText>(R.id.etCharSearch).text.toString().trim().lowercase()
        val chars = world.characters.filter { it.seriesId == sid }
            .filter { q.isEmpty() || it.name.lowercase().contains(q) || it.alias.lowercase().contains(q) }
        if (chars.isEmpty()) {
            rv.visibility = View.GONE; empty.visibility = View.VISIBLE
            States.show(empty, States.empty(this, R.drawable.ic_users,
                if (q.isEmpty()) "Belum ada karakter" else "Tidak ada hasil",
                if (q.isEmpty()) "Character Library global di tingkat Series — profil yang sama bisa dipakai di banyak Volume."
                else "Coba kata kunci lain.",
                // v0.9.15: tanpa tombol di empty state — tombol aksi utama di bawah
                // (btnAddChar) tetap satu-satunya, jadi tidak ada tombol duplikat.
                null) { Ext.go(this, EditCharacterActivity::class.java, "sid" to sid) })
        } else {
            rv.visibility = View.VISIBLE; empty.visibility = View.GONE
            rv.layoutManager = GridLayoutManager(this, 2)
            rv.adapter = CharacterGridAdapter(chars) { chid ->
                Ext.go(this, CharacterProfileActivity::class.java, "chid" to chid)
            }
        }
    }

    // ---------- World ----------
    private fun bindWorld() {
        val view = findViewById<View>(R.id.viewWorld)
        val rv = view.findViewById<RecyclerView>(R.id.rvWorldCats)
        val icons = listOf(R.drawable.ic_pin, R.drawable.ic_shield, R.drawable.ic_globe, R.drawable.ic_spark,
            R.drawable.ic_zap, R.drawable.ic_tag, R.drawable.ic_clock, R.drawable.ic_type)
        val labels = resources.getStringArray(R.array.world_cats)
        val cats = labels.mapIndexed { i, l -> l to Pair(icons[i % icons.size], world.world.count { it.cat == l }) }
        rv.layoutManager = GridLayoutManager(this, 2)
        rv.adapter = WorldCatAdapter(cats) { label -> Ext.go(this, WorldListActivity::class.java, "cat" to label) }
    }

    // ---------- Timeline ----------
    private fun bindTimeline() {
        val view = findViewById<View>(R.id.viewTimeline)
        val rv = view.findViewById<RecyclerView>(R.id.rvTimeline)
        val empty = view.findViewById<LinearLayout>(R.id.timelineEmpty)
        if (world.timeline.isEmpty()) {
            rv.visibility = View.GONE; empty.visibility = View.VISIBLE
            States.show(empty, States.empty(this, R.drawable.ic_clock, "Timeline masih kosong",
                "Catat urutan kejadian cerita — boleh pakai label fiksi seperti \u201cTahun 102\u201d.",
                "+ Tambah Event") { Ext.go(this, TimelineActivity::class.java) })
        } else {
            rv.visibility = View.VISIBLE; empty.visibility = View.GONE
            rv.layoutManager = LinearLayoutManager(this)
            rv.adapter = TimelineAdapter(world.timeline) { tid ->
                Ext.go(this, TimelineActivity::class.java)
            }
        }
        view.findViewById<View>(R.id.btnAddEvent).setOnClickListener { Ext.go(this, TimelineActivity::class.java) }
    }

    // ---------- Notes ----------
    private fun bindNotes() {
        val view = findViewById<View>(R.id.viewNotes)
        val rv = view.findViewById<RecyclerView>(R.id.rvNotes)
        val empty = view.findViewById<LinearLayout>(R.id.notesEmpty)
        if (world.notes.isEmpty()) {
            rv.visibility = View.GONE; empty.visibility = View.VISIBLE
            States.show(empty, States.empty(this, R.drawable.ic_note, "Belum ada catatan",
                "Tempat untuk ide, referensi, potongan dialog, dan daftar hal yang perlu diperiksa.",
                "+ Tambah Catatan") { Ext.go(this, NoteEditActivity::class.java) })
        } else {
            rv.visibility = View.VISIBLE; empty.visibility = View.GONE
            rv.layoutManager = LinearLayoutManager(this)
            rv.adapter = NoteAdapter(world.notes, onDelete = { n -> confirmDeleteNote(n) }) { nid ->
                Ext.go(this, NoteEditActivity::class.java, "nid" to nid)
            }
        }
        view.findViewById<View>(R.id.btnAddNote).setOnClickListener { Ext.go(this, NoteEditActivity::class.java) }
    }

    /** v0.9.26: tombol hapus sama seperti layar Catatan — konfirmasi dulu, lalu ke Tempat Sampah. */
    private fun confirmDeleteNote(note: com.novera.app.data.Note) {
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
            bindNotes()
        }
    }

    private fun selectTab(pos: Int) {
        findViewById<TabLayout>(R.id.tabs).selectTab(findViewById<TabLayout>(R.id.tabs).getTabAt(pos))
    }

    /** Konten tab baru masuk halus: alpha + geser 8dp (tanpa re-layout). */
    private fun animateTabContent(view: View) {
        if (com.novera.app.util.Jelly.reducedMotion(this)) {
            view.alpha = 1f; view.translationY = 0f
            return
        }
        view.animate().cancel()
        view.alpha = 0.35f
        view.translationY = 8 * resources.displayMetrics.density
        view.animate().alpha(1f).translationY(0f).setDuration(200L).start()
    }

    /** Geser baris tab (scrollable) agar tab terpilih berada di tengah layar. */
    private fun centerTab(tabsBar: TabLayout, pos: Int) {
        val scroller = tabsBar.getChildAt(0) as? android.widget.HorizontalScrollView ?: return
        val tabView = tabsBar.getTabAt(pos)?.view ?: return
        val target = tabView.left + tabView.width / 2 - scroller.width / 2
        scroller.smoothScrollTo(target.coerceAtLeast(0), 0)
    }
}
