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
import com.novera.app.util.safeId

/** F. ARTIST DETAIL — hero artis, Play/Acak, daftar album + lagu, overflow. */
class MusicArtistDetailActivity : AppCompatActivity() {

    private var arid = "mar1"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_artist_detail)
        arid = intent.safeId("arid", "mar1")
        val artist = MusicMockData.artist(arid) ?: run { finish(); return }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvSub).text = artist.name
        val detailArt = findViewById<com.novera.app.util.MusicArt>(R.id.detailArt)
        detailArt.variant = artist.id.hashCode() % 4
        com.novera.app.util.MusicCover.bindRepresentative(detailArt, MusicMockData.tracksOfArtist(artist.id))
        findViewById<TextView>(R.id.tvName).text = artist.name
        val tracks = MusicMockData.tracksOfArtist(arid)
        val albums = MusicMockData.albumsOfArtist(arid)
        findViewById<TextView>(R.id.tvMeta).text =
            getString(R.string.music_artist_songs_albums, tracks.size, albums.size)
        findViewById<TextView>(R.id.tvCounts).text =
            getString(R.string.music_total_duration_fmt, MusicLogic.durationLabel(MusicLogic.totalDuration(tracks)))
        findViewById<View>(R.id.btnPlayAll).setOnClickListener {
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }
        }
        findViewById<View>(R.id.btnShuffle).setOnClickListener {
            MusicPlayer.shuffle = true
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }
            Ext.toast(this, getString(R.string.music_act_shuffle))
        }
        findViewById<View>(R.id.btnOverflow).setOnClickListener { v -> overflow(v) }

        val rvAlbums = findViewById<RecyclerView>(R.id.rvArtistAlbums)
        rvAlbums.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvAlbums.adapter = AlbumAdapter(albums) { a ->
            Ext.go(this, MusicAlbumDetailActivity::class.java, "aid" to a.id)
        }
        render(tracks)
    }

    private fun overflow(v: View) {
        val tracks = MusicMockData.tracksOfArtist(arid)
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
        pm.show()
    }

    private fun render(tracks: List<com.novera.app.data.MusicTrack>) {
        val rv = findViewById<RecyclerView>(R.id.rvTracks)
        val state = findViewById<ViewGroup>(R.id.detailState)
        if (tracks.isEmpty()) {
            rv.visibility = View.GONE
            state.visibility = View.VISIBLE
            States.show(state, States.empty(this, R.drawable.music_artist,
                getString(R.string.music_pl_empty_title), getString(R.string.music_pl_empty_body), null, null))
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
                    onOpenAlbum = { t.albumId?.let { a -> Ext.go(this, MusicAlbumDetailActivity::class.java, "aid" to a) } },
                    onOpenArtist = { }
                )
            })
    }
}
