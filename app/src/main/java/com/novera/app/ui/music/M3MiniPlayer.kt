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
 * M3MiniPlayer (v0.9.28) — mini-player mengambang di atas Bottom Navigation shell
 * Music: sampul kotak membulat, judul marquee, tombol Play/Pause pil gold dengan
 * morph sudut (Jelly), tombol Next, dan progress tipis menyatu di bawah.
 *
 * Gesture lengkap: TAP atau TARIK KE ATAS membuka layar Sedang Memutar dengan
 * transisi shared-element (posisi mengikuti jari real-time, lepas -> spring snap).
 * Semua animasi GPU-friendly dan menghormati reduced motion.
 */
class M3MiniPlayer @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val art: com.novera.app.util.MusicArt
    private val title: TextView
    private val artist: TextView
    private val toggle: ImageButton
    private val progress: ProgressBar

    /** Tick pemutar (250 ms) — hanya menyegarkan teks/progress, tidak membangun ulang apapun. */
    private val tick = { if (isAttachedToWindow && !dragging) render() }

    private var dragging = false
    private var downY = 0f

    init {
        View.inflate(context, R.layout.view_music_mini_m3, this)
        // MotionFx: jangan timpa listener sentuh kustom mini player (pola sama dgn mini novel).
        setTag(R.id.tag_fx_press, true)
        contentDescription = context.getString(R.string.m3_mini_cd_open)
        art = findViewById(R.id.miniArt)
        title = findViewById(R.id.miniTitle)
        artist = findViewById(R.id.miniArtist)
        toggle = findViewById(R.id.miniToggle)
        progress = findViewById(R.id.miniProgress)
        findViewById<ImageButton>(R.id.miniToggle).setOnClickListener {
            toggle.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            MusicPlayer.toggle()
        }
        findViewById<ImageButton>(R.id.miniNext).setOnClickListener { MusicPlayer.next() }
        setOnTouchListener { _, ev -> gesture(ev) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        MusicPlayer.addListener(tick)
        render()
    }

    override fun onDetachedFromWindow() {
        MusicPlayer.removeListener(tick)
        super.onDetachedFromWindow()
    }

    private fun render() {
        val c = MusicPlayer.current
        visibility = if (c == null) View.GONE else View.VISIBLE
        if (c == null) return
        art.variant = c.id.hashCode() % 4
        MusicCover.bind(art, c)
        title.text = c.title
        title.isSelected = true
        artist.text = c.netArtist
            ?: com.novera.app.data.MusicMockData.artist(c.artistId)?.name
            ?: context.getString(R.string.music_unknown_artist)
        val playing = MusicPlayer.playing && MusicPlayer.current?.id == c.id
        toggle.setImageResource(if (playing) R.drawable.music_pause else R.drawable.music_play)
        toggle.contentDescription = context.getString(
            if (playing) R.string.music_cd_pause else R.string.music_cd_play)
        progress.progress = if (MusicPlayer.current?.id == c.id) MusicPlayer.positionProgress() else 0
    }

    /** Tarik ke atas mengikuti jari (real-time) -> lepas di ambang = buka Now Playing. */
    private fun gesture(ev: MotionEvent): Boolean {
        val d = resources.displayMetrics.density
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = ev.y
                dragging = false
                Jelly.pressDown(this, 0.97f, false)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.y - downY
                if (!dragging && dy < -slop) dragging = true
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
                if (dragging && translationY < -70f * d) {
                    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    openNowPlaying()
                } else {
                    Jelly.springBack(this)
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
