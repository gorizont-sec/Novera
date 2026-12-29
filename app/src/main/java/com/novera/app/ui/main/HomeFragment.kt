package com.novera.app.ui.main

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import androidx.recyclerview.widget.LinearLayoutManager
import com.novera.app.R
import com.novera.app.data.Flags
import com.novera.app.data.NovelStore
import com.novera.app.ui.adapters.SeriesAdapter
import com.novera.app.ui.discover.SearchActivity
import com.novera.app.ui.editor.EditorActivity
import com.novera.app.ui.notes.NotesActivity
import com.novera.app.ui.series.CreateSeriesActivity
import com.novera.app.ui.series.SeriesActivity
import com.novera.app.ui.settings.NotificationsActivity
import com.novera.app.ui.settings.ProfileActivity
import com.novera.app.util.Ext
import com.novera.app.util.States
import com.novera.app.util.chapterLabel

/** HOME — sapaan, pencarian global, lanjutkan menulis, proyek terbaru, ringkasan, pintasan, status jujur. */
class HomeFragment : Fragment() {

    private val world get() = NovelStore

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View =
        i.inflate(R.layout.fragment_home, c, false)

    /** v0.9.35: versi data yang terakhir digambar — dipakai bus reaktif. */
    private var renderedVersion = 0L

