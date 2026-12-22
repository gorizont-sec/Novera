package com.novera.app.ui.music

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.data.MusicTrack
import com.novera.app.util.Ext
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicLyrics
import com.novera.app.util.MusicNet
import com.novera.app.util.MusicPlayer
import com.novera.app.util.MusicRepo
import com.novera.app.util.States

/**
 * M3TelusuriFragment (v0.9.28) — TELUSURI Material 3 Expressive:
 *  - Pil pencarian dengan PEMILIH SUMBER DI DALAM PIL (Semua sumber + daftar provider
 *    TERINSTAL dari MusicRepo.searchProviders — bukan hardcoded).
 *  - Riwayat pencarian persisten (maks 8, bisa dibersihkan) + debounce 450 ms
 *    ber-token (benar-benar dibatalkan, tidak menumpuk pencarian).
 *  - Eksplorasi jujur: Hot Songs (chart resmi Apple RSS via MusicNet.popular) dalam
 *    halaman berpindai + titik indikator; Hot Artists diturunkan dari data lagu
 *    populer (bukan data palsu). Skeleton shimmer saat memuat — BUKAN spinner ∞
 *    (perbaikan bug layar kosong + spinner tak berujung di layar internet lama).
 *  - Hasil: chip Lagu/Album/Artis; unduh via sheet kualitas; mainkan dengan alur
 *    upgrade pratinjau -> versi penuh yang sudah teruji.
 */
class M3TelusuriFragment : Fragment() {

    private val ui = Handler(Looper.getMainLooper())

    /** Runnable debounce SATU instance — bisa dibatalkan via removeCallbacks (API 1+;
     *  overload postDelayed ber-token butuh API 28 padahal minSdk 24). */
    private val debounceRunnable = Runnable { onQueryChanged(false) }
    private var prefs: SharedPreferences? = null
    private var provider = "all"
    private var query = ""
    private var hotLoaded = false

