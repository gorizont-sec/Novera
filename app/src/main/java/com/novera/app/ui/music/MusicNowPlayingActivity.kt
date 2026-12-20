package com.novera.app.ui.music

import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.util.Ext
import com.novera.app.util.Jelly
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicPlayer

/**
 * L. NOW PLAYING — layar inti Music (REDESIGN v0.9.11 + Motion FX v0.9.12):
 * - Cover BESAR selebar layar (dijaga persegi lewat layout listener) — referensi Proposal 1.
 * - Transport pil kapsul (prev / PLAY lebar / next) + bar volume (bisa disembunyikan).
 * - Chip kualitas/sumber di bar waktu: "Audius · penuh" / "Apple · preview 30 dtk" /
 *   "Novera · lokal".
 * - Menu titik tiga kini kaya (MusicSheets.playerMenuSheet): unduh, album/artis, detail,
 *   bagikan lagu/lirik, timer, equalizer, kecepatan, bar dinamis, volume, pemutar
 *   eksternal, lirik, antrean, pengaturan — SEMUA fitur lama tetap ada.
 * - Dynamic Bar: saklar pindah ke menu; overlay global (MusicOverlay) tidak berubah.
 * - v0.9.12: cover jadi shared element ("np_cover") dari mini player + TARIK KE BAWAH
 *   untuk menutup (rubber band, lepas di bawah ambang = spring snap; di atas = tutup
 *   dengan transisi balik yang membawa sampul pulang). Transport ikut jelly via MotionFx.
 * Keadaan jujur: tanpa lagu = kontrol disabled; error demo = panel error + retry.
 */
class MusicNowPlayingActivity : AppCompatActivity() {

    private val listener = { if (!isFinishing) render() }
    private var userSeeking = false

    /** Prefs UI layar ini (bar volume tampil/sembunyi) — bukan data pengguna. */
    private val uiPrefs by lazy { getSharedPreferences("music_ui", MODE_PRIVATE) }

    private val audioManager by lazy {
        getSystemService(AUDIO_SERVICE) as android.media.AudioManager
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        findViewById<View>(R.id.btnNpLyrics).setOnClickListener {
            if (MusicPlayer.current != null) Ext.go(this, MusicLyricsActivity::class.java)
            else Ext.demoToast(this, getString(R.string.music_np_no_track))
        }
        // r1.7: panel Efek Audio — kecepatan, nada, mode suara, kunci hubungkan
        // (v0.9.11: tombolnya pindah ke menu titik tiga — Equalizer & Kecepatan dan nada).
        // r1.7: bar dinamis tidak lagi ditempel di layar ini (MusicOverlay global);
        // Now Playing & Lirik sengaja tidak mendapat pil karena punya lirik penuh sendiri.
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
        // rubber band halus (translasi + scale), lepas di atas ambang 150dp = tutup
        // (transisi balik shared element membawa sampul ke mini player), di bawah
        // ambang = spring snap kembali ke tempat (DAMPING_SLIDE). Tarik ke atas
        // dibatasi resisten 1/3 supaya tidak "terbang".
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
        // volume bisa berubah dari luar (tombol fisik) — segarkan saat layar balik
        findViewById<com.novera.app.util.WavySeekBar>(R.id.npVolSeek).progress =
            audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        render()
    }

    override fun onPause() {
        MusicPlayer.removeListener(listener)
        super.onPause()
    }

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
            return
        }
        emptyHint.visibility = View.GONE
        art.variant = c.id.hashCode() % 4
        com.novera.app.util.MusicCover.bind(art, c)
        title.text = c.title
        artist.text = c.netArtist ?: (MusicMockData.artist(c.artistId)?.name ?: getString(R.string.music_unknown_artist))
        album.text = c.netAlbum ?: (MusicMockData.album(c.albumId)?.name ?: getString(R.string.music_no_album))
        dur.text = MusicLogic.clockLabel(c.durationSec)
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
        // v0.9.15: gelombang seekbar hanya bergerak saat lagu benar-benar berjalan;
        // saat jeda gelombang diam di posisi progres terakhir (hemat baterai).
        seek.setWaveRunning(MusicPlayer.playing)
        renderModeButtons()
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
