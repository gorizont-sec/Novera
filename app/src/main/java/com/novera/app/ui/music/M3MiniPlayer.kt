package com.novera.app.ui.music

import android.app.Activity
import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import com.novera.app.R
import com.novera.app.util.Jelly
import com.novera.app.util.MusicCover
import com.novera.app.util.MusicPlayer

/**
 * M3MiniPlayer (v0.9.28, disatukan v0.9.29) — SATU mini-player untuk seluruh aplikasi:
 * Novera Music (5 tab) dan Beranda/Editor Novel. Sampul kotak membulat, judul marquee,
 * tombol Play/Pause pil gold dengan morph sudut (Jelly), tombol Next, progress tipis.
 *
 * Penting (perbaikan bug):
 * - Teks judul/artis/artwork HANYA diikat saat lagu berganti (`boundId`). Tick 250 ms
 *   hanya memperbarui progress + ikon play/pause. Dulu `render()` menulis ulang
 *   `title.text` setiap tick sehingga marquee di-reset tiap 250 ms (bergetar/terpotong).
 * - TAP di area mana pun (selain tombol) membuka Sedang Memutar. Dulu ACTION_UP tanpa
 *   geser hanya springBack, jadi mini-player tidak bisa diklik.
 * - Tarik ke atas mengikuti jari; lepas melewati ambang = buka Now Playing.
 */
class M3MiniPlayer @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val art: com.novera.app.util.MusicArt
    private val title: TextView
    private val artist: TextView
    private val toggle: ImageButton
    private val progress: ProgressBar

    /** Lagu yang isi statisnya sudah terpasang — mencegah reset marquee tiap tick. */
    private var boundId: String? = null
    private var lastPlaying: Boolean? = null

    /** Tick pemutar (250 ms) — hanya menyegarkan progress/ikon, bukan teks lagu. */
    private val tick = { if (isAttachedToWindow && !dragging) refresh() }

    private var dragging = false
    private var downY = 0f
    private var downX = 0f

    init {
        View.inflate(context, R.layout.view_music_mini_m3, this)
        // MotionFx: jangan timpa listener sentuh kustom mini player (pola sama dgn mini novel).
        setTag(R.id.tag_fx_press, true)
        contentDescription = context.getString(R.string.m3_mini_cd_open)
        isClickable = true
        isFocusable = true
        art = findViewById(R.id.miniArt)
        title = findViewById(R.id.miniTitle)
        artist = findViewById(R.id.miniArtist)
        toggle = findViewById(R.id.miniToggle)
        progress = findViewById(R.id.miniProgress)
        // Marquee hanya perlu dipilih SEKALI; menulis ulang text/selected tiap tick
        // membuat offset animasi kembali ke awal (gejala "bergetar").
        title.isSelected = true
        toggle.setOnClickListener {
            toggle.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            MusicPlayer.toggle()
            refresh()
        }
        findViewById<ImageButton>(R.id.miniNext).setOnClickListener {
            MusicPlayer.next()
            refresh()
        }
        setOnClickListener { openNowPlaying() }
        setOnTouchListener { _, ev -> gesture(ev) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        MusicPlayer.addListener(tick)
        refresh()
    }

    override fun onDetachedFromWindow() {
        MusicPlayer.removeListener(tick)
        super.onDetachedFromWindow()
    }

    /** Isi statis (visibilitas, sampul, judul, artis) — hanya saat lagu berganti. */
    private fun renderStatic() {
        val c = MusicPlayer.current
        visibility = if (c == null) View.GONE else View.VISIBLE
        if (c == null) {
            boundId = null
            lastPlaying = null
            return
        }
        if (c.id == boundId) return
        boundId = c.id
        art.variant = c.id.hashCode() % 4
        MusicCover.bind(art, c)
        title.text = c.title
        artist.text = c.netArtist
            ?: com.novera.app.data.MusicMockData.artist(c.artistId)?.name
            ?: context.getString(R.string.music_unknown_artist)
        lastPlaying = null // paksa ikon play/pause ikut diperbarui
    }

    /** Bagian dinamis (progress + ikon) — dipanggil tiap tick tanpa menyentuh teks. */
    private fun renderDynamic() {
        val c = MusicPlayer.current ?: return
        val playing = MusicPlayer.playing && MusicPlayer.current?.id == c.id
        if (playing != lastPlaying) {
            lastPlaying = playing
            toggle.setImageResource(if (playing) R.drawable.music_pause else R.drawable.music_play)
            toggle.contentDescription = context.getString(
                if (playing) R.string.music_cd_pause else R.string.music_cd_play)
        }
        progress.progress = if (MusicPlayer.current?.id == c.id) MusicPlayer.positionProgress() else 0
    }

    private fun refresh() {
        renderStatic()
        renderDynamic()
    }

    /** Tarik ke atas mengikuti jari (real-time) -> lepas di ambang = buka Now Playing. */
    private fun gesture(ev: MotionEvent): Boolean {
        val d = resources.displayMetrics.density
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = ev.y
                downX = ev.x
                dragging = false
                Jelly.pressDown(this, 0.97f, false)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.y - downY
                val dx = ev.x - downX
                // Vertikal dominan saja; geser horizontal tipis tidak boleh dianggap drag.
                if (!dragging && dy < -slop && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                    dragging = true
                }
                if (dragging && dy < 0f) {
                    translationY = (dy * 0.85f).coerceAtLeast(-260f * d)
                    val s = 1f + 0.03f * ((-dy) / (300f * d)).coerceIn(0f, 1f)
                    scaleX = s
                    scaleY = s
                    alpha = 1f - 0.25f * ((-dy) / (300f * d)).coerceIn(0f, 1f)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                Jelly.pressUp(this)
                val opened = dragging && translationY < -70f * d
                if (opened) {
                    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    openNowPlaying()
                } else {
                    Jelly.springBack(this)
                    // Tap biasa (tanpa geser) = buka Now Playing.
                    if (!dragging && ev.actionMasked == MotionEvent.ACTION_UP) performClick()
                }
                dragging = false
                return true
            }
        }
        return false
    }

    private fun openNowPlaying() {
        val a = context as? Activity ?: return
        translationY = 0f
        scaleX = 1f; scaleY = 1f
        alpha = 1f
        M3Motion.openNowPlaying(a, art)
    }
}
