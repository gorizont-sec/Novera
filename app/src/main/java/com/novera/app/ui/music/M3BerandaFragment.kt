package com.novera.app.ui.music

import android.app.Activity
import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.data.MusicTrack
import com.novera.app.util.Ext
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicNet
import com.novera.app.util.MusicPlayer
import com.novera.app.util.States
import java.util.Calendar

/**
 * M3BerandaFragment (v0.9.28) — BERANDA editorial Material 3 Expressive:
 *  - Sapaan berbasis waktu + catatan "lagu ditambahkan sejak kunjungan terakhir"
 *    (jujur: dihitung dari addedOrder nyata, tersimpan per-kunjungan).
 *  - Kartu "Lanjutkan mendengarkan" (pemutaran aktif ATAU terakhir diputar) dengan
 *    tombol play pil gold; klik kartu membuka Sedang Memutar via shared-element.
 *  - Pintasan 2x2: Acak koleksi, Equalizer (sheet Efek Audio), Statistik mendengarkan
 *    (dialog data nyata), Writing Ambience (fitur ciri khas Novera).
 *  - Putar cepat, Baru ditambahkan, Untukmu (favorit + terakhir) — carousel M3.
 *  - Sedang ramai: lagu populer resmi via MusicNet.popular (Apple RSS) dengan
 *    skeleton shimmer + keadaan error/empty yang jujur.
 *  - "Atur Beranda": tampilkan/sembunyikan seksi — tersimpan persisten.
 */
class M3BerandaFragment : Fragment() {

