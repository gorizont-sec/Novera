package com.novera.app.ui.music

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.util.Ext
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicPlayer
import com.novera.app.util.States

/**
 * O. WRITING AMBIENCE — fitur pembeda Novera: pilih musik/playlist penulis, preset suasana,
 * sesi menulis dengan timer (independen dari playback).
 */
class MusicWritingAmbienceActivity : AppCompatActivity() {

    private var preset: String? = null
    /** r1.7.2: tick ringan per-detik (listener pemutar/sesi) — kartu + sesi TANPA
     *  renderPresets(); rebuild adapter daftar preset per-tick membuat scroll daftar
     *  melompat ke atas saat sesi/lagu berjalan (bug lapangan r1.7). */
    private val listener = { if (!isFinishing) renderTick() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_writing_ambience)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnWaPickTrack).setOnClickListener {
            Ext.go(this, MusicPickerActivity::class.java, "mode" to MusicPickerActivity.MODE_WRITING_TRACK)
        }
        findViewById<View>(R.id.btnWaPickPlaylist).setOnClickListener {
            Ext.go(this, MusicPickerActivity::class.java, "mode" to MusicPickerActivity.MODE_WRITING_PLAYLIST)
        }
        findViewById<ImageButton>(R.id.waToggle).setOnClickListener {
            val cur = MusicPlayer.current
            if (cur != null) MusicPlayer.toggle()
            else currentSelectionTrack()?.let { startSelection(it) }
        }
        buildPresetChips()
        buildSessionChips()
        findViewById<View>(R.id.btnSessionEnd).setOnClickListener { MusicPlayer.WritingSession.finish() }
    }

    override fun onResume() {
        super.onResume()
        MusicPlayer.addListener(listener)
        render()
    }

    override fun onPause() {
        MusicPlayer.removeListener(listener)
        super.onPause()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun currentSelectionTrack(): com.novera.app.data.MusicTrack? {
        MusicMockData.lastWritingPlaylistId?.let { pid ->
            val t = MusicMockData.tracksOfPlaylist(pid).firstOrNull()
            if (t != null) return t
        }
        return MusicMockData.lastWritingTrackId?.let { MusicMockData.track(it) }
    }

    private fun startSelection(t: com.novera.app.data.MusicTrack) {
        MusicMockData.lastWritingPlaylistId = null
        MusicMockData.lastWritingTrackId = t.id
        MusicSheets.playTrackDemo(this, t, listOf(t), fromWriting = true)
    }

    private fun buildPresetChips() {
        val box = findViewById<LinearLayout>(R.id.presetChips)
        box.removeAllViews()
        val presets = mutableListOf("Semua")
        presets.addAll(MusicMockData.presets())
        presets.forEach { p ->
            val t = TextView(this)
            t.text = p
            t.setPadding(dp(13), dp(6), dp(13), dp(6))
            t.gravity = Gravity.CENTER; t.textSize = 13f
            t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
            t.setBackgroundResource(R.drawable.bg_chip)
            t.setTextColor(getColor(if (p == (preset ?: "Semua")) R.color.gold_text else R.color.text_secondary))
            t.setOnClickListener { preset = if (p == "Semua") null else p; buildPresetChips(); renderPresets() }
            box.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply { rightMargin = dp(8) })
        }
    }

    private fun buildSessionChips() {
        val box = findViewById<LinearLayout>(R.id.sessionChips)
        box.removeAllViews()
        MusicLogic.sessionOptions.forEach { m ->
            val t = TextView(this)
            t.text = getString(R.string.music_write_minutes_fmt, m)
            t.setPadding(dp(13), dp(6), dp(13), dp(6))
            t.gravity = Gravity.CENTER; t.textSize = 13f
            t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
            t.setBackgroundResource(R.drawable.bg_chip)
            t.setTextColor(getColor(if (m == MusicMockData.prefWritingSessionMin) R.color.gold_text else R.color.text_secondary))
            t.setOnClickListener {
                MusicMockData.prefWritingSessionMin = m
                MusicPlayer.WritingSession.reset()
                buildSessionChips(); render()
            }
            box.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply { rightMargin = dp(8) })
        }
        val custom = TextView(this)
        custom.text = getString(R.string.music_act_custom)
        custom.setPadding(dp(13), dp(6), dp(13), dp(6))
        custom.gravity = Gravity.CENTER; custom.textSize = 13f
        custom.setTypeface(custom.typeface, android.graphics.Typeface.BOLD)
        custom.setBackgroundResource(R.drawable.bg_chip)
        custom.setTextColor(getColor(R.color.text_secondary))
        custom.setOnClickListener { askCustomMinutes() }
        box.addView(custom, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply { rightMargin = dp(8) })
    }

    private fun askCustomMinutes() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(0))
        }
        val et = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
        val et2 = com.google.android.material.textfield.TextInputEditText(this)
        et2.hint = getString(R.string.music_write_custom_minutes)
        et2.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        box.addView(et2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        et.setView(box)
            .setTitle(getString(R.string.music_write_custom_minutes))
            .setPositiveButton(R.string.music_act_save) { _, _ ->
                val m = et2.text.toString().toIntOrNull()
                if (m != null && m in 1..600) {
                    MusicMockData.prefWritingSessionMin = m
                    MusicPlayer.WritingSession.reset()
                    buildSessionChips(); render()
                } else Ext.toast(this, "Masukkan menit 1–600")
            }
            .setNegativeButton(R.string.music_act_cancel, null)
            .show()
    }

    private fun render() {
        renderCard()
        renderPresets()
        renderSession()
    }

    /** Tick ringan: kartu pilihan + hitung mundur sesi; daftar preset tidak disentuh. */
    private fun renderTick() {
        renderCard()
        renderSession()
    }

    private fun renderCard() {
        // kartu pilihan saat ini
        val plId = MusicMockData.lastWritingPlaylistId
        val trId = MusicMockData.lastWritingTrackId
        val art = findViewById<com.novera.app.util.MusicArt>(R.id.waArt)
        val name = findViewById<TextView>(R.id.waName)
        val kind = findViewById<TextView>(R.id.waKind)
        val toggle = findViewById<ImageButton>(R.id.waToggle)
        val pl = plId?.let { MusicMockData.playlist(it) }
        val tr = trId?.let { MusicMockData.track(it) }
        val cur = MusicPlayer.current
        if (pl != null && pl.trackIds.isNotEmpty()) {
            name.text = pl.name
            kind.text = getString(R.string.music_hub_writing_playlist) + " · " + MusicLogic.countLabel(pl.trackIds.size)
            art.variant = pl.id.hashCode() % 4
            com.novera.app.util.MusicCover.bindRepresentative(art, pl.trackIds.mapNotNull { MusicMockData.track(it) })
        } else if (tr != null) {
            name.text = tr.title
            kind.text = getString(R.string.music_hub_writing_track) + " · " +
                (MusicMockData.artist(tr.artistId)?.name ?: getString(R.string.music_unknown_artist))
            art.variant = tr.id.hashCode() % 4
            com.novera.app.util.MusicCover.bind(art, tr)
        } else {
            name.text = getString(R.string.music_write_none)
            kind.text = ""
            art.setCover(null)
        }
        toggle.setImageResource(if (cur != null && MusicPlayer.playing) R.drawable.music_pause else R.drawable.music_play)
        toggle.contentDescription = getString(if (cur != null && MusicPlayer.playing) R.string.music_cd_pause else R.string.music_cd_play)

    }

    private fun renderSession() {
        // sesi menulis
        val ws = MusicPlayer.WritingSession
        val st = findViewById<TextView>(R.id.sessionState)
        val cd = findViewById<TextView>(R.id.sessionCountdown)
        val main = findViewById<TextView>(R.id.btnSessionMain)
        st.text = getString(when (ws.state) {
            MusicPlayer.WritingSession.State.NOT_STARTED -> R.string.music_session_not_started
            MusicPlayer.WritingSession.State.RUNNING -> R.string.music_session_running
            MusicPlayer.WritingSession.State.PAUSED -> R.string.music_session_paused
            else -> R.string.music_session_done
        })
        cd.text = MusicLogic.clockLabel(ws.remainingSec)
        when (ws.state) {
            MusicPlayer.WritingSession.State.RUNNING -> {
                main.text = getString(R.string.music_act_pause_timer)
                main.setOnClickListener { MusicPlayer.WritingSession.pause(); render() }
            }
            MusicPlayer.WritingSession.State.PAUSED -> {
                main.text = getString(R.string.music_act_resume_timer)
                main.setOnClickListener { MusicPlayer.WritingSession.resume(); render() }
            }
            MusicPlayer.WritingSession.State.DONE -> {
                main.text = getString(R.string.music_act_start_session)
                main.setOnClickListener { MusicPlayer.WritingSession.start(MusicMockData.prefWritingSessionMin); render() }
            }
            else -> {
                main.text = getString(R.string.music_act_start_session)
                main.setOnClickListener { MusicPlayer.WritingSession.start(MusicMockData.prefWritingSessionMin); render() }
            }
        }
    }

    private fun renderPresets() {
        val rv = findViewById<RecyclerView>(R.id.rvPresetTracks)
        val state = findViewById<ViewGroup>(R.id.presetState)
        val list = MusicLogic.applyPreset(MusicMockData.tracks, preset)
        if (list.isEmpty()) {
            rv.visibility = View.GONE
            States.show(state, States.empty(this, R.drawable.music_note,
                getString(R.string.music_empty_title), getString(R.string.music_write_preset_note)))
            return
        }
        state.removeAllViews()
        rv.visibility = View.VISIBLE
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = TrackAdapter(list, showFolderMeta = true,
            onOpen = { t ->
                val q = list
                MusicMockData.lastWritingPlaylistId = null
                MusicMockData.lastWritingTrackId = t.id
                MusicSheets.playTrackDemo(this, t, q, fromWriting = true)
            },
            onMore = { t ->
                MusicSheets.trackActions(this, t,
                    onPlay = {
                        MusicMockData.lastWritingPlaylistId = null
                        MusicMockData.lastWritingTrackId = t.id
                        MusicSheets.playTrackDemo(this, t, list, fromWriting = true)
                    },
                    onPlayNext = { MusicPlayer.playNextInQueue(t); Ext.toast(this, getString(R.string.music_act_play_next)) },
                    onAddQueue = { MusicPlayer.addToQueue(t); Ext.toast(this, getString(R.string.music_act_add_queue)) },
                    onAddPlaylist = { Ext.go(this, MusicPickerActivity::class.java, "mode" to MusicPickerActivity.MODE_ADD_TO_PLAYLIST, "tid" to t.id) },
                    onDetails = { MusicSheets.trackDetails(this, t) },
                    onOpenAlbum = { t.albumId?.let { a -> Ext.go(this, MusicAlbumDetailActivity::class.java, "aid" to a) } },
                    onOpenArtist = { Ext.go(this, MusicArtistDetailActivity::class.java, "arid" to t.artistId) }
                )
            })
    }
}
