package com.novera.app.ui.music

import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.NestedScrollView
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.util.Ext
import com.novera.app.util.Jelly
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicLyrics
import com.novera.app.util.MusicPlayer
import com.novera.app.util.States

/**
 * L. NOW PLAYING — layar inti Music (REDESIGN v0.9.11 + Motion FX v0.9.12 + v0.9.28):
 * - Cover BESAR selebar layar (dijaga persegi lewat layout listener).
 * - Transport pil kapsul (prev / PLAY lebar / next) + bar volume nyata (STREAM_MUSIC).
 * - Chip kualitas/sumber di bar waktu: "Audius · penuh" / "Apple · preview 30 dtk" /
 *   "Novera · lokal".
 * - v0.9.12: cover shared element ("np_cover") + TARIK KE BAWAH untuk menutup.
 * - v0.9.28 M3 Expressive: MODE LIRIK TERINTEGRASI — ketuk tombol lirik = crossfade
 *   halus artwork <-> lirik (tanpa pindah layar): lirik sinkron dengan sorotan gold,
 *   ketuk baris = lompat ke posisi, auto-scroll spring (bisa dimatikan di Setelan),
 *   ukuran font dari Setelan, tombol terjemahan yang JUJUR (pesan bila data belum
 *   tersedia — tidak ada data terjemahan palsu).
 * - Dynamic Bar tetap: saklar di menu titik tiga; overlay MusicOverlay tak diubah.
 * Keadaan jujur: tanpa lagu = kontrol disabled; error demo = panel error + retry.
 */
class MusicNowPlayingActivity : AppCompatActivity() {

    private val listener = { if (!isFinishing) render() }
    private var userSeeking = false

    /** Prefs UI layar ini (bar volume tampil/sembunyi) — bukan data pengguna. */
    private val uiPrefs by lazy { getSharedPreferences("music_ui", MODE_PRIVATE) }

    /** Prefs shell M3 (AMOLED + lirik). */
    private val m3Prefs by lazy { getSharedPreferences("music_m3", MODE_PRIVATE) }

    private val audioManager by lazy {
        getSystemService(AUDIO_SERVICE) as android.media.AudioManager
    }

