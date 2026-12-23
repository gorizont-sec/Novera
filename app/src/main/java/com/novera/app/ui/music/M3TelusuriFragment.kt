package com.novera.app.ui.music

import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.data.MusicTrack
import com.novera.app.util.Jelly
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicLyrics
import com.novera.app.util.MusicNet
import com.novera.app.util.MusicPlaylists
import com.novera.app.util.MusicPlayer
import com.novera.app.util.MusicRepo
import com.novera.app.util.States

/**
 * M3TelusuriFragment (v0.9.32) — TELUSURI Material 3 Expressive:
 *  - PEMILIH SUMBER ikon teleskop di dalam pil (menggantikan pil teks "Semua
 *    sumber"): target sentuh 44dp, tekan kenyal (jelly) + haptic ringan, dropdown
 *    Dark Navy + Warm Gold dengan animasi fade + scale, item terpilih dicentang
 *    emas, placeholder dinamis per sumber ("Cari di Apple…" / "Cari musik, artis,
 *    album…"), dan reload memakai skeleton shimmer — bukan spinner.
 *  - Riwayat pencarian pindah ke PANEL saat pil FOKUS (bukan chip statis):
 *    baris ikon jam, hapus per item, tombol Bersihkan — persisten (maks 8).
 *  - Loading 100% skeleton shimmer Dark Navy per seksi (TANPA
 *    CircularProgressIndicator/overlay "Memuat…"): eksplorasi (lingkaran artis,
 *    kartu playlist, baris lagu) dan hasil pencarian (thumb bulat utk filter
 *    Artis), crossfade ke hasil tanpa layout shift.
 *  - Eksplorasi jujur: Hot Artists + Hot Songs (chart resmi Apple RSS via
 *    MusicNet.popular) + Playlist Pilihan (kurasi resmi Deezer via MusicPlaylists).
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
    private var plsLoaded = false
    private var songsPending = false
    private var plsPending = false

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
        findViewById<RecyclerView>(R.id.rvHotPls).layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)

        // v0.9.32: tombol sumber ikon teleskop — kenyal + haptic, lalu dropdown
        val btnSource = findViewById<View>(R.id.btnSource)
        btnSource.setOnClickListener {
            btnSource.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            M3Motion.pop(btnSource)
            pickSource(btnSource)
        }
        updateSourceButton()

        val et = findViewById<EditText>(R.id.etNetQuery)
        et.setOnEditorActionListener { _, action, _ ->
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                onQueryChanged(true)
                true
            } else false
        }
        // SATU listener: segarkan tombol bersih + panel/skeleton + debounce ber-token.
        et.doAfterTextChanged { s ->
            query = s?.toString()?.trim() ?: ""
            findViewById<ImageButton>(R.id.btnNetClear).visibility =
                if (query.isEmpty()) View.GONE else View.VISIBLE
            ui.removeCallbacks(debounceRunnable)
            if (query.isEmpty()) {
                if (et.hasFocus()) showHistPanel() else showExplore()
            } else {
                hideHistPanel()
                ui.postDelayed(debounceRunnable, 450)
            }
        }
        // v0.9.32: riwayat tampil saat pil FOKUS dengan query kosong.
        et.setOnFocusChangeListener { _, focus ->
            if (focus && query.isEmpty()) {
                showHistPanel()
            } else if (query.isEmpty()) {
                showExplore()
            } else {
                hideHistPanel()
            }
        }
        findViewById<ImageButton>(R.id.btnNetClear).setOnClickListener { et.setText("") }
        findViewById<TextView>(R.id.btnHistClear).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            prefs?.edit()?.putString("net_history", "")?.apply()
            showHistPanel()
        }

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

    // ================= sumber (v0.9.32: teleskop + dropdown navy-gold) =================

    /** Placeholder dinamis + contentDescription mengikuti sumber terpilih. */
    private fun updateSourceButton() {
        val name = if (provider == "all") getString(R.string.m3_search_source_all) else provider
        findViewById<View>(R.id.btnSource).contentDescription =
            getString(R.string.m3_source_pick_fmt, name)
        findViewById<EditText>(R.id.etNetQuery).hint =
            if (provider == "all") getString(R.string.m3_search_hint_all)
            else getString(R.string.m3_search_hint_fmt, name)
    }

    /** Dropdown sumber: Dark Navy + Warm Gold, fade + scale, item terpilih dicentang. */
    private fun pickSource(anchor: View) {
        val ctx = requireContext()
        val providers = MusicRepo.searchProviders(ctx)
        val names = ArrayList<String>()
        names.add(getString(R.string.m3_search_source_all))
        names.addAll(providers)
        val selected = if (provider == "all") 0 else providers.indexOf(provider) + 1

        val d = ctx.resources.displayMetrics.density
        fun dp(x: Int) = (x * d).toInt()

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_m3_dropdown)
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        // Referensi popup untuk lambda baris: dideklarasikan SEBELUM loop agar lambda
        // bisa menutup popup (val pw belum ada saat lambda dibuat — K1 unresolved).
        var popup: PopupWindow? = null
        val gold = ctx.getColor(R.color.gold_text)
        val normal = ctx.getColor(R.color.text_primary)
        names.forEachIndexed { i, name ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(10), 0)
                minimumHeight = dp(44)
                setBackgroundResource(R.drawable.bg_m3_state_row)
                isClickable = true
                isFocusable = true
            }
            val tv = TextView(ctx).apply {
                text = name
                textSize = 14f
                setTextColor(if (i == selected) gold else normal)
                typeface = android.graphics.Typeface.create(typeface,
                    if (i == selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(tv)
            val check = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_check)
                setColorFilter(gold)
                visibility = if (i == selected) View.VISIBLE else View.GONE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
            }
            row.addView(check)
            row.setOnClickListener {
                provider = if (i == 0) "all" else providers[i - 1]
                prefs?.edit()?.putString("net_provider", provider)?.apply()
                updateSourceButton()
                if (query.isBlank()) loadPopular() else onQueryChanged(true)
                popup?.dismiss()
            }
            box.addView(row)
        }

        val scroll = ScrollView(ctx).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(box)
        }
        val pw = PopupWindow(scroll, dp(268),
            if (names.size > 7) dp(340) else ViewGroup.LayoutParams.WRAP_CONTENT, true)
        popup = pw
        pw.animationStyle = R.style.M3SourcePopup
        pw.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        pw.elevation = dp(10).toFloat()
        pw.showAsDropDown(anchor, 0, dp(6))
    }

    // ================= riwayat (v0.9.32: panel saat pil fokus) =================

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

    private fun showHistPanel() {
        if (!isAdded) return
        findViewById<View>(R.id.exploreScroll).visibility = View.GONE
        findViewById<View>(R.id.rvResults).visibility = View.GONE
        findViewById<View>(R.id.resultsState).visibility = View.GONE
        showExploreSkeleton(false)
        showResultsSkeleton(false)
        val list = findViewById<LinearLayout>(R.id.histList)
        list.removeAllViews()
        val hist = history()
        if (hist.isEmpty()) {
            val empty = TextView(requireContext()).apply {
                text = getString(R.string.m3_hist_empty)
                textSize = 12f
                setTextColor(requireContext().getColor(R.color.text_tertiary))
                val d = resources.displayMetrics.density
                setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            }
            list.addView(empty)
        } else {
            for (h in hist) list.addView(histRow(h))
        }
        findViewById<View>(R.id.historyPanel).visibility = View.VISIBLE
    }

    private fun hideHistPanel() {
        if (!isAdded) return
        findViewById<View>(R.id.historyPanel).visibility = View.GONE
    }

    /** Baris riwayat: ikon jam + teks + tombol hapus (target 40dp). */
    private fun histRow(q: String): View {
        val ctx = requireContext()
        val d = ctx.resources.displayMetrics.density
        fun dp(x: Int) = (x * d).toInt()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(6), 0)
            minimumHeight = dp(44)
            setBackgroundResource(R.drawable.bg_m3_state_row)
            isClickable = true
            isFocusable = true
        }
        row.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_clock)
            setColorFilter(ctx.getColor(R.color.text_tertiary))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
        })
        row.addView(TextView(ctx).apply {
            text = q
            textSize = 13f
            setTextColor(ctx.getColor(R.color.text_primary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(10) }
        })
        row.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(ctx.getColor(R.color.text_tertiary))
            contentDescription = getString(R.string.m3_hist_remove)
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                val l = history()
                l.remove(q)
                prefs?.edit()?.putString("net_history", l.joinToString("\u0001"))?.apply()
                showHistPanel()
            }
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        })
        row.setOnClickListener {
            row.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val et = findViewById<EditText>(R.id.etNetQuery)
            et.setText(q)
            et.setSelection(q.length)
            saveHistory(q)
            onQueryChanged(true)
        }
        return row
    }

    // ================= chip filter hasil =================

    /** Riwayat KINI di panel fokus (v0.9.32) — chip statis "Bersihkan|riwayat" dihapus. */
    private fun buildHistChips() {
        val row = findViewById<LinearLayout>(R.id.histRow)
        row.removeAllViews()
        val scroll = findViewById<View>(R.id.histScroll)
        if (query.isNotBlank()) {
            scroll.visibility = View.VISIBLE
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
        } else {
            scroll.visibility = View.GONE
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

    // ================= eksplorasi (Hot + Playlist) =================

    private fun showExplore() {
        hideHistPanel()
        showExploreSkeleton(false)
        showResultsSkeleton(false)
        buildHistChips()
        findViewById<View>(R.id.rvResults).visibility = View.GONE
        findViewById<View>(R.id.resultsState).visibility = View.GONE
        findViewById<View>(R.id.exploreScroll).visibility = View.VISIBLE
        if (!hotLoaded && !songsPending) loadPopular()
    }

    // ---------- skeleton shimmer (TANPA spinner / "Memuat…") ----------

    private fun showExploreSkeleton(on: Boolean) {
        val sk = findViewById<View>(R.id.exploreSkeleton)
        if (on) {
            sk.visibility = View.VISIBLE
            M3Motion.shimmer(sk)
        } else {
            M3Motion.stopShimmer(sk)
            sk.visibility = View.GONE
        }
    }

    private fun showResultsSkeleton(on: Boolean) {
        val sk = findViewById<View>(R.id.resultsSkeleton)
        if (on) {
            // thumb bulat utk filter Artis, kotak membulat utk lainnya
            val out = ArrayList<View>()
            collectViewsByTag(sk, "sk_thumb", out)
            for (t in out) t.setBackgroundResource(
                if (resultFilter == 2) R.drawable.bg_m3_shimmer_oval else R.drawable.bg_m3_shimmer)
            sk.visibility = View.VISIBLE
            M3Motion.shimmer(sk)
        } else {
            M3Motion.stopShimmer(sk)
            sk.visibility = View.GONE
        }
    }

    /** Kumpulkan semua view bertag tertentu (pengganti findViewsWithTag yang
     *  tidak ada di framework Android — hanya findViewsWithText/findViewWithTag). */
    private fun collectViewsByTag(root: View, tag: String, out: MutableList<View>) {
        if (root.tag == tag) out.add(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) collectViewsByTag(root.getChildAt(i), tag, out)
        }
    }

    private fun syncExploreSkeleton() {
        showExploreSkeleton(songsPending || plsPending)
    }

    /** Eksplorasi: Hot Songs (Apple RSS) + Hot Artists + Playlist Pilihan (Deezer). */
    private fun loadPopular() {
        if (!isAdded) return
        songsPending = true
        syncExploreSkeleton()
        findViewById<View>(R.id.exploreBody).visibility = View.GONE
        findViewById<View>(R.id.exploreState).visibility = View.GONE
        loadPlaylists()
        MusicNet.popular { res ->
            if (!isAdded || isDetached) return@popular
            if (query.isNotBlank()) return@popular // pengguna sudah mengetik
            songsPending = false
            syncExploreSkeleton()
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
                fadeIn(body)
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

    /** Playlist Pilihan (v0.9.32): kurasi resmi Deezer — seksi sembunyi bila gagal. */
    private fun loadPlaylists() {
        if (!isAdded || plsLoaded) return
        plsPending = true
        syncExploreSkeleton()
        MusicPlaylists.fetch { res ->
            if (!isAdded || isDetached) return@fetch
            plsPending = false
            plsLoaded = !res.isNullOrEmpty()
            syncExploreSkeleton()
            val rv = findViewById<RecyclerView>(R.id.rvHotPls)
            val section = findViewById<View>(R.id.plSection)
            if (res.isNullOrEmpty()) {
                section.visibility = View.GONE
                rv.adapter = null
            } else {
                section.visibility = View.VISIBLE
                rv.adapter = M3PlCardAdapter(res.take(12)) { p -> openPlaylist(p) }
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
        hideHistPanel()
        // Skeleton shimmer (pil + chip tetap terlihat, query tidak hilang) — bukan spinner.
        val state = findViewById<ViewGroup>(R.id.resultsState)
        state.visibility = View.GONE
        showResultsSkeleton(true)

        // mode lagu
        MusicNet.search(q, MusicNet.MODE_SONG, provider) { res ->
            if (!isAdded || isDetached || query != q) return@search
            netTracks = res.tracks
            // album hanya tersedia di Apple/Deezer (semua sumber pun tetap dicoba)
            MusicNet.search(q, MusicNet.MODE_ALBUM, provider) { res2 ->
                if (!isAdded || isDetached || query != q) return@search
                netAlbums = res2.albums
                netArtists = netTracks.mapNotNull { it.netArtist }.distinct().take(10)
                showResultsSkeleton(false)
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
                    fadeIn(findViewById(R.id.rvResults))
                }
            }
        }
    }

    /** Crossfade halus ke konten baru (tanpa layout shift — skeleton sudah memakan tempat). */
    private fun fadeIn(v: View) {
        if (Jelly.reducedMotion(v.context)) {
            v.alpha = 1f
            return
        }
        v.animate().cancel()
        v.alpha = 0f
        v.animate().alpha(1f).setDuration(180).start()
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

    // ================= playlist pilihan =================

    private fun openPlaylist(p: MusicPlaylists.NetPlaylist) {
        val act = requireActivity()
        Toast.makeText(act, getString(R.string.m3_pl_opening), Toast.LENGTH_SHORT).show()
        MusicPlaylists.tracks(p) { tracks ->
            if (!isAdded || isDetached) return@tracks
            if (tracks.isNullOrEmpty()) {
                Toast.makeText(act, getString(R.string.m3_net_error_title), Toast.LENGTH_SHORT).show()
                return@tracks
            }
            val album = MusicNet.NetAlbum(
                id = "net:dzpl:" + p.id.removePrefix("pl:"),
                provider = MusicRepo.SRC_DEEZER,
                title = p.title,
                artist = p.curator,
                artUrl = p.artUrl,
                trackCount = tracks.size,
                year = "")
            MusicSheets.listSheet(act, p.title, getString(R.string.m3_pl_sel_sub), listOf(
                MusicSheets.SheetItem(R.drawable.music_play, getString(R.string.m3_more_play), onClick = {
                    if (tracks.isNotEmpty()) playNet(tracks[0], tracks)
                }),
                MusicSheets.SheetItem(R.drawable.ic_download, getString(R.string.m3_more_download), onClick = {
                    Toast.makeText(act, getString(R.string.m3_net_dl_start), Toast.LENGTH_SHORT).show()
                    MusicNet.downloadAlbum(act, tracks, album, { _, _ -> }, { _, msg ->
                        Toast.makeText(act, msg, Toast.LENGTH_SHORT).show()
                    })
                })))
        }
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
