package com.novera.app.ui.music

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.util.Ext
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicPlayer
import com.novera.app.util.States
import com.novera.app.util.dp
import com.novera.app.util.safeId

/**
 * D. ALBUM DETAIL — hero artwork, Play All / Acak, daftar track, overflow album.
 * Hanya metadata yang benar-benar ada yang ditampilkan (tidak ada angka karangan).
 */
class MusicAlbumDetailActivity : AppCompatActivity() {

    private var aid = "mal1"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_album_detail)
        aid = intent.safeId("aid", "mal1")
        val album = MusicMockData.album(aid) ?: run { finish(); return }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvSub).text =
            MusicMockData.artist(album.artistId)?.name ?: getString(R.string.music_unknown_artist)
        val detailArt = findViewById<com.novera.app.util.MusicArt>(R.id.detailArt)
        detailArt.variant = album.id.hashCode() % 4
        com.novera.app.util.MusicCover.bindRepresentative(detailArt, MusicMockData.tracksOfAlbum(album.id))
        findViewById<TextView>(R.id.tvName).text = album.name
        findViewById<TextView>(R.id.tvMeta).text = album.year
        val tracks = MusicMockData.tracksOfAlbum(aid)
        findViewById<TextView>(R.id.tvCounts).text = buildString {
            append(MusicLogic.countLabel(tracks.size).ifBlank { getString(R.string.music_no_album) })
            if (tracks.isNotEmpty()) append(" · " + getString(R.string.music_total_duration_fmt,
                MusicLogic.durationLabel(MusicLogic.totalDuration(tracks))))
        }
        findViewById<View>(R.id.btnPlayAll).setOnClickListener {
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }
        }
        findViewById<View>(R.id.btnShuffle).setOnClickListener {
            MusicPlayer.shuffle = true
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }
            Ext.toast(this, getString(R.string.music_act_shuffle))
        }
        findViewById<View>(R.id.btnOverflow).setOnClickListener { v -> overflow(v, album.name) }
        render(tracks)
    }

    private fun overflow(v: View, name: String) {
        val tracks = MusicMockData.tracksOfAlbum(aid)
        val pm = PopupMenu(this, v)
        pm.menu.add(getString(R.string.music_act_play_all)).setOnMenuItemClickListener {
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }; true
        }
        pm.menu.add(getString(R.string.music_act_shuffle)).setOnMenuItemClickListener {
            MusicPlayer.shuffle = true
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }; true
        }
        pm.menu.add(getString(R.string.music_act_add_queue)).setOnMenuItemClickListener {
            tracks.forEach { MusicPlayer.addToQueue(it) }; true
        }
        pm.menu.add(getString(R.string.music_act_add_playlist)).setOnMenuItemClickListener {
            Ext.go(this, MusicPickerActivity::class.java,
                "mode" to MusicPickerActivity.MODE_ADD_ALBUM_TO_PLAYLIST, "aid" to aid); true
        }
        pm.menu.add(getString(R.string.music_act_details)).setOnMenuItemClickListener {
            Ext.toast(this, name + " · " + MusicLogic.countLabel(tracks.size)); true
        }
        pm.show()
    }

    override fun onResume() {
        super.onResume()
        render(MusicMockData.tracksOfAlbum(aid))
    }

    private fun render(tracks: List<com.novera.app.data.MusicTrack>) {
        val rv = findViewById<RecyclerView>(R.id.rvTracks)
        val state = findViewById<ViewGroup>(R.id.detailState)
        if (tracks.isEmpty()) {
            rv.visibility = View.GONE
            state.visibility = View.VISIBLE
            States.show(state, States.empty(this, R.drawable.music_album, getString(R.string.music_pl_empty_title),
                getString(R.string.music_pl_empty_body), null, null))
            return
        }
        state.removeAllViews()
        state.visibility = View.GONE
        rv.visibility = View.VISIBLE
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = TrackAdapter(tracks, showFolderMeta = false,
            onOpen = { t -> MusicSheets.playTrackDemo(this, t, tracks) },
            onMore = { t ->
                MusicSheets.trackActions(this, t,
                    onPlay = { MusicSheets.playTrackDemo(this, t, tracks) },
                    onPlayNext = { MusicPlayer.playNextInQueue(t); Ext.toast(this, getString(R.string.music_act_play_next)) },
                    onAddQueue = { MusicPlayer.addToQueue(t); Ext.toast(this, getString(R.string.music_act_add_queue)) },
                    onAddPlaylist = { Ext.go(this, MusicPickerActivity::class.java, "mode" to MusicPickerActivity.MODE_ADD_TO_PLAYLIST, "tid" to t.id) },
                    onDetails = { MusicSheets.trackDetails(this, t) },
                    onOpenAlbum = { finish() },
                    onOpenArtist = { Ext.go(this, MusicArtistDetailActivity::class.java, "arid" to t.artistId) }
                )
            })
    }
}