    private var netTracks: List<MusicTrack> = emptyList()
    private var netAlbums: List<MusicNet.NetAlbum> = emptyList()
    private var netArtists: List<String> = emptyList()
    private var resultFilter = 0 // 0 Lagu, 1 Album, 2 Artis

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?,
                              savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_m3_telusuri, container, false)
    }

    override fun onViewCreated(v: View, savedInstanceState: Bundle?) {
        super.onViewCreated(v, savedInstanceState)
        prefs = requireContext().getSharedPreferences("music_m3", android.content.Context.MODE_PRIVATE)
        provider = prefs?.getString("net_provider", "all") ?: "all"
        if (provider != "all" && !MusicRepo.searchProviders(requireContext()).contains(provider)) {
            provider = "all"
        }

        findViewById<RecyclerView>(R.id.rvResults).layoutManager = LinearLayoutManager(requireContext())
        val pages = findViewById<RecyclerView>(R.id.rvHotPages)
        pages.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        PagerSnapHelper().attachToRecyclerView(pages)
        pages.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                syncDots(lm.findFirstVisibleItemPosition())
            }
        })
        findViewById<RecyclerView>(R.id.rvHotArtists).layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)

        val chip = findViewById<TextView>(R.id.chipSource)
        chip.setOnClickListener { pickSource(chip) }
        updateSourceChip()

        val et = findViewById<EditText>(R.id.etNetQuery)
        et.setOnEditorActionListener { _, action, _ ->
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                onQueryChanged(true)
                true
            } else false
        }
        // SATU listener: segarkan tombol bersih + debounce ber-token (bisa dibatalkan).
        et.doAfterTextChanged { s ->
            query = s?.toString()?.trim() ?: ""
            findViewById<ImageButton>(R.id.btnNetClear).visibility =
                if (query.isEmpty()) View.GONE else View.VISIBLE
            ui.removeCallbacks(debounceRunnable)
            if (query.isEmpty()) {
                showExplore()
            } else {
                ui.postDelayed(debounceRunnable, 450)
            }
        }
        findViewById<ImageButton>(R.id.btnNetClear).setOnClickListener { et.setText("") }

        buildHistChips()
        M3Motion.collapseHeader(findViewById(R.id.m3Title), findViewById(R.id.exploreScroll))
        showExplore()
    }

    override fun onResume() {
        super.onResume()
        if (!hotLoaded && query.isBlank()) loadPopular()
    }

    override fun onPause() {
        ui.removeCallbacks(debounceRunnable)
        super.onPause()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : View> findViewById(id: Int): T = requireView().findViewById(id) as T

    // ================= sumber =================

    private fun updateSourceChip() {
        findViewById<TextView>(R.id.chipSource).text =
            if (provider == "all") getString(R.string.m3_search_source_all) else "$provider \u25BE"
    }

    private fun pickSource(anchor: View) {
        val pm = PopupMenu(requireContext(), anchor)
        val providers = MusicRepo.searchProviders(requireContext())
        pm.menu.add(0, 0, 0, getString(R.string.m3_search_source_all))
        providers.forEachIndexed { i, name -> pm.menu.add(0, i + 1, i + 1, name) }
        pm.setOnMenuItemClickListener { item: MenuItem ->
            provider = if (item.itemId == 0) "all" else providers[item.itemId - 1]
            prefs?.edit()?.putString("net_provider", provider)?.apply()
            updateSourceChip()
            if (query.isBlank()) loadPopular() else onQueryChanged(true)
            true
        }
        pm.show()
    }

    // ================= riwayat =================

    private fun history(): MutableList<String> {
        val raw = prefs?.getString("net_history", "") ?: ""
        return ArrayList(raw.split("\u0001").filter { it.isNotBlank() })
    }

    private fun saveHistory(q: String) {
        if (q.isBlank()) return
        val list = history()
        list.remove(q)
        list.add(0, q)
        while (list.size > 8) list.removeAt(list.size - 1)
        prefs?.edit()?.putString("net_history", list.joinToString("\u0001"))?.apply()
    }

    private fun buildHistChips() {
        val row = findViewById<LinearLayout>(R.id.histRow)
        row.removeAllViews()
        if (query.isNotBlank()) {
            // chip filter hasil
            val groups = listOf(
                getString(R.string.m3_res_group_songs) to netTracks.size,
                getString(R.string.m3_res_group_albums) to netAlbums.size,
                getString(R.string.m3_res_group_artists) to netArtists.size)
            groups.forEachIndexed { i, (label, n) ->
                row.addView(makeChip("$label ($n)", resultFilter == i) {
                    resultFilter = i
                    buildHistChips()
                    buildResults()
                })
            }
            return
        }
        val hist = history()
        if (hist.isNotEmpty()) {
            row.addView(makeChip(getString(R.string.m3_search_clear), false) {
                prefs?.edit()?.putString("net_history", "")?.apply()
                buildHistChips()
            })
            for (h in hist) {
                row.addView(makeChip(h, false) {
                    val et = findViewById<EditText>(R.id.etNetQuery)
                    et.setText(h)
                    et.setSelection(h.length)
                    onQueryChanged(true)
                })
            }
        }
    }

    private fun makeChip(text: String, selected: Boolean, onClick: () -> Unit): TextView {
        val d = resources.displayMetrics.density
        val tv = TextView(requireContext())
        tv.text = text
        tv.textSize = 12f
        tv.typeface = android.graphics.Typeface.create(tv.typeface, android.graphics.Typeface.BOLD)
        tv.setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
        tv.setBackgroundResource(if (selected) R.drawable.bg_m3_chip_on else R.drawable.bg_m3_chip)
        tv.setTextColor(requireContext().getColor(if (selected) R.color.gold_text else R.color.text_secondary))
        tv.isClickable = true
        tv.isFocusable = true
        tv.setOnClickListener { onClick() }
        tv.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { marginEnd = (8 * d).toInt() }
        return tv
    }

    // ================= eksplorasi (Hot) =================

    private fun showExplore() {
        buildHistChips()
        setLoading(false)
        findViewById<View>(R.id.rvResults).visibility = View.GONE
        findViewById<View>(R.id.resultsState).visibility = View.GONE
        findViewById<View>(R.id.exploreScroll).visibility = View.VISIBLE
        if (!hotLoaded) loadPopular()
    }

    /** Satu overlay penuh layar — dipakai eksplorasi dan pencarian. */
    private fun setLoading(on: Boolean) {
        val overlay = findViewById<View>(R.id.loadingOverlay)
        overlay.visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun loadPopular() {
        if (!isAdded) return
        setLoading(true)
        findViewById<View>(R.id.exploreBody).visibility = View.GONE
        findViewById<View>(R.id.exploreState).visibility = View.GONE
        MusicNet.popular { res ->
            if (!isAdded || isDetached) return@popular
            if (query.isNotBlank()) return@popular // pengguna sudah mengetik
            setLoading(false)
            hotLoaded = true
            val state = findViewById<ViewGroup>(R.id.exploreState)
            val body = findViewById<View>(R.id.exploreBody)
            val list = res ?: emptyList()
            if (res == null) {
                body.visibility = View.GONE
                state.visibility = View.VISIBLE
                States.show(state, States.error(requireContext(),
                    getString(R.string.m3_net_error_title),
                    getString(R.string.m3_net_error_body)) { loadPopular() })
            } else if (list.isEmpty()) {
                body.visibility = View.GONE
                state.visibility = View.VISIBLE
                States.show(state, States.empty(requireContext(), R.drawable.ic_globe,
                    getString(R.string.m3_search_empty_title),
                    getString(R.string.m3_net_error_body)))
            } else {
                state.visibility = View.GONE
                body.visibility = View.VISIBLE
                val pages = list.chunked(4)
                findViewById<RecyclerView>(R.id.rvHotPages).adapter =
                    M3HotPageAdapter(pages, onOpen = { t -> playNet(t, list) },
                        onMore = { t -> trackMenu(t, list) })
                buildDots(pages.size)
                // Artis membawa lagu wakilnya agar album art bisa dipakai sebagai avatar.
                val artists = list.mapNotNull { t -> t.netArtist?.let { n -> M3ArtistItem(n, t) } }
                    .distinctBy { it.name }.take(10)
                findViewById<RecyclerView>(R.id.rvHotArtists).adapter =
                    M3ArtistCircleAdapter(artists) { name ->
                        val et = findViewById<EditText>(R.id.etNetQuery)
                        et.setText(name)
                        et.setSelection(name.length)
                        onQueryChanged(true)
                    }
            }
        }
    }

    private fun buildDots(count: Int) {
        val row = findViewById<LinearLayout>(R.id.dotsRow)
        row.removeAllViews()
        val d = resources.displayMetrics.density
        for (i in 0 until count) {
            val dot = View(requireContext())
            dot.setBackgroundResource(if (i == 0) R.drawable.bg_m3_dot else R.drawable.bg_m3_dot_off)
            dot.layoutParams = LinearLayout.LayoutParams((7 * d).toInt(), (7 * d).toInt())
                .apply { marginEnd = (6 * d).toInt() }
            row.addView(dot)
        }
        row.visibility = if (count <= 1) View.GONE else View.VISIBLE
    }

    private fun syncDots(active: Int) {
        val row = findViewById<LinearLayout>(R.id.dotsRow)
        for (i in 0 until row.childCount) {
            row.getChildAt(i).setBackgroundResource(
                if (i == active) R.drawable.bg_m3_dot else R.drawable.bg_m3_dot_off)
        }
    }

    // ================= pencarian =================

    private fun onQueryChanged(submitted: Boolean) {
        if (!isAdded) return
        val et = findViewById<EditText>(R.id.etNetQuery)
        val q = et.text.toString().trim()
        query = q
        if (q.isEmpty()) {
            showExplore()
            return
        }
        if (submitted) {
            ui.removeCallbacks(debounceRunnable)
            saveHistory(q)
            buildHistChips()
        }
        doSearch()
    }

    private fun doSearch() {
        if (!isAdded || query.isBlank()) return
        val q = query
        findViewById<View>(R.id.exploreScroll).visibility = View.GONE
        findViewById<View>(R.id.rvResults).visibility = View.GONE
        // Skeleton shimmer, bukan spinner "∞" di layar kosong.
        val state = findViewById<ViewGroup>(R.id.resultsState)
        state.visibility = View.GONE
        setLoading(true)

        // mode lagu
        MusicNet.search(q, MusicNet.MODE_SONG, provider) { res ->
            if (!isAdded || isDetached || query != q) return@search
            netTracks = res.tracks
            // album hanya tersedia di Apple/Deezer (semua sumber pun tetap dicoba)
            MusicNet.search(q, MusicNet.MODE_ALBUM, provider) { res2 ->
                if (!isAdded || isDetached || query != q) return@search
                netAlbums = res2.albums
                netArtists = netTracks.mapNotNull { it.netArtist }.distinct().take(10)
                setLoading(false)
                state.visibility = View.GONE
                if (netTracks.isEmpty() && netAlbums.isEmpty()) {
                    findViewById<View>(R.id.rvResults).visibility = View.GONE
                    state.visibility = View.VISIBLE
                    States.show(state, States.empty(requireContext(), R.drawable.ic_search,
                        getString(R.string.m3_search_empty_title),
                        getString(R.string.m3_search_empty_body)))
                } else {
                    resultFilter = 0
                    buildHistChips()
                    buildResults()
                }
            }
        }
    }

    private fun buildResults() {
        if (!isAdded) return
        val rv = findViewById<RecyclerView>(R.id.rvResults)
        rv.visibility = View.VISIBLE
        findViewById<View>(R.id.resultsState).visibility = View.GONE
        when (resultFilter) {
            1 -> {
                if (netAlbums.isEmpty()) {
                    rv.visibility = View.GONE
                    showResultsEmpty()
                } else {
                    val rows = netAlbums.map { a ->
                        SimpleRow(R.drawable.music_album, a.title,
                            "${a.artist} · ${a.provider} · " +
                                (if (a.year.isNotBlank()) "${a.year} · " else "") +
                                MusicLogic.countLabel(a.trackCount))
                    }
                    rv.adapter = M3SimpleAdapter(rows, onOpen = { pos -> openAlbum(netAlbums[pos]) })
                }
            }
            2 -> {
                if (netArtists.isEmpty()) {
                    rv.visibility = View.GONE
                    showResultsEmpty()
                } else {
                    val items = netArtists.map { name ->
                        M3ArtistItem(name,
                            netTracks.firstOrNull { it.netArtist == name },
                            getString(R.string.m3_artist_label))
                    }
                    rv.adapter = M3ArtistRowAdapter(items) { name ->
                        val et = findViewById<EditText>(R.id.etNetQuery)
                        et.setText(name)
                        et.setSelection(name.length)
                        onQueryChanged(true)
                    }
                }
            }
            else -> {
                if (netTracks.isEmpty()) {
                    rv.visibility = View.GONE
                    showResultsEmpty()
                } else {
                    rv.adapter = M3TrackAdapter(netTracks, onOpen = { t -> playNet(t, netTracks) },
                        onMore = { t -> trackMenu(t, netTracks) })
                }
            }
        }
    }

    private fun showResultsEmpty() {
        val state = findViewById<ViewGroup>(R.id.resultsState)
        state.visibility = View.VISIBLE
        States.show(state, States.empty(requireContext(), R.drawable.ic_search,
            getString(R.string.m3_search_empty_title),
            getString(R.string.m3_search_empty_body)))
    }

    private fun openAlbum(a: MusicNet.NetAlbum) {
        val act = requireActivity()
        MusicNet.albumTracks(a) { tracks ->
            if (!isAdded || isDetached) return@albumTracks
            val list = tracks ?: return@albumTracks
            MusicSheets.listSheet(act, a.title,
                "${a.artist} · ${a.provider}", listOf(
                    MusicSheets.SheetItem(R.drawable.music_play, getString(R.string.m3_more_play), onClick = {
                        if (list.isNotEmpty()) playNet(list[0], list)
                    }),
                    MusicSheets.SheetItem(R.drawable.ic_download, getString(R.string.m3_more_download), onClick = {
                        Toast.makeText(act, getString(R.string.m3_net_dl_start), Toast.LENGTH_SHORT).show()
                        MusicNet.downloadAlbum(act, list, a, { _, _ -> }, { _, msg ->
                            Toast.makeText(act, msg, Toast.LENGTH_SHORT).show()
                        })
                    })))
        }
    }

    // ================= pemutar & aksi =================

    private fun playNet(t: MusicTrack, queue: List<MusicTrack>) {
        val a = requireActivity()
        if (!t.netFull) Toast.makeText(a, getString(R.string.music_net_upgrading), Toast.LENGTH_SHORT).show()
        MusicNet.withFullStream(t) { first ->
            if (!isAdded || isDetached) return@withFullStream
            MusicPlayer.play(first, queue)
            // Panaskan cache lirik saat lagu mulai, agar layar Lirik tidak menunggu lama.
            MusicLyrics.load(first) {}
            // Argumen judul wajib (dulu "%1$s" tampil mentah); pemutaran nyata = toast biasa.
            android.widget.Toast.makeText(a, getString(
                if (first.netFull) R.string.music_net_playing_full
                else R.string.music_net_playing, first.title), android.widget.Toast.LENGTH_SHORT).show()
            M3Motion.openNowPlaying(a, null)
            MusicNet.upgradeQueue(queue) { up ->
                if (MusicPlayer.current?.id == first.id) {
                    com.novera.app.util.MusicSession.syncQueue(up)
                }
            }
        }
    }

    private fun trackMenu(t: MusicTrack, queue: List<MusicTrack>) {
        val act = requireActivity()
        MusicSheets.listSheet(act, t.title,
            t.netArtist ?: getString(R.string.music_unknown_artist), listOf(
                MusicSheets.SheetItem(R.drawable.music_play, getString(R.string.m3_more_play), onClick = {
                    playNet(t, queue)
                }),
                MusicSheets.SheetItem(R.drawable.ic_add, getString(R.string.m3_more_queue), onClick = {
                    MusicPlayer.addToQueue(t)
                    Toast.makeText(act, getString(R.string.m3_more_queue), Toast.LENGTH_SHORT).show()
                }),
                MusicSheets.SheetItem(R.drawable.ic_download, getString(R.string.m3_more_download), onClick = {
                    if (MusicNet.isDownloadable(t)) {
                        MusicSheets.downloadSheet(act, t)
                    } else if (t.netProvider == MusicRepo.SRC_YT || t.netProvider == MusicRepo.SRC_RADIO) {
                        // v0.9.31: pesan jujur untuk sumber streaming (YT Music / Radio)
                        Toast.makeText(act, getString(R.string.m3_dl_stream_only,
                            t.netProvider ?: getString(R.string.m3_search_source_all)),
                            Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(act, getString(R.string.m3_dl_preview_only), Toast.LENGTH_SHORT).show()
                    }
                }),
                MusicSheets.SheetItem(R.drawable.ic_send, getString(R.string.m3_more_share), onClick = {
                    val send = Intent(Intent.ACTION_SEND)
                    send.type = "text/plain"
                    send.putExtra(Intent.EXTRA_TEXT,
                        "${t.title} — ${t.netArtist ?: ""} (Novera Music)")
                    act.startActivity(Intent.createChooser(send, getString(R.string.m3_more_share)))
                })))
    }
}