    override fun onViewCreated(v: View, s: Bundle?) {
        renderedVersion = com.novera.app.util.StoreBus.current
        // v0.9.35: setiap Series/Bab baru (atau hasil restore cadangan) langsung
        // tampil di Beranda — tidak perlu pindah tab atau restart aplikasi.
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                com.novera.app.util.StoreBus.changes.collect { version ->
                    if (version != renderedVersion && view != null && !isHidden) {
                        renderedVersion = version
                        renderHome(requireView())
                    }
                }
            }
        }
        v.findViewById<TextView>(R.id.tvName).text = world.user.name
        v.findViewById<View>(R.id.avatar).setOnClickListener { Ext.go(requireContext(), ProfileActivity::class.java) }
        v.findViewById<View>(R.id.btnBell).setOnClickListener { Ext.go(requireContext(), NotificationsActivity::class.java) }
        // v0.9.18: tombol ☰ membuka sidebar (Pengaturan menempel di dasarnya).
        v.findViewById<View>(R.id.btnSidebar).setOnClickListener {
            (activity as? MainActivity)?.openSidebar()
        }
        // Ikon globe "Musik Internet" dihapus (v0.9.29): pencarian internet hanya di tab
        // Telusuri dalam Novera Music. Ikon musik membuka shell Music M3 yang sama.
        v.findViewById<View>(R.id.musicBtnHome).setOnClickListener {
            Ext.go(requireContext(), com.novera.app.ui.music.MusicHomeActivity::class.java)
        }
        v.findViewById<View>(R.id.musicCardHome).setOnClickListener {
            Ext.go(requireContext(), com.novera.app.ui.music.MusicHomeActivity::class.java)
        }
        v.findViewById<View>(R.id.searchBar).setOnClickListener { Ext.go(requireContext(), SearchActivity::class.java) }
        v.findViewById<View>(R.id.btnCreate).setOnClickListener { Ext.go(requireContext(), CreateSeriesActivity::class.java) }
        v.findViewById<View>(R.id.shortcutLibrary).setOnClickListener { (activity as? MainActivity)?.switchTab(R.id.nav_library) }
        v.findViewById<View>(R.id.shortcutPlanning).setOnClickListener { (activity as? MainActivity)?.switchTab(R.id.nav_planning) }
        v.findViewById<View>(R.id.shortcutNotes).setOnClickListener { Ext.go(requireContext(), NotesActivity::class.java) }
        v.findViewById<View>(R.id.btnSeeAll).setOnClickListener { (activity as? MainActivity)?.switchTab(R.id.nav_library) }

        renderHome(v)
    }

    private fun renderHome(v: View) {
        val series = world.visibleSeries()   // snapshot segar setiap render reaktif
        val storage = v.findViewById<TextView>(R.id.tvStorage)
        if (Flags.offline) {
            storage.text = getString(R.string.demo_offline) + " · Cloud menunggu koneksi"
            v.findViewById<ImageView>(R.id.icStorage).setImageResource(R.drawable.ic_cloud_off)
        }

        val content = v.findViewById<View>(R.id.homeContent)
        val stateBox = v.findViewById<LinearLayout>(R.id.homeState)
        if (series.isEmpty()) {
            content.visibility = View.GONE
            States.show(stateBox, States.empty(requireContext(), R.drawable.ic_book_open,
                "Mulai dari Series pertamamu",
                "Series adalah wadah utama ceritamu — di dalamnya ada Volume, Season, Arc, Bab, karakter, dan dunia.",
                getString(R.string.btn_buat_series)) { Ext.go(requireContext(), CreateSeriesActivity::class.java) })
            return
        }
        content.visibility = View.VISIBLE
        stateBox.removeAllViews()

        // Lanjutkan menulis — hanya Bab milik Series ini; tidak ada `first()`/`!!` yang bisa crash.
        val sid = series.first().id
        val ch = world.continueChapter(sid)
        val vol = ch?.let { world.volume(it.volId) }
        val sr = vol?.let { world.seriesById(it.seriesId) }
        val cover = v.findViewById<com.novera.app.util.CoverArt>(R.id.coverContinue)
        val tvSeries = v.findViewById<TextView>(R.id.tvContinueSeries)
        val tvChapter = v.findViewById<TextView>(R.id.tvContinueChapter)
        val tvMeta = v.findViewById<TextView>(R.id.tvContinueMeta)
        val btnContinue = v.findViewById<TextView>(R.id.btnContinue)
        val progress = v.findViewById<android.widget.ProgressBar>(R.id.pbContinue)
        val cardContinue = v.findViewById<View>(R.id.cardContinue)
        if (ch != null && vol != null && sr != null) {
            cover.apply { variant = sr.cover; title = vol.title; imagePath = sr.coverPath }
            tvSeries.text = "${sr.title.uppercase()} · VOLUME ${vol.no.toString().padStart(2, '0')}"
            tvChapter.text = "${chapterLabel(ch.no, ch.kind)} — ${ch.title}"
            tvMeta.text = "${Ext.fmt(ch.words)} kata · ${Ext.statusLabel(ch.status)}"
            progress.progress = (ch.words * 100 / 2500).coerceAtMost(100)
            btnContinue.text = "Lanjut menulis"
            cardContinue.setOnClickListener {
                Ext.go(requireContext(), EditorActivity::class.java, "cid" to ch.id)
            }
            btnContinue.setOnClickListener {
                Ext.go(requireContext(), EditorActivity::class.java, "cid" to ch.id)
            }
        } else {
            // Data valid tetapi belum ada Bab: tampilkan keadaan jujur, bukan crash.
            cover.apply { variant = series.first().cover; title = series.first().title; imagePath = series.first().coverPath }
            tvSeries.text = series.first().title.uppercase()
            tvChapter.text = "Belum ada Bab"
            tvMeta.text = "Tambahkan Bab pertama untuk mulai menulis"
            progress.progress = 0
            btnContinue.text = "Buka Series"
            cardContinue.setOnClickListener {
                Ext.go(requireContext(), SeriesActivity::class.java, "sid" to sid, "tab" to "structure")
            }
            btnContinue.setOnClickListener {
                Ext.go(requireContext(), SeriesActivity::class.java, "sid" to sid, "tab" to "structure")
            }
        }

        v.findViewById<TextView>(R.id.statSeries).text = Ext.fmt(series.size)
        v.findViewById<TextView>(R.id.statDocs).text = Ext.fmt(world.docsOf(sid).size)
        v.findViewById<TextView>(R.id.statWords).text = world.wordSummary(sid)

        val rv = v.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvRecent)
        rv.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        // trailing lambda di Kotlin terikat ke parameter TERAKHIR (onMenu), bukan onClick -> pakai argumen bernama
        rv.adapter = SeriesAdapter(series, mode = SeriesAdapter.MODE_GRID_SMALL, onClick = { sid ->
            Ext.go(requireContext(), SeriesActivity::class.java, "sid" to sid, "tab" to "overview")
        })
    }
}
