package com.novera.app.ui.music

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import com.novera.app.ui.widget.NoveraInfinityLoaderView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.novera.app.R
import com.novera.app.data.MusicTrack
import com.novera.app.util.Ext
import com.novera.app.util.MusicNet
import com.novera.app.util.MusicPlayer
import com.novera.app.util.MusicRepo

/**
 * MusicNetActivity (r1.9) — layar "Musik Internet" multi-provider:
 * - Mode LAGU: gabungan Apple (preview resmi 30 dtk) + Deezer (preview resmi 30 dtk) +
 *   Audius (lagu PENUH — streaming & unduhan gratis/legal dari musisi independen).
 *   v0.9.27: + Wikimedia Commons (lagu penuh legal) + MusicBrainz (metadata → Audius)
 *   + Radio Browser (siaran langsung) + Internet Archive (kini bisa dicari).
 * - Mode ALBUM: cari album di Apple/Deezer → ketuk album → sheet berisi daftar lagu,
 *   bisa Unduh Album (berurutan, tersimpan di Music/Novera/<Album> + cover.jpg) atau
 *   memilih unduh satu lagu saja.
 * - Chip sumber (Semua/Apple/Deezer/Audius) tersimpan di SharedPreferences — setting
 *   pencarian ikut saat layar dibuka lagi.
 * - Lirik LRCLIB dicocokkan dengan durasi lagu (r1.9) agar tampil pas.
 * - Ketuk baris lagu → putar sekarang dengan antrean seluruh daftar → Now Playing.
 * - r1.10 "versi penuh": lagu Apple/Deezer (preview 30 dtk) otomatis dicocokkan ke Audius
 *   saat diputar/unduh — ketemu versi penuhnya → pakai itu; tidak → preview 30 dtk.
 *   Baris bertanda "(preview 30 dtk)" / "(penuh)" supaya jelas sumber yang diputar;
 *   stasiun radio (v0.9.27) bertanda "(Live)".
 * - v0.9.11: tombol unduh membuka sheet "Download Dari" (sumber & kualitas dipilih
 *   di sana); sumber yang dilepas di Repo Sumber hilang dari pemilih provider.
 * - Empty/error state jujur: saran mengetik pencarian / tombol coba lagi (cek kuota).
 */
class MusicNetActivity : AppCompatActivity() {

    private val STATE_LOADING = 0
    private val STATE_LIST = 1
    private val STATE_EMPTY = 2
    private val STATE_ERROR = 3

    private val PREFS = "music_net"