    private val tick = { if (isAdded && !isDetached) renderContinue() }
    private var prefs: SharedPreferences? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?,
                              savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_m3_beranda, container, false)
    }

    override fun onViewCreated(v: View, savedInstanceState: Bundle?) {
        super.onViewCreated(v, savedInstanceState)
        prefs = requireContext().getSharedPreferences("music_m3", android.content.Context.MODE_PRIVATE)

        findViewById<ImageButton>(R.id.btnEditor).setOnClickListener {
            activity?.finish() // kembali ke Novera Editor
        }
        findViewById<View>(R.id.btnContinueStart).setOnClickListener {
            Ext.go(requireActivity(), MusicWritingAmbienceActivity::class.java)
        }
        findViewById<View>(R.id.qaShuffle).setOnClickListener { shufflePlay() }
        findViewById<View>(R.id.qaEq).setOnClickListener {
            MusicSheets.audioFxSheet(requireActivity())
        }
        findViewById<View>(R.id.qaStats).setOnClickListener { showStats() }
        findViewById<View>(R.id.qaWriting).setOnClickListener {
            Ext.go(requireActivity(), MusicWritingAmbienceActivity::class.java)
        }
        findViewById<View>(R.id.btnManageHome).setOnClickListener { showManage() }

        listOf(R.id.rvQuick, R.id.rvAdded, R.id.rvForyou, R.id.rvHot).forEach { id ->
            findViewById<RecyclerView>(id).layoutManager =
                LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        }
        M3Motion.shimmer(findViewById(R.id.shimmerQuick))
        M3Motion.shimmer(findViewById(R.id.shimmerHot))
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

    @Suppress("UNCHECKED_CAST")
    private fun <T : View> findViewById(id: Int): T = requireView().findViewById(id) as T

    private fun render() {
        renderHeader()
        applySectionPrefs()
        renderContinue()
        renderLists()
        loadHot()
    }

    // ================= header =================

    private fun renderHeader() {
        val p = prefs ?: return
        findViewById<TextView>(R.id.tvM3Greeting).setText(
            M3Motion.greetingRes(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)))
        val tracks = MusicMockData.tracks
        val maxAdded = tracks.maxOfOrNull { it.addedOrder } ?: 0
        val last = p.getInt("m3_last_added", -1)
        val sub = findViewById<TextView>(R.id.tvGreetingSub)
        if (last >= 0 && maxAdded > last) {
            val n = tracks.count { it.addedOrder > last }
            sub.text = getString(R.string.m3_home_added_since, n)
        } else {
            sub.text = getString(R.string.m3_home_ready)
        }
        if (maxAdded > last) p.edit().putInt("m3_last_added", maxAdded).apply()
    }

    private fun applySectionPrefs() {
        val p = prefs ?: return
        findViewById<View>(R.id.secQuick).visibility =
            if (p.getBoolean("m3_show_quick", true)) View.VISIBLE else View.GONE
        findViewById<View>(R.id.secAdded).visibility =
            if (p.getBoolean("m3_show_added", true)) View.VISIBLE else View.GONE
        findViewById<View>(R.id.secForyou).visibility =
            if (p.getBoolean("m3_show_foryou", true)) View.VISIBLE else View.GONE
        findViewById<View>(R.id.secHot).visibility =
            if (p.getBoolean("m3_show_hot", true)) View.VISIBLE else View.GONE
    }

    // ================= kartu lanjutkan =================

    private fun renderContinue() {
        val cur = MusicPlayer.current
        val hero = cur ?: MusicMockData.recentOrder.firstOrNull()?.let { MusicMockData.track(it) }
        val card = findViewById<View>(R.id.cardContinue)
        val empty = findViewById<View>(R.id.continueEmpty)
        if (hero == null) {
            card.visibility = View.GONE
            empty.visibility = View.VISIBLE
            return
        }
        card.visibility = View.VISIBLE
        empty.visibility = View.GONE
        val art = findViewById<com.novera.app.util.MusicArt>(R.id.continueArt)
        art.variant = hero.id.hashCode() % 4
        com.novera.app.util.MusicCover.bind(art, hero)
        findViewById<TextView>(R.id.continueTitle).text = hero.title
        findViewById<TextView>(R.id.continueArtist).text = M3Rows.trackSubtitle(hero, requireContext())
        val btn = findViewById<ImageButton>(R.id.continuePlay)
        val active = cur?.id == hero.id
        btn.setImageResource(
            if (active && MusicPlayer.playing) R.drawable.music_pause else R.drawable.music_play)
        btn.contentDescription = getString(
            if (active && MusicPlayer.playing) R.string.music_cd_pause else R.string.music_cd_play)
        btn.setOnClickListener { _ ->
            if (cur != null) MusicPlayer.toggle() else playDemo(hero)
        }
        card.setOnClickListener {
            val a = activity ?: return@setOnClickListener
            M3Motion.openNowPlaying(a, art)
        }
    }

    private fun playDemo(t: MusicTrack) {
        val a: Activity = requireActivity()
        MusicSheets.playTrackDemo(a, t, MusicMockData.tracks)
    }

    // ================= pintasan =================

    private fun shufflePlay() {
        val tracks = MusicMockData.tracks.filter { !it.unsupported }
        if (tracks.isEmpty()) return
        MusicPlayer.shuffle = true
        val t = tracks[java.util.Random().nextInt(tracks.size)]
        Ext.demoToast(requireContext(), getString(R.string.music_cd_shuffle) + ": ON")
        playDemo(t)
    }

    private fun showStats() {
        val ctx = requireContext()
        val tracks = MusicMockData.tracks
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * resources.displayMetrics.density).toInt(),
                (16 * resources.displayMetrics.density).toInt(),
                (24 * resources.displayMetrics.density).toInt(),
                (4 * resources.displayMetrics.density).toInt())
        }
        fun row(label: String, value: String) {
            box.addView(TextView(ctx).apply {
                text = "$label  ·  $value"
                textSize = 13.5f
                setTextColor(ctx.getColor(R.color.text_primary))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * resources.displayMetrics.density).toInt() })
        }
        row(getString(R.string.music_kind_track), MusicLogic.countLabel(tracks.size))
        row(getString(R.string.music_kind_album), MusicLogic.countLabel(MusicMockData.albums.size))
        row(getString(R.string.music_kind_artist), MusicLogic.countLabel(MusicMockData.artists.size))
        row(getString(R.string.music_kind_playlist), MusicLogic.countLabel(MusicMockData.playlists.size))
        row(getString(R.string.m3_filter_fav), MusicLogic.countLabel(tracks.count { it.favorite }))
        // Dulu format string ini dipanggil tanpa argumen sehingga "%1$d lagu" tampil mentah.
        row(getString(R.string.m3_stats_total), MusicLogic.timerLabel(MusicLogic.totalDuration(tracks)))
        MaterialAlertDialogBuilder(ctx)
            .setTitle(getString(R.string.m3_stats_title))
            .setView(box)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showManage() {
        val ctx = requireContext()
        val p = prefs ?: return
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((22 * resources.displayMetrics.density).toInt(),
                (10 * resources.displayMetrics.density).toInt(),
                (22 * resources.displayMetrics.density).toInt(),
                0)
        }
        val keys = listOf(
            "m3_show_quick" to R.string.m3_section_quick,
            "m3_show_added" to R.string.m3_section_added,
            "m3_show_foryou" to R.string.m3_section_foryou,
            "m3_show_hot" to R.string.m3_section_hot)
        for ((key, labelRes) in keys) {
            box.addView(MaterialSwitch(ctx).apply {
                text = getString(labelRes)
                isChecked = p.getBoolean(key, true)
                setOnCheckedChangeListener { _, checked ->
                    p.edit().putBoolean(key, checked).apply()
                    applySectionPrefs()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * resources.displayMetrics.density).toInt() })
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(getString(R.string.m3_home_manage_title))
            .setMessage(getString(R.string.m3_home_manage_body))
            .setView(box)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    // ================= daftar =================

    private fun renderLists() {
        val all = MusicMockData.tracks.filter { !it.unsupported }
        // Deduplikasi lintas seksi: lagu yang sudah muncul di kartu "Lanjutkan" atau
        // seksi sebelumnya tidak diulang. Perpustakaan kecil memakai fallback berbeda
        // (urut hash, bukan acak) agar tidak berkedip setiap resume.
        val used = HashSet<String>()
        MusicPlayer.current?.let { used.add(it.id) }

        // Putar cepat — utamakan lagu yang punya sampul.
        val quick = pick(all.sortedByDescending { hasArt(it) }, 12, used)
        M3Motion.stopShimmer(findViewById(R.id.shimmerQuick))
        val secQuick = findViewById<View>(R.id.secQuick)
        secQuick.visibility = if (quick.isEmpty()) View.GONE else View.VISIBLE
        val rvQuick = findViewById<RecyclerView>(R.id.rvQuick)
        rvQuick.visibility = View.VISIBLE
        rvQuick.adapter = M3CoverAdapter(quick, onOpen = { t -> playDemo(t) },
            onMore = { t -> trackMenu(t) })

        // Baru ditambahkan
        val added = pick(all.sortedByDescending { it.addedOrder }, 12, used)
        val secAdded = findViewById<View>(R.id.secAdded)
        secAdded.visibility = if (added.isEmpty()) View.GONE else View.VISIBLE
        findViewById<RecyclerView>(R.id.rvAdded).adapter =
            M3CoverAdapter(added, onOpen = { t -> playDemo(t) }, onMore = { t -> trackMenu(t) })

        // Untukmu: favorit + terakhir diputar, lalu lagu lain sebagai pengisi variatif.
        val foryou = pick(MusicMockData.favoriteTracks() + MusicMockData.recentTracks() + all,
            12, used)
        val rvForyou = findViewById<RecyclerView>(R.id.rvForyou)
        if (foryou.isEmpty()) {
            rvForyou.visibility = View.GONE
            findViewById<View>(R.id.tvForyouEmpty).visibility = View.VISIBLE
        } else {
            findViewById<View>(R.id.tvForyouEmpty).visibility = View.GONE
            rvForyou.visibility = View.VISIBLE
            rvForyou.adapter = M3CoverAdapter(foryou, onOpen = { t -> playDemo(t) },
                onMore = { t -> trackMenu(t) })
        }
    }

    private fun hasArt(t: MusicTrack): Boolean = t.netArtUrl != null || t.albumId != null

    /** Ambil lagu unik yang belum dipakai seksi lain; fallback deterministik bila habis. */
    private fun pick(pool: List<MusicTrack>, n: Int, used: MutableSet<String>): List<MusicTrack> {
        val unique = pool.distinctBy { it.id }.filter { used.add(it.id) }.take(n)
        if (unique.isNotEmpty()) return unique
        return pool.distinctBy { it.id }.sortedBy { it.id.hashCode() }.take(minOf(2, n))
    }

    private fun loadHot() {
        if (!isAdded) return
        val shimmer = findViewById<View>(R.id.shimmerHot)
        shimmer.visibility = View.VISIBLE
        M3Motion.shimmer(shimmer)
        findViewById<View>(R.id.rvHot).visibility = View.GONE
        findViewById<View>(R.id.hotState).visibility = View.GONE
        MusicNet.popular { res ->
            if (!isAdded || isDetached) return@popular
            M3Motion.stopShimmer(shimmer)
            shimmer.visibility = View.GONE
            val state = findViewById<android.widget.FrameLayout>(R.id.hotState)
            val rv = findViewById<RecyclerView>(R.id.rvHot)
            val list = res ?: emptyList()
            if (res == null) {
                rv.visibility = View.GONE
                state.visibility = View.VISIBLE
                States.show(state, States.error(requireContext(),
                    getString(R.string.m3_net_error_title),
                    getString(R.string.m3_net_error_body)) { loadHot() })
            } else if (list.isEmpty()) {
                rv.visibility = View.GONE
                state.visibility = View.VISIBLE
                States.show(state, States.empty(requireContext(), R.drawable.ic_globe,
                    getString(R.string.m3_search_empty_title),
                    getString(R.string.m3_net_error_body)))
            } else {
                state.visibility = View.GONE
                rv.visibility = View.VISIBLE
                rv.adapter = M3CoverAdapter(list, onOpen = { t -> playNet(t, list) },
                    onMore = { t -> trackMenu(t) })
            }
        }
    }

    /** Putar lagu internet: pratinjau -> cocokkan versi penuh (pola MusicNetActivity). */
    private fun playNet(t: MusicTrack, queue: List<MusicTrack>) {
        val a = activity ?: return
        if (!t.netFull) Ext.demoToast(a, getString(R.string.music_net_upgrading))
        MusicNet.withFullStream(t) { first ->
            if (!isAdded || isDetached) return@withFullStream
            MusicPlayer.play(first, queue)
            // Argumen judul wajib: tanpa itu "%1$s" tampil mentah. Ini pemutaran nyata,
            // jadi toast biasa (tanpa label "(Demo)").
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

    private fun trackMenu(t: MusicTrack) {
        val a = activity ?: return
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