    // ================= mode lirik terintegrasi =================
    private var lyricsMode = false
    private var lyricsDoc: MusicLyrics.Doc? = null
    private var lyricsTrackId: String? = null
    private var lyricsRequested = false
    private var lyricsWarmId: String? = null
    private var userScrollUntil = 0L
    private val lyricLines = ArrayList<Pair<MusicLyrics.Line, TextView>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // AMOLED Hitam Murni (Setelan Music) — sebelum setContentView.
        setTheme(if (m3Prefs.getBoolean("m3_amoled", false)) R.style.Theme_Novera_MusicAmoled
        else R.style.Theme_Novera_MusicBase)
        setContentView(R.layout.activity_music_now_playing)
        findViewById<View>(R.id.btnCollapse).setOnClickListener { finish() }
        findViewById<View>(R.id.btnOverflow).setOnClickListener { MusicSheets.playerMenuSheet(this) }
        findViewById<ImageButton>(R.id.npToggle).setOnClickListener { MusicPlayer.toggle() }
        findViewById<ImageButton>(R.id.npNext).setOnClickListener { MusicPlayer.next() }
        findViewById<ImageButton>(R.id.npPrev).setOnClickListener { MusicPlayer.prev() }
        findViewById<ImageButton>(R.id.npShuffle).setOnClickListener {
            MusicPlayer.shuffle = !MusicPlayer.shuffle
            Ext.demoToast(this, getString(R.string.music_cd_shuffle) + ": " +
                if (MusicPlayer.shuffle) "ON" else "OFF")
            render()
        }
        findViewById<ImageButton>(R.id.npRepeat).setOnClickListener {
            MusicPlayer.repeat = when (MusicPlayer.repeat) {
                MusicPlayer.Repeat.OFF -> MusicPlayer.Repeat.ALL
                MusicPlayer.Repeat.ALL -> MusicPlayer.Repeat.ONE
                else -> MusicPlayer.Repeat.OFF
            }
            render()
        }
        findViewById<ImageButton>(R.id.npFav).setOnClickListener {
            val c = MusicPlayer.current ?: return@setOnClickListener
            // M5: favorit juga ditulis ke Room (bertahan setelah restart).
            com.novera.app.util.MusicUserStore.setFavorite(c, !c.favorite)
            Ext.demoToast(this, getString(if (c.favorite) R.string.music_act_favorite_add
            else R.string.music_act_favorite_remove))
            render()
        }
        findViewById<View>(R.id.btnNpQueue).setOnClickListener {
            Ext.go(this, MusicQueueActivity::class.java)
        }
        // v0.9.28: tombol lirik = mode lirik terintegrasi (bukan pindah layar).
        findViewById<View>(R.id.btnNpLyrics).setOnClickListener { toggleLyrics() }
        // Tombol terjemahan: JUJUR — belum ada sumber terjemahan.
        findViewById<View>(R.id.btnNpTranslate).setOnClickListener {
            Ext.demoToast(this, getString(R.string.m3_lyrics_unavailable))
        }
        // Gulir manual pengguna menahan auto-scroll beberapa saat.
        findViewById<NestedScrollView>(R.id.lyricsScroll).setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN ||
                ev.actionMasked == MotionEvent.ACTION_MOVE) {
                userScrollUntil = System.currentTimeMillis() + 3500L
            }
            false
        }
        findViewById<View>(R.id.btnNpRetry).setOnClickListener {
            com.novera.app.data.MusicFlags.demoPlaybackError = false
            MusicPlayer.retryFromError()
            render()
        }
        // v0.9.11: cover persegi selebar layar — tinggi mengikuti lebar setelah layout.
        val art = findViewById<com.novera.app.util.MusicArt>(R.id.npArt)
        art.addOnLayoutChangeListener { v, l, t, r, b, _, _, _, _ ->
            val w = r - l
            if (w > 0 && (b - t) != w) {
                v.layoutParams.height = w
                v.requestLayout()
            }
        }
        // v0.9.12 M3 Expressive: TARIK KE BAWAH untuk menutup Now Playing —
        // rubber band halus (translasi + scale), lepas di bawah ambang = spring snap; di atas
        // ambang = tutup dengan transisi balik shared element.
        run {
            var downY = 0f
            var dragging = false
            val slop = ViewConfiguration.get(this).scaledTouchSlop
            val d = resources.displayMetrics.density
            val closeDist = 150f * d
            art.setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downY = ev.y; dragging = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = ev.y - downY
                        if (!dragging && kotlin.math.abs(dy) > slop) dragging = true
                        if (dragging) {
                            val over = if (dy > 0) dy else dy / 3f
                            v.translationY = over.coerceAtMost(400f * d)
                            val s = 1f - 0.06f * (over / (300f * d)).coerceIn(0f, 1f)
                            v.scaleX = s; v.scaleY = s
                            if (dy > closeDist) {
                                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (dragging) {
                            if (v.translationY > closeDist) finish()
                            else Jelly.springBack(v)
                        }
                        dragging = false
                        true
                    }
                    else -> false
                }
            }
        }
        // v0.9.11: bar volume nyata (STREAM_MUSIC) + status tampil dari prefs UI.
        val vol = findViewById<com.novera.app.util.WavySeekBar>(R.id.npVolSeek)
        vol.max = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        vol.progress = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        vol.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) audioManager.setStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC, p, 0)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        val seek = findViewById<com.novera.app.util.WavySeekBar>(R.id.npSeek)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) {
                    findViewById<TextView>(R.id.npCur).text = MusicLogic.clockLabel(
                        (p / 100f * (MusicPlayer.current?.durationSec ?: 0)).toInt())
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { userSeeking = true }
            override fun onStopTrackingTouch(sb: SeekBar?) {
                userSeeking = false
                val c = MusicPlayer.current ?: return
                MusicPlayer.seekTo(((sb?.progress ?: 0) / 100f * c.durationSec).toInt())
            }
        })
    }

    override fun onResume() {
        super.onResume()
        MusicPlayer.addListener(listener)
        findViewById<com.novera.app.util.WavySeekBar>(R.id.npVolSeek).progress =
            audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        render()
        if (lyricsMode) loadLyrics()
    }

    override fun onPause() {
        MusicPlayer.removeListener(listener)
        super.onPause()
    }

    // ================= mode lirik =================

    private fun toggleLyrics() {
        lyricsMode = !lyricsMode
        val npScroll = findViewById<View>(R.id.npScroll)
        val lyricsScroll = findViewById<View>(R.id.lyricsScroll)
        val translate = findViewById<View>(R.id.btnNpTranslate)
        if (lyricsMode) {
            loadLyrics()
            bindLyricsBackdrop()
            crossfade(npScroll, lyricsScroll)
            translate.visibility = View.VISIBLE
        } else {
            crossfade(lyricsScroll, npScroll)
            translate.visibility = View.GONE
            findViewById<com.novera.app.util.MusicArt>(R.id.lyricsBackdrop).visibility = View.GONE
            findViewById<View>(R.id.lyricsScrim).visibility = View.GONE
        }
        findViewById<TextView>(R.id.tvNpLabel).setText(
            if (lyricsMode) R.string.m3_np_label_lyrics else R.string.music_title_now_playing)
        findViewById<ImageButton>(R.id.btnNpLyrics).setColorFilter(
            getColor(if (lyricsMode) R.color.gold_text else R.color.text_secondary))
        render()
    }

    /**
     * Latar mode Lirik: artwork lagu aktif + scrim Dark Navy. Blur nyata dipakai di
     * Android 12+ (RenderEffect); versi lama memakai artwork bertint/alpha yang sama.
     */
    private fun bindLyricsBackdrop() {
        val bg = findViewById<com.novera.app.util.MusicArt>(R.id.lyricsBackdrop)
        val scrim = findViewById<View>(R.id.lyricsScrim)
        val c = MusicPlayer.current
        if (c == null) {
            bg.setCover(null)
            bg.visibility = View.GONE
            scrim.visibility = View.GONE
            return
        }
        bg.variant = c.id.hashCode() % 4
        com.novera.app.util.MusicCover.bind(bg, c)
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            bg.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                48f, 48f, android.graphics.Shader.TileMode.CLAMP))
        }
        bg.visibility = View.VISIBLE
        scrim.visibility = View.VISIBLE
    }

    /** Crossfade GPU-friendly antara dua area (alpha saja). */
    private fun crossfade(hide: View, show: View) {
        if (Jelly.reducedMotion(this)) {
            hide.visibility = View.GONE
            show.visibility = View.VISIBLE
            hide.alpha = 1f
            return
        }
        show.alpha = 0f
        show.visibility = View.VISIBLE
        show.animate().alpha(1f).setDuration(200).start()
        hide.animate().alpha(0f).setDuration(160).withEndAction {
            hide.visibility = View.GONE
            hide.alpha = 1f
        }.start()
    }

    /** Muat lirik lagu aktif (sekali per lagu; cache proses ada di MusicLyrics). */
    private fun loadLyrics() {
        val c = MusicPlayer.current
        val box = findViewById<LinearLayout>(R.id.lyricsBox)
        val state = findViewById<ViewGroup>(R.id.lyricsState)
        val hint = findViewById<View>(R.id.lyricsHint)
        if (c == null) {
            lyricsDoc = null
            lyricsTrackId = null
            lyricLines.clear()
            box.removeAllViews()
            hint.visibility = View.GONE
            States.show(state, States.empty(this, R.drawable.music_note,
                getString(R.string.music_np_no_track), ""))
            state.visibility = View.VISIBLE
            return
        }
        if (c.id == lyricsTrackId && lyricsRequested) return // sudah dimuat/diminta
        lyricsTrackId = c.id
        lyricsDoc = null
        lyricsRequested = true
        lyricLines.clear()
        box.removeAllViews()
        hint.visibility = View.GONE
        States.show(state, States.loading(this, getString(R.string.m3_lyrics_loading)))
        state.visibility = View.VISIBLE
        MusicLyrics.load(c) { doc ->
            if (isFinishing || c.id != lyricsTrackId) return@load
            lyricsDoc = doc
            rebuildLyrics(doc)
        }
    }

    private fun rebuildLyrics(doc: MusicLyrics.Doc?) {
        val box = findViewById<LinearLayout>(R.id.lyricsBox)
        val state = findViewById<ViewGroup>(R.id.lyricsState)
        val hint = findViewById<View>(R.id.lyricsHint)
        box.removeAllViews()
        lyricLines.clear()
        if (doc == null || doc.lines.isEmpty()) {
            hint.visibility = View.GONE
            States.show(state, States.empty(this, R.drawable.music_note,
                getString(R.string.m3_lyrics_empty), getString(R.string.m3_lyrics_empty_note)))
            state.visibility = View.VISIBLE
            return
        }
        state.removeAllViews()
        state.visibility = View.GONE
        val size = m3Prefs.getInt("m3_lyrics_size", 16).toFloat()
        val d = resources.displayMetrics.density
        for (line in doc.lines) {
            val tv = TextView(this).apply {
                text = line.text.ifBlank { " " }
                textSize = size
                setTextColor(getColor(R.color.text_secondary))
                setLineSpacing(3f * d, 1f)
                setPadding(0, (7 * d).toInt(), 0, (7 * d).toInt())
                if (doc.synced && line.timeMs >= 0) {
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        MusicPlayer.seekTo((line.timeMs / 1000L).toInt())
                    }
                }
            }
            box.addView(tv)
            lyricLines.add(line to tv)
        }
        hint.visibility = if (doc.synced) View.VISIBLE else View.GONE
        renderLyricsHighlight()
    }

    /** Sorotan baris aktif (gold, lebih besar) + auto-scroll spring halus. */
    private fun renderLyricsHighlight() {
        val doc = lyricsDoc ?: return
        if (!doc.synced || lyricLines.isEmpty()) return
        val idx = MusicLyrics.currentLine(doc, MusicPlayer.positionMs())
        val activeSize = m3Prefs.getInt("m3_lyrics_size", 16).toFloat() + 1.5f
        for ((i, pair) in lyricLines.withIndex()) {
            val (line, tv) = pair
            val active = i == idx && line.timeMs >= 0
            tv.setTextColor(getColor(if (active) R.color.gold_text else R.color.text_secondary))
            tv.paint.isFakeBoldText = active
            tv.textSize = if (active) activeSize else m3Prefs.getInt("m3_lyrics_size", 16).toFloat()
            tv.alpha = if (idx >= 0 && !active) 0.72f else 1f
        }
        if (idx >= 0 && m3Prefs.getBoolean("m3_lyrics_autoscroll", true) &&
            System.currentTimeMillis() > userScrollUntil) {
            val scroll = findViewById<NestedScrollView>(R.id.lyricsScroll)
            val v = lyricLines[idx].second
            scroll.smoothScrollTo(0, v.top - scroll.height / 3)
        }
    }

    // ================= render utama =================

    private fun render() {
        val c = MusicPlayer.current
        val art = findViewById<com.novera.app.util.MusicArt>(R.id.npArt)
        val title = findViewById<TextView>(R.id.npTitle)
        val artist = findViewById<TextView>(R.id.npArtist)
        val album = findViewById<TextView>(R.id.npAlbum)
        val state = findViewById<TextView>(R.id.tvState)
        val toggle = findViewById<ImageButton>(R.id.npToggle)
        val seek = findViewById<com.novera.app.util.WavySeekBar>(R.id.npSeek)
        val cur = findViewById<TextView>(R.id.npCur)
        val dur = findViewById<TextView>(R.id.npDur)
        val fav = findViewById<ImageButton>(R.id.npFav)
        val err = findViewById<View>(R.id.npError)
        val emptyHint = findViewById<TextView>(R.id.npEmptyHint)
        val quality = findViewById<TextView>(R.id.npQuality)

        // v0.9.11: bar volume tampil/sembunyi (menu titik tiga) — fitur, bukan bug.
        findViewById<View>(R.id.npVolumeRow).visibility =
            if (uiPrefs.getBoolean("np_volume_row", true)) View.VISIBLE else View.GONE

        err.visibility = if ((com.novera.app.data.MusicFlags.demoPlaybackError && com.novera.app.data.MusicFlags.demoContent) ||
            MusicPlayer.lastError != null && c != null) View.VISIBLE else View.GONE
        state.text = getString(when {
            (com.novera.app.data.MusicFlags.demoPlaybackError && com.novera.app.data.MusicFlags.demoContent ||
                MusicPlayer.lastError != null) && c != null -> R.string.music_state_error
            c == null -> R.string.music_state_stopped
            MusicPlayer.playing -> R.string.music_state_playing
            else -> R.string.music_state_paused
        })
        if (c == null) {
            art.variant = 0
            art.setCover(null)
            title.text = getString(R.string.music_np_fallback_title)
            artist.text = getString(R.string.music_write_none)
            album.text = ""
            dur.text = "0:00"; cur.text = "0:00"; seek.progress = 0
            quality.text = ""
            toggle.isEnabled = false; toggle.alpha = 0.4f
            emptyHint.visibility = View.VISIBLE
            fav.isEnabled = false; fav.alpha = 0.4f
            findViewById<ImageButton>(R.id.npNext).isEnabled = false
            findViewById<ImageButton>(R.id.npNext).alpha = 0.4f
            findViewById<ImageButton>(R.id.npPrev).isEnabled = false
            findViewById<ImageButton>(R.id.npPrev).alpha = 0.4f
            seek.setWaveRunning(false)
            renderModeButtons()
            if (lyricsMode) loadLyrics()
            return
        }
        emptyHint.visibility = View.GONE
        art.variant = c.id.hashCode() % 4
        com.novera.app.util.MusicCover.bind(art, c)
        title.text = c.title
        artist.text = c.netArtist ?: (MusicMockData.artist(c.artistId)?.name ?: getString(R.string.music_unknown_artist))
        album.text = c.netAlbum ?: (MusicMockData.album(c.albumId)?.name ?: getString(R.string.music_no_album))
        // Durasi harus sesuai audio yang BENAR-BENAR diputar: Apple/Deezer hanya
        // menyediakan preview 30 dtk, jadi beri label eksplisit (bukan angka penuh saja).
        val previewOnly = c.netProvider != null && !c.netFull && c.durationSec > 30
        dur.text = if (previewOnly)
            getString(R.string.m3_preview_of_fmt, MusicLogic.clockLabel(c.durationSec))
        else MusicLogic.clockLabel(c.durationSec)
        // v0.9.11: chip kualitas/sumber di bar waktu
        quality.text = when {
            c.netProvider != null -> c.netProvider + " · " + getString(
                if (c.netFull) R.string.music_net_full_badge else R.string.music_net_preview_badge)
            else -> getString(R.string.music_np_chip_local)
        }
        if (!userSeeking) {
            cur.text = MusicLogic.clockLabel((MusicPlayer.positionMs() / 1000L).toInt())
            seek.progress = MusicPlayer.positionProgress()
        }
        toggle.isEnabled = true; toggle.alpha = 1f
        toggle.setImageResource(if (MusicPlayer.playing) R.drawable.music_pause else R.drawable.music_play)
        toggle.contentDescription = getString(if (MusicPlayer.playing) R.string.music_cd_pause else R.string.music_cd_play)
        findViewById<ImageButton>(R.id.npNext).isEnabled = true
        findViewById<ImageButton>(R.id.npNext).alpha = 1f
        findViewById<ImageButton>(R.id.npPrev).isEnabled = true
        findViewById<ImageButton>(R.id.npPrev).alpha = 1f
        fav.setImageResource(if (c.favorite) R.drawable.music_heart_filled else R.drawable.music_heart)
        fav.setColorFilter(getColor(if (c.favorite) R.color.gold_text else R.color.text_secondary))
        fav.isEnabled = true; fav.alpha = 1f
        // v0.9.15: gelombang seekbar hanya bergerak saat lagu benar-benar berjalan.
        seek.setWaveRunning(MusicPlayer.playing)
        renderModeButtons()
        // Panaskan lirik lagu internet sejak layar dibuka, bukan saat tab Lirik diketuk.
        if (c.streamUrl != null && c.id != lyricsWarmId) {
            lyricsWarmId = c.id
            MusicLyrics.load(c) {}
        }
        if (lyricsMode) {
            bindLyricsBackdrop()
            if (c.id != lyricsTrackId) loadLyrics() else renderLyricsHighlight()
        }
    }

    private fun renderModeButtons() {
        val sh = findViewById<ImageButton>(R.id.npShuffle)
        sh.setColorFilter(getColor(if (MusicPlayer.shuffle) R.color.gold_text else R.color.text_secondary))
        val rp = findViewById<ImageButton>(R.id.npRepeat)
        val on = MusicPlayer.repeat != MusicPlayer.Repeat.OFF
        rp.setColorFilter(getColor(if (on) R.color.gold_text else R.color.text_secondary))
        rp.setImageResource(if (MusicPlayer.repeat == MusicPlayer.Repeat.ONE) R.drawable.music_repeat_one else R.drawable.music_repeat)
        rp.contentDescription = getString(
            if (MusicPlayer.repeat == MusicPlayer.Repeat.ONE) R.string.music_cd_repeat_one else R.string.music_cd_repeat)
    }
}