    private var mode = MusicNet.MODE_SONG
    private var provider = "all"
    private var items: List<MusicTrack> = emptyList()
    private var albums: List<MusicNet.NetAlbum> = emptyList()
    private var adapter: NetAdapter? = null
    private var sectionLabel: TextView? = null
    private var searchBox: EditText? = null
    private var chipSongs: TextView? = null
    private var chipAlbums: TextView? = null
    private var chipProvider: TextView? = null
    private var stateWrap: LinearLayout? = null
    private var stateIcon: ImageView? = null
    private var stateText: TextView? = null
    private var stateRetry: TextView? = null
    private var progress: NoveraInfinityLoaderView? = null
    private var rv: RecyclerView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_net)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        sectionLabel = findViewById(R.id.netSection)
        searchBox = findViewById(R.id.netSearch)
        chipSongs = findViewById(R.id.netModeSongs)
        chipAlbums = findViewById(R.id.netModeAlbums)
        chipProvider = findViewById(R.id.netProviderChip)
        stateWrap = findViewById(R.id.netStateWrap)
        stateIcon = findViewById(R.id.netStateIcon)
        stateText = findViewById(R.id.netStateText)
        stateRetry = findViewById(R.id.netRetry)
        progress = findViewById(R.id.netProgress)
        rv = findViewById(R.id.netRv)
        rv?.layoutManager = LinearLayoutManager(this)
        adapter = NetAdapter()
        rv?.adapter = adapter
        findViewById<View>(R.id.netSearchBtn).setOnClickListener { doSearch() }
        searchBox?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { doSearch(); true } else false
        }
        val p = getSharedPreferences(PREFS, MODE_PRIVATE)
        mode = p.getInt("mode", MusicNet.MODE_SONG)
        provider = p.getString("provider", "all") ?: "all"
        refreshChips()
        chipSongs?.setOnClickListener { setMode(MusicNet.MODE_SONG) }
        chipAlbums?.setOnClickListener { setMode(MusicNet.MODE_ALBUM) }
        chipProvider?.setOnClickListener { pickProvider() }
        stateRetry?.setOnClickListener {
            val q = searchBox?.text?.toString()?.trim() ?: ""
            if (q.isEmpty()) loadPopular() else doSearch()
        }
        if (mode == MusicNet.MODE_ALBUM) {  // mode album: populer hanya untuk lagu
            sectionLabel?.setText(R.string.music_net_results_albums)
            setState(STATE_EMPTY)
            stateText?.setText(R.string.music_net_empty)
        } else loadPopular()
    }

    // ---------- pengaturan pencarian (r1.9) ----------

    private fun setMode(m: Int) {
        if (mode == m) return
        mode = m
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("mode", mode).apply()
        refreshChips()
        val q = searchBox?.text?.toString()?.trim() ?: ""
        if (q.isEmpty()) {
            if (mode == MusicNet.MODE_SONG) loadPopular()
            else {
                items = emptyList(); albums = emptyList(); adapter?.notifyDataSetChanged()
                sectionLabel?.setText(R.string.music_net_results_albums)
                setState(STATE_EMPTY)
                stateText?.setText(R.string.music_net_empty)
            }
        } else doSearch()
    }

    private fun refreshChips() {
        val selColor = ContextCompat.getColor(this, R.color.text_primary)
        val dimColor = ContextCompat.getColor(this, R.color.text_secondary)
        chipSongs?.isSelected = mode == MusicNet.MODE_SONG
        chipAlbums?.isSelected = mode == MusicNet.MODE_ALBUM
        chipSongs?.setTextColor(if (mode == MusicNet.MODE_SONG) selColor else dimColor)
        chipAlbums?.setTextColor(if (mode == MusicNet.MODE_ALBUM) selColor else dimColor)
        chipProvider?.text = if (provider == "all") getString(R.string.music_net_prov_all) else provider + " ▾"
    }

    private fun pickProvider() {
        val pm = PopupMenu(this, chipProvider)
        // v0.9.11: sumber yang DILEPAS di Repo Sumber hilang dari pemilih ini (nyata).
        val values = arrayListOf("all") + MusicRepo.searchProviders(this)
        val labels = arrayListOf(getString(R.string.music_net_prov_all)) + values.drop(1)
        for (i in values.indices) pm.menu.add(0, i, i, labels[i])
        pm.setOnMenuItemClickListener { mi ->
            provider = values[mi.itemId]
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("provider", provider).apply()
            refreshChips()
            val q = searchBox?.text?.toString()?.trim() ?: ""
            if (q.isEmpty()) {
                if (mode == MusicNet.MODE_SONG) loadPopular()
                else { items = emptyList(); albums = emptyList(); adapter?.notifyDataSetChanged(); setState(STATE_EMPTY) }
            } else doSearch()
            true
        }
        pm.show()
    }

    // ---------- pemuatan ----------

    private fun loadPopular() {
        setState(STATE_LOADING)
        MusicNet.popular { res -> handlePopular(res) }
    }

    private fun doSearch() {
        val q = searchBox?.text?.toString()?.trim() ?: ""
        if (q.isEmpty()) return
        // jujur: hanya Apple/Deezer yang punya pencarian album — sumber lain → saran mode Lagu
        val noAlbum = provider != "all" &&
            provider != MusicNet.PROV_APPLE && provider != MusicNet.PROV_DEEZER
        if (mode == MusicNet.MODE_ALBUM && noAlbum) {
            items = emptyList(); albums = emptyList(); adapter?.notifyDataSetChanged()
            sectionLabel?.setText(R.string.music_net_results_albums)
            setState(STATE_EMPTY)
            stateText?.setText(R.string.music_net_no_albums)
            return
        }
        setState(STATE_LOADING)
        MusicNet.search(q, mode, provider) { res -> handleResult(res) }
    }

    private fun handlePopular(res: List<MusicTrack>?) {
        if (res == null) { setState(STATE_ERROR); return }
        if (res.isEmpty()) { setState(STATE_EMPTY); return }
        items = res
        albums = emptyList()
        adapter?.notifyDataSetChanged()
        sectionLabel?.setText(R.string.music_net_popular)
        setState(STATE_LIST)
    }

    private fun handleResult(res: MusicNet.NetSearch) {
        if (mode == MusicNet.MODE_ALBUM) {
            albums = res.albums
            items = emptyList()
            adapter?.notifyDataSetChanged()
            if (albums.isEmpty()) { setState(STATE_EMPTY); stateText?.setText(R.string.music_net_no_albums); return }
            sectionLabel?.setText(R.string.music_net_results_albums)
        } else {
            items = res.tracks
            albums = emptyList()
            adapter?.notifyDataSetChanged()
            if (items.isEmpty()) { setState(STATE_EMPTY); return }
            sectionLabel?.setText(R.string.music_net_results)
        }
        setState(STATE_LIST)
    }

    private fun setState(state: Int) {
        progress?.visibility = if (state == STATE_LOADING) View.VISIBLE else View.GONE
        rv?.visibility = if (state == STATE_LIST) View.VISIBLE else View.GONE
        stateWrap?.visibility = if (state == STATE_LOADING || state == STATE_LIST) View.GONE else View.VISIBLE
        if (state == STATE_EMPTY) {
            stateIcon?.setImageResource(R.drawable.ic_globe)
            stateText?.setText(R.string.music_net_empty)
            stateRetry?.visibility = View.GONE
        } else if (state == STATE_ERROR) {
            stateIcon?.setImageResource(R.drawable.ic_cloud_off)
            stateText?.setText(R.string.music_net_error)
            stateRetry?.visibility = View.VISIBLE
        }
    }

    // ---------- aksi ----------

    /** Putar sekarang dengan antrean `queue` → Now Playing (lirik/stop/skip lengkap).
     *  r1.10: sebelum memutar, lagu dicocokkan dulu ke Audius untuk versi PENUH
     *  (fallback preview 30 dtk); sisa antrean dinaikkan di latar belakang.
     *  v0.9.27: radio langsung (netFull + durasi 0) langsung diputar tanpa "upgrade". */
    private fun playFrom(t: MusicTrack, queue: List<MusicTrack>) {
        if (!t.netFull && t.streamUrl != null) {
            Toast.makeText(this, getString(R.string.music_net_upgrading), Toast.LENGTH_SHORT).show()
        }
        MusicNet.withFullStream(t) { first ->
            val q = queue.map { if (it.id == first.id) first else it }
            MusicPlayer.play(first, q)
            val msgRes = if (first.netFull) R.string.music_net_playing_full else R.string.music_net_playing
            Toast.makeText(this, getString(msgRes, first.title), Toast.LENGTH_SHORT).show()
            Ext.go(this, MusicNowPlayingActivity::class.java)
            upgradeQueueInBackground(q, first)
        }
    }

    /** r1.10: setelah lagu pertama jalan, sisa antrean ikut dicarikan versi penuh (latar
     *  belakang) lalu antrean pemutar diganti — lagu berikutnya tak lagi "dipotong" 30 dtk. */
    private fun upgradeQueueInBackground(q: List<MusicTrack>, first: MusicTrack) {
        if (q.none { !it.netFull && it.streamUrl != null && it.id != first.id }) return
        MusicNet.upgradeQueue(q) { up ->
            // batal bila pengguna sudah memutar daftar/itu lagu lain (jangan timpa antrean baru)
            if (MusicPlayer.current?.id == first.id && MusicPlayer.queue.size == q.size) {
                MusicPlayer.queue = up
            }
        }
    }

    private fun playNow(t: MusicTrack) = playFrom(t, items)

    /** v0.9.27: penanda sumber di subjudul baris — radio langsung mendapat "Live",
     *  bukan "penuh"/"preview" (siaran langsung bukan keduanya). */
    private fun sourceBadge(t: MusicTrack): String? {
        val p = t.netProvider ?: return null
        if (p == MusicRepo.SRC_RADIO) return " (" + getString(R.string.music_net_live_badge) + ")"
        return if (t.netFull) " (" + getString(R.string.music_net_full_badge) + ")"
        else " (" + getString(R.string.music_net_preview_badge) + ")"
    }

    /** v0.9.11: tombol unduh kini membuka sheet "Download Dari" (animasi dari bawah):
     *  pilih sumber (Audius / Internet Archive — sumber pratinjau meredup) dan kualitas
     *  (MP3 320 / FLAC Hi-Res / FLAC Lossless). Unduhan tetap nyata via MusicNet. */
    private fun openDownloadSheet(t: MusicTrack) {
        MusicSheets.downloadSheet(this, t)
    }

    private fun startDownload(t: MusicTrack) {
        Toast.makeText(this, getString(R.string.music_net_dl_start, t.title), Toast.LENGTH_SHORT).show()
        MusicNet.download(this, t) { _, msg ->
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
    }

    /** Sheet detail lagu internet (r1.8) — tetap tersedia di mode Lagu. */
    private fun detailSheet(t: MusicTrack) {
        val d = BottomSheetDialog(this)
        val v = LayoutInflater.from(this).inflate(R.layout.sheet_music_net_detail, null, false)
        MusicNet.art(t, v.findViewById(R.id.sheetNetArt))
        v.findViewById<TextView>(R.id.sheetNetTitle).text = t.title
        v.findViewById<TextView>(R.id.sheetNetSub).text = getString(
            R.string.music_net_detail_sub, t.netArtist ?: "", t.netAlbum ?: "", fmtDur(t.durationSec))
        v.findViewById<View>(R.id.sheetNetPlay).setOnClickListener { d.dismiss(); playNow(t) }
        v.findViewById<View>(R.id.sheetNetNext).setOnClickListener {
            d.dismiss()
            if (MusicPlayer.hasTrack) {
                // r1.10: versi penuh dulu, baru masuk antrean
                MusicNet.withFullStream(t) { u ->
                    MusicPlayer.playNextInQueue(u)
                    Toast.makeText(this, getString(R.string.music_net_queued, u.title), Toast.LENGTH_SHORT).show()
                }
            } else playNow(t)
        }
        val dl = v.findViewById<View>(R.id.sheetNetDownload)
        // v0.9.11: SEMUA lagu internet boleh buka sheet unduhan (sumber dipilih di sana).
        // v0.9.27: radio langsung tidak bisa diunduh — tidak ada berkas untuk disimpan.
        val canDownload = t.streamUrl != null && !t.unsupported &&
            t.netProvider != MusicRepo.SRC_RADIO
        dl.isEnabled = canDownload
        dl.alpha = if (canDownload) 1f else 0.35f
        val dlNote = v.findViewById<TextView>(R.id.sheetNetDlNote)
        dlNote?.text = getString(if (canDownload) R.string.music_net_dl_ready else R.string.music_net_dl_disabled)
        dlNote?.visibility = View.VISIBLE
        dl.setOnClickListener {
            if (canDownload) { d.dismiss(); openDownloadSheet(t) }
            else Toast.makeText(this, getString(R.string.music_net_dl_disabled), Toast.LENGTH_LONG).show()
        }
        v.findViewById<View>(R.id.sheetNetLyrics).setOnClickListener {
            d.dismiss()
            if (MusicPlayer.current?.id != t.id) {
                MusicNet.withFullStream(t) { u -> MusicPlayer.play(u, items) }  // r1.10: versi penuh
            }
            Ext.go(this, MusicLyricsActivity::class.java)
        }
        d.setContentView(v)
        d.show()
    }

    /** Sheet album (r1.9): daftar lagu + Unduh Album + unduh per lagu. */
    private fun albumSheet(a: MusicNet.NetAlbum) {
        val d = BottomSheetDialog(this)
        val v = LayoutInflater.from(this).inflate(R.layout.sheet_music_net_album, null, false)
        MusicNet.artFromUrl(a.artUrl, v.findViewById(R.id.sheetAlbArt))
        v.findViewById<TextView>(R.id.sheetAlbTitle).text = a.title
        v.findViewById<TextView>(R.id.sheetAlbSub).text =
            if (a.year.isBlank()) getString(R.string.music_net_album_sub_noyear, a.artist, a.trackCount)
            else getString(R.string.music_net_album_sub, a.artist, a.trackCount, a.year)
        val tvProgress = v.findViewById<TextView>(R.id.sheetAlbProgress)
        val loader = v.findViewById<com.novera.app.ui.widget.NoveraInfinityLoaderView>(R.id.sheetAlbLoader)
        val wave = v.findViewById<com.novera.app.util.WavyProgressBar>(R.id.sheetAlbWave)
        val dlAll = v.findViewById<LinearLayout>(R.id.sheetAlbDownloadAll)
        tvProgress.text = getString(R.string.music_net_album_loading)
        val listRv = v.findViewById<RecyclerView>(R.id.sheetAlbRv)
        listRv.layoutManager = LinearLayoutManager(this)
        val sheetAdapter = SheetTrackAdapter()
        listRv.adapter = sheetAdapter
        MusicNet.albumTracks(a) { list ->
            if (list == null) {
                tvProgress.text = getString(R.string.music_net_error)
                return@albumTracks
            }
            sheetAdapter.list = list
            sheetAdapter.notifyDataSetChanged()
            tvProgress.text = ""
            dlAll.visibility = View.VISIBLE
            dlAll.setOnClickListener {
                startAlbumDownload(a, list, tvProgress, loader, wave)
            }
        }
        d.setContentView(v)
        d.show()
    }

    private fun startAlbumDownload(
        a: MusicNet.NetAlbum, tracks: List<MusicTrack>, tvProgress: TextView?,
        loader: com.novera.app.ui.widget.NoveraInfinityLoaderView?,
        wave: com.novera.app.util.WavyProgressBar?
    ) {
        if (tracks.isEmpty()) return
        Toast.makeText(this, getString(R.string.music_net_album_dl_progress, 0, tracks.size), Toast.LENGTH_SHORT).show()
        // v0.9.16: progres bergelombang + ∞ di kiri teks selama album diunduh.
        loader?.visibility = View.VISIBLE
        loader?.start()
        wave?.visibility = View.VISIBLE
        wave?.max = tracks.size.coerceAtLeast(1)
        wave?.progress = 0
        wave?.setWaveRunning(true)
        MusicNet.downloadAlbum(this, tracks, a,
            { done, total ->
                tvProgress?.text = getString(R.string.music_net_album_dl_progress, done, total)
                wave?.max = total.coerceAtLeast(1)
                wave?.progress = done
            },
            { _, msg ->
                wave?.setWaveRunning(false)
                loader?.stop()
                loader?.visibility = View.GONE
                wave?.visibility = View.GONE
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            })
    }

    private fun fmtDur(sec: Int): String =
        (sec / 60).toString() + ":" + String.format("%02d", sec % 60)

    // ---------- adapter daftar utama (2 mode: lagu & album) ----------

    inner class NetAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == 1) {
                AlbumVH(LayoutInflater.from(parent.context).inflate(R.layout.item_music_net_album, parent, false))
            } else {
                NetVH(LayoutInflater.from(parent.context).inflate(R.layout.item_music_net, parent, false))
            }
        }

        override fun getItemViewType(position: Int): Int = if (mode == MusicNet.MODE_ALBUM) 1 else 0

        override fun getItemCount(): Int = if (mode == MusicNet.MODE_ALBUM) albums.size else items.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (mode == MusicNet.MODE_ALBUM) {
                val h = holder as AlbumVH
                val a = albums[position]
                MusicNet.artFromUrl(a.artUrl, h.art)
                h.title.text = a.title
                h.sub.text = if (a.year.isBlank())
                    getString(R.string.music_net_album_sub_noyear, a.artist, a.trackCount)
                else getString(R.string.music_net_album_sub, a.artist, a.trackCount, a.year)
                h.row.setOnClickListener { albumSheet(a) }
            } else {
                val h = holder as NetVH
                bindTrack(h, items[position])
            }
        }

        /** Bind baris lagu + penanda sumber & "penuh" (r1.9; radio = "Live" v0.9.27). */
        private fun bindTrack(h: NetVH, t: MusicTrack) {
            MusicNet.art(t, h.art)
            h.title.text = t.title
            var sub = (t.netArtist ?: "") + " · " + (t.netAlbum ?: "")
            if (!t.netProvider.isNullOrBlank()) {
                sub += " · " + t.netProvider + sourceBadge(t)
            }
            h.sub.text = sub
            h.dur.text = if (t.durationSec <= 0) getString(R.string.music_net_live_badge)
                else fmtDur(t.durationSec)
            h.row.setOnClickListener { playNow(t) }
            // v0.9.11: semua lagu internet boleh buka sheet unduhan (sumber & kualitas di sheet).
            // v0.9.27: radio langsung tidak diunduh — tombol dimatikan.
            val canDownload = t.streamUrl != null && !t.unsupported &&
                t.netProvider != MusicRepo.SRC_RADIO
            h.dl.isEnabled = canDownload
            h.dl.alpha = if (canDownload) 1f else 0.35f
            h.dl.contentDescription = this@MusicNetActivity.getString(
                if (canDownload) R.string.music_net_download else R.string.music_net_dl_disabled)
            h.dl.setOnClickListener {
                if (canDownload) openDownloadSheet(t)
                else Toast.makeText(this@MusicNetActivity,
                    getString(R.string.music_net_dl_disabled), Toast.LENGTH_LONG).show()
            }
            h.more.setOnClickListener { detailSheet(t) }
        }
    }

    inner class NetVH(v: View) : RecyclerView.ViewHolder(v) {
        val art: ImageView = v.findViewById(R.id.netArt)
        val title: TextView = v.findViewById(R.id.netTitle)
        val sub: TextView = v.findViewById(R.id.netSub)
        val dur: TextView = v.findViewById(R.id.netDur)
        val dl: ImageButton = v.findViewById(R.id.netDl)
        val more: ImageButton = v.findViewById(R.id.netMore)
        val row: View = v
    }

    inner class AlbumVH(v: View) : RecyclerView.ViewHolder(v) {
        val art: ImageView = v.findViewById(R.id.netAlbArt)
        val title: TextView = v.findViewById(R.id.netAlbTitle)
        val sub: TextView = v.findViewById(R.id.netAlbSub)
        val row: View = v
    }

    // ---------- adapter daftar lagu di sheet album ----------

    inner class SheetTrackAdapter : RecyclerView.Adapter<NetVH>() {
        var list: List<MusicTrack> = emptyList()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NetVH =
            NetVH(LayoutInflater.from(parent.context).inflate(R.layout.item_music_net, parent, false))

        override fun getItemCount(): Int = list.size

        override fun onBindViewHolder(h: NetVH, position: Int) {
            val t = list[position]
            MusicNet.art(t, h.art)
            h.title.text = t.title
            var sub = (t.netArtist ?: "") + " · " + (t.netAlbum ?: "")
            if (!t.netProvider.isNullOrBlank()) {
                sub += " · " + t.netProvider + sourceBadge(t)
            }
            h.sub.text = sub
            h.dur.text = if (t.durationSec <= 0) getString(R.string.music_net_live_badge)
                else fmtDur(t.durationSec)
            h.row.setOnClickListener { playFrom(t, list) }   // antrean = lagu album ini
            // v0.9.27: radio langsung tidak diunduh (tidak ada berkas)
            val canDownload = t.netProvider != MusicRepo.SRC_RADIO && t.streamUrl != null
            h.dl.isEnabled = canDownload
            h.dl.alpha = if (canDownload) 1f else 0.35f
            h.dl.setOnClickListener { if (canDownload) openDownloadSheet(t) }
            h.more.visibility = View.GONE                    // menu detail tidak diperlukan di sheet
        }
    }
}
