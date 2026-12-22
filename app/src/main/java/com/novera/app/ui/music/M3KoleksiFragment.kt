package com.novera.app.ui.music

import android.content.SharedPreferences
import android.os.Bundle
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.data.MusicAlbum
import com.novera.app.data.MusicArtist
import com.novera.app.data.MusicMockData
import com.novera.app.data.MusicPlaylist
import com.novera.app.data.MusicTrack
import com.novera.app.util.Ext
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicPlayer

/**
 * M3KoleksiFragment (v0.9.28) — KOLEKSI terpadu Material 3 Expressive:
 * satu halaman untuk Lagu / Album / Artis / Genre / Playlist / Folder dengan:
 *  - chip kategori + hitungan NYATA per kategori (klik -> fade-through antar kategori).
 *  - pil pencarian: MusicLogic.search ke SEMUA kategori sekaligus (hasil jujur —
 *    tanpa bug "Tidak ada hasil untuk \"\"" karena query kosong tidak pernah memicu
 *    teks no-results).
 *  - kategori Lagu: sortir (Terbaru/Nama/Artis/Durasi) + filter (Semua/Favorit/Baru)
 *    + toggle Daftar/Grid + header seksi nama folder + banner Writing Ambience.
 *  - Genre: kartu suasana dari tag lagu nyata dengan pil "Putar" (putar suasana).
 *  - Playlist & Folder: baris + aksi buka detail / putar langsung.
 */
class M3KoleksiFragment : Fragment() {

    private val tick = { if (isAdded && !isDetached) refreshLight() }

    private var category = 0
    private var sortIdx = MusicLogic.SORT_ADDED
    private var filterIdx = MusicLogic.FILTER_ALL
    private var gridMode = false
    private var preset: String? = null
    private var query = ""

    private lateinit var chipRow: LinearLayout
    private lateinit var sortChips: LinearLayout
    private lateinit var sortScroll: HorizontalScrollView
    private lateinit var toolRow: View
    private lateinit var bannerSongs: View

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?,
                              savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_m3_koleksi, container, false)
    }

    override fun onViewCreated(v: View, savedInstanceState: Bundle?) {
        super.onViewCreated(v, savedInstanceState)
        chipRow = v.findViewById(R.id.chipRow)
        sortChips = v.findViewById(R.id.sortChips)
        sortScroll = v.findViewById(R.id.sortScroll)
        toolRow = v.findViewById(R.id.toolRow)
        bannerSongs = v.findViewById(R.id.bannerSongs)

        findViewById<RecyclerView>(R.id.rvSongs).layoutManager = LinearLayoutManager(requireContext())
        findViewById<RecyclerView>(R.id.rvAlbums).layoutManager = GridLayoutManager(requireContext(), 2)
        findViewById<RecyclerView>(R.id.rvArtists).layoutManager = LinearLayoutManager(requireContext())
        findViewById<RecyclerView>(R.id.rvGenres).layoutManager = LinearLayoutManager(requireContext())
        findViewById<RecyclerView>(R.id.rvPlaylists).layoutManager = LinearLayoutManager(requireContext())
        findViewById<RecyclerView>(R.id.rvFolders).layoutManager = LinearLayoutManager(requireContext())
        findViewById<RecyclerView>(R.id.rvResults).layoutManager = LinearLayoutManager(requireContext())

        v.findViewById<ImageButton>(R.id.btnFolders).setOnClickListener {
            Ext.go(requireActivity(), MusicFoldersActivity::class.java)
        }
        v.findViewById<View>(R.id.bannerSongs).setOnClickListener {
            Ext.go(requireActivity(), MusicWritingAmbienceActivity::class.java)
        }
        v.findViewById<ImageButton>(R.id.btnListGrid).setOnClickListener {
            gridMode = !gridMode
            render()
        }
        val et = v.findViewById<EditText>(R.id.etM3Search)
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                query = s?.toString()?.trim() ?: ""
                v.findViewById<ImageButton>(R.id.btnClearSearch).visibility =
                    if (query.isEmpty()) View.GONE else View.VISIBLE
                render()
            }
        })
        v.findViewById<ImageButton>(R.id.btnClearSearch).setOnClickListener {
            et.setText("")
        }

        buildChips()
        render()
    }

    override fun onResume() {
        super.onResume()
        MusicPlayer.addListener(tick)
        render()
    }

    override fun onPause() {
        MusicPlayer.removeListener(tick)
        super.onPause()
    }

    /**
     * Tick pemutar tidak boleh membangun ulang daftar setiap 250 ms: itu yang membuat
     * posisi scroll melompat ke atas. Hanya segarkan bila status favorit benar-benar
     * berubah, dan kembalikan posisi scroll yang sedang dilihat pengguna.
     */
    private var favSignature = ""

    private fun refreshLight() {
        if (query.isNotBlank()) return
        val sig = MusicMockData.tracks.joinToString("") { if (it.favorite) "1" else "0" }
        if (sig == favSignature) return
        favSignature = sig
        val rv = currentList() ?: run { render(); return }
        val lm = rv.layoutManager as? LinearLayoutManager
        val pos = lm?.findFirstVisibleItemPosition() ?: 0
        val offset = lm?.findViewByPosition(pos)?.top ?: 0
        render()
        (currentList()?.layoutManager as? LinearLayoutManager)
            ?.scrollToPositionWithOffset(pos, offset)
    }

    private fun currentList(): RecyclerView? {
        val v = view ?: return null
        return when (category) {
            0 -> v.findViewById<RecyclerView>(R.id.rvSongs)
            1 -> v.findViewById<RecyclerView>(R.id.rvAlbums)
            2 -> v.findViewById<RecyclerView>(R.id.rvArtists)
            3 -> v.findViewById<RecyclerView>(R.id.rvGenres)
            4 -> v.findViewById<RecyclerView>(R.id.rvPlaylists)
            else -> v.findViewById<RecyclerView>(R.id.rvFolders)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : View> findViewById(id: Int): T = requireView().findViewById(id) as T

    // ================= chip =================

    private fun chip(text: String, selected: Boolean, onClick: () -> Unit): TextView {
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

    private fun buildChips() {
        chipRow.removeAllViews()
        val labels = listOf(
            getString(R.string.m3_chip_songs) to MusicMockData.tracks.size,
            getString(R.string.m3_chip_albums) to MusicMockData.albums.size,
            getString(R.string.m3_chip_artists) to MusicMockData.artists.size,
            getString(R.string.m3_chip_genres) to genreTags().size,
            getString(R.string.m3_chip_playlists) to MusicMockData.playlists.size,
            getString(R.string.m3_chip_folders) to MusicMockData.folders.size)
        labels.forEachIndexed { i, (label, n) ->
            chipRow.addView(chip("$label ($n)", i == category) {
                category = i
                query = ""
                (findViewById(R.id.etM3Search) as EditText).setText("")
                buildChips()
                M3Motion.fadeThrough(findViewById(R.id.koleksiContent)) { render() }
            })
        }
    }

    private fun buildSortChips() {
        sortChips.removeAllViews()
        val sorts = listOf(
            getString(R.string.m3_sort_recent) to MusicLogic.SORT_ADDED,
            getString(R.string.m3_sort_name) to MusicLogic.SORT_NAME,
            getString(R.string.m3_sort_artist) to MusicLogic.SORT_ARTIST,
            getString(R.string.m3_sort_duration) to MusicLogic.SORT_DURATION)
        sorts.forEach { (label, idx) ->
            sortChips.addView(chip(label, sortIdx == idx) {
                sortIdx = idx
                render()
            })
        }
        sortChips.addView(divider())
        val filters = listOf(
            getString(R.string.m3_filter_all) to MusicLogic.FILTER_ALL,
            getString(R.string.m3_filter_fav) to MusicLogic.FILTER_FAVORITE,
            getString(R.string.m3_filter_new) to MusicLogic.FILTER_NEW)
        filters.forEach { (label, idx) ->
            sortChips.addView(chip(label, filterIdx == idx) {
                filterIdx = idx
                render()
            })
        }
        preset?.let { p ->
            sortChips.addView(divider())
            sortChips.addView(chip("$p \u2715", true) {
                preset = null
                render()
            })
        }
    }

    private fun divider(): View {
        val d = resources.displayMetrics.density
        return View(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams((1 * d).toInt(), (24 * d).toInt())
                .apply { marginStart = (4 * d).toInt(); marginEnd = (10 * d).toInt() }
            setBackgroundColor(requireContext().getColor(R.color.border))
        }
    }

    // ================= render utama =================

    private fun render() {
        val isSongs = category == 0
        toolRow.visibility = if (isSongs && query.isBlank()) View.VISIBLE else View.GONE
        sortScroll.visibility = if (isSongs && query.isBlank()) View.VISIBLE else View.GONE
        bannerSongs.visibility = if (isSongs && query.isBlank()) View.VISIBLE else View.GONE
        if (isSongs) {
            buildSortChips()
            val name = lastWritingName()
            findViewById<TextView>(R.id.tvWritingName).text = name
        }
        if (query.isNotBlank()) {
            renderSearch()
            return
        }
        findViewById<View>(R.id.rvResults).visibility = View.GONE
        when (category) {
            0 -> renderSongs()
            1 -> renderAlbums()
            2 -> renderArtists()
            3 -> renderGenres()
            4 -> renderPlaylists()
            else -> renderFolders()
        }
    }

    private fun hideAllLists() {
        listOf(R.id.rvSongs, R.id.rvAlbums, R.id.rvArtists, R.id.rvGenres,
            R.id.rvPlaylists, R.id.rvFolders, R.id.rvResults).forEach {
            findViewById<View>(it).visibility = View.GONE
        }
        findViewById<View>(R.id.tvListEmpty).visibility = View.GONE
    }

    private fun showList(id: Int): RecyclerView {
        findViewById<View>(id).visibility = View.VISIBLE
        return findViewById(id)
    }

    private fun showEmpty(msg: String, resetLabel: String?, onReset: (() -> Unit)?) {
        val tv = findViewById<TextView>(R.id.tvListEmpty)
        tv.text = msg
        tv.visibility = View.VISIBLE
        // tombol reset digambar sebagai chip di bawah teks
        if (resetLabel != null && onReset != null) {
            val btn = chip(resetLabel, false, onReset)
            val wrap = findViewById<LinearLayout>(R.id.koleksiContent)
            wrap.post { } // chips hidup di bar sortir; tombol reset teks saja
            tv.setOnClickListener { onReset?.invoke() }
        }
    }

    // ================= kategori Lagu =================

    private fun renderSongs() {
        hideAllLists()
        val base = if (preset != null) MusicMockData.tracksWithPreset(preset!!)
        else MusicLogic.applyFilter(MusicMockData.tracks, filterIdx)
        val sorted = MusicLogic.applySort(base, sortIdx,
            albumName = { t -> t.albumId?.let { MusicMockData.album(it)?.name } ?: "" },
            artistName = { t -> t.netArtist ?: MusicMockData.artist(t.artistId)?.name ?: "" },
            recentRank = { t ->
                val i = MusicMockData.recentOrder.indexOf(t.id)
                if (i < 0) Int.MAX_VALUE else i
            })
        val rv = showList(R.id.rvSongs)
        findViewById<TextView>(R.id.tvTotal).text = getString(R.string.m3_total_fmt, sorted.size)
        if (sorted.isEmpty()) {
            showEmpty(getString(R.string.m3_filter_empty_title),
                getString(R.string.m3_filter_empty_body) + " " + getString(R.string.m3_filter_all)) {
                filterIdx = MusicLogic.FILTER_ALL
                preset = null
                render()
            }
            rv.adapter = null
            return
        }
        if (gridMode) {
            rv.layoutManager = GridLayoutManager(requireContext(), 2)
            rv.adapter = M3CoverAdapter(sorted, onOpen = { t -> playDemo(t) },
                onMore = { t -> trackMenu(t) }).apply {
                coverWidth = -1
                coverHeight = 160
            }
        } else {
            rv.layoutManager = LinearLayoutManager(requireContext())
            rv.adapter = M3SongListAdapter(groupByFolder(sorted), onOpen = { t -> playDemo(t) },
                onMore = { t -> trackMenu(t) })
        }
    }

    /** Header seksi = nama folder lagu (data nyata dari pindai). */
    private fun groupByFolder(tracks: List<MusicTrack>): List<SongRow> {
        val rows = ArrayList<SongRow>()
        var lastFolder = ""
        for (t in tracks) {
            val fname = MusicMockData.folder(t.folderId)?.name ?: ""
            if (fname != lastFolder) {
                if (fname.isNotEmpty()) rows.add(SongRow.Header(fname))
                lastFolder = fname
            }
            rows.add(SongRow.Song(t))
        }
        return rows
    }

    // ================= kategori lain =================

    private fun renderAlbums() {
        hideAllLists()
        val albums = MusicMockData.albums.sortedBy { it.name.lowercase() }
        findViewById<TextView>(R.id.tvTotal).text =
            MusicLogic.countLabel(albums.size) + " " + getString(R.string.m3_chip_albums).lowercase()
        showList(R.id.rvAlbums).adapter = M3AlbumGridAdapter(albums) { a ->
            Ext.go(requireActivity(), MusicAlbumDetailActivity::class.java, "aid" to a.id)
        }
    }

    private fun renderArtists() {
        hideAllLists()
        val artists = MusicMockData.artists.sortedBy { it.name.lowercase() }
        findViewById<TextView>(R.id.tvTotal).text =
            MusicLogic.countLabel(artists.size) + " " + getString(R.string.m3_chip_artists).lowercase()
        showList(R.id.rvArtists).adapter = M3ArtistAdapter(artists) { a ->
            Ext.go(requireActivity(), MusicArtistDetailActivity::class.java, "arid" to a.id)
        }
    }

    /** Tag suasana nyata dari lagu (demo: Instrumental/Piano/…; pindai: Lainnya). */
    private fun genreTags(): List<String> {
        val counts = HashMap<String, Int>()
        for (t in MusicMockData.tracks) counts[t.tag] = (counts[t.tag] ?: 0) + 1
        return counts.entries.sortedByDescending { it.value }.map { it.key }.filter { it.isNotBlank() }
    }

    private fun renderGenres() {
        hideAllLists()
        val tags = genreTags()
        findViewById<TextView>(R.id.tvTotal).text =
            MusicLogic.countLabel(tags.size) + " " + getString(R.string.m3_chip_genres).lowercase()
        val rows = tags.map { tag ->
            val n = MusicMockData.tracksWithPreset(tag).size
            SimpleRow(R.drawable.music_note, tag,
                MusicLogic.countLabel(n) + " · " + getString(R.string.m3_play_folder),
                getString(R.string.m3_more_play))
        }
        showList(R.id.rvGenres).adapter = M3SimpleAdapter(rows,
            onOpen = { pos -> openPreset(tags[pos]) },
            onAction = { pos -> openPreset(tags[pos]) })
    }

    private fun openPreset(tag: String) {
        preset = tag
        category = 0
        buildChips()
        M3Motion.fadeThrough(findViewById(R.id.koleksiContent)) { render() }
    }

    private fun renderPlaylists() {
        hideAllLists()
        val pls = MusicMockData.playlists
        val rows = ArrayList<SimpleRow>()
        rows.add(SimpleRow(R.drawable.ic_add, getString(R.string.m3_pl_manage),
            getString(R.string.m3_pl_empty_body)))
        for (p in pls) {
            rows.add(SimpleRow(R.drawable.music_playlist, p.name,
                MusicLogic.countLabel(p.trackIds.size) + " · " + p.updatedLabel))
        }
        findViewById<TextView>(R.id.tvTotal).text =
            MusicLogic.countLabel(pls.size) + " " + getString(R.string.m3_chip_playlists).lowercase()
        showList(R.id.rvPlaylists).adapter = M3SimpleAdapter(rows,
            onOpen = { pos ->
                if (pos == 0) Ext.go(requireActivity(), MusicPlaylistsActivity::class.java)
                else Ext.go(requireActivity(), MusicPlaylistDetailActivity::class.java,
                    "pid" to pls[pos - 1].id)
            })
    }

    private fun renderFolders() {
        hideAllLists()
        val folders = MusicMockData.folders
        val rows = folders.map { f ->
            SimpleRow(R.drawable.music_folder, f.name, f.path, getString(R.string.m3_play_folder))
        }
        findViewById<TextView>(R.id.tvTotal).text =
            MusicLogic.countLabel(folders.size) + " " + getString(R.string.m3_chip_folders).lowercase()
        showList(R.id.rvFolders).adapter = M3SimpleAdapter(rows,
            onOpen = { pos ->
                Ext.go(requireActivity(), MusicFolderDetailActivity::class.java,
                    "fid" to folders[pos].id)
            },
            onAction = { pos -> playFolder(folders[pos]) })
    }

    private fun playFolder(f: com.novera.app.data.MusicFolder) {
        val tracks = MusicMockData.tracksOfFolder(f.id).filter { !it.unsupported }
        if (tracks.isEmpty()) return
        MusicSheets.playTrackDemo(requireActivity(), tracks[0], tracks)
    }

    // ================= pencarian lokal (jujur) =================

    private fun renderSearch() {
        hideAllLists()
        toolRow.visibility = View.GONE
        sortScroll.visibility = View.GONE
        bannerSongs.visibility = View.GONE
        val results = MusicLogic.search(query,
            MusicMockData.tracks, MusicMockData.albums, MusicMockData.artists,
            MusicMockData.playlists, MusicMockData.folders)
        findViewById<TextView>(R.id.tvTotal).text = MusicLogic.countLabel(results.size)
        if (results.isEmpty()) {
            showEmpty(getString(R.string.m3_search_empty_title) + "\n" +
                getString(R.string.m3_search_empty_body), null, null)
            return
        }
        showList(R.id.rvResults).adapter = M3SearchAdapter(results) { r ->
            openSearchResult(r)
        }
    }

    private fun openSearchResult(r: MusicLogic.SearchResult) {
        val a = requireActivity()
        when (r.kind) {
            MusicLogic.ResultKind.TRACK -> MusicMockData.track(r.id)?.let { playDemo(it) }
            MusicLogic.ResultKind.ALBUM -> Ext.go(a, MusicAlbumDetailActivity::class.java, "aid" to r.id)
            MusicLogic.ResultKind.ARTIST -> Ext.go(a, MusicArtistDetailActivity::class.java, "arid" to r.id)
            MusicLogic.ResultKind.PLAYLIST -> Ext.go(a, MusicPlaylistDetailActivity::class.java, "pid" to r.id)
            else -> Ext.go(a, MusicFolderDetailActivity::class.java, "fid" to r.id)
        }
    }

    // ================= util =================

    private fun lastWritingName(): String {
        val plId = MusicMockData.lastWritingPlaylistId
        val trId = MusicMockData.lastWritingTrackId
        val pl = plId?.let { MusicMockData.playlist(it) }
        val tr = trId?.let { MusicMockData.track(it) }
        return when {
            pl != null && pl.trackIds.isNotEmpty() ->
                pl.name + " · " + getString(R.string.music_hub_writing_playlist)
            tr != null -> tr.title + " · " + getString(R.string.music_hub_writing_track)
            else -> getString(R.string.music_hub_writing_none)
        }
    }

    private fun playDemo(t: MusicTrack) {
        MusicSheets.playTrackDemo(requireActivity(), t, MusicMockData.tracks)
    }

    private fun trackMenu(t: MusicTrack) {
        val a = requireActivity()
        MusicSheets.trackActions(a, t,
            onPlay = { playDemo(t) },
            onPlayNext = { MusicPlayer.playNextInQueue(t) },
            onAddQueue = { MusicPlayer.addToQueue(t) },
            onAddPlaylist = { Ext.go(a, MusicPickerActivity::class.java,
                "mode" to MusicPickerActivity.MODE_ADD_TO_PLAYLIST, "tid" to t.id) },
            onDetails = { MusicSheets.trackDetails(a, t) },
            onOpenAlbum = { t.albumId?.let { al -> Ext.go(a, MusicAlbumDetailActivity::class.java, "aid" to al) } },
            onOpenArtist = { Ext.go(a, MusicArtistDetailActivity::class.java, "arid" to t.artistId) }
        )
    }
}
