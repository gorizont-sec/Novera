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

/** H. FOLDER DETAIL — daftar audio dalam folder; folder kosong punya empty state. */
class MusicFolderDetailActivity : AppCompatActivity() {

    private var fid = "mf1"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_folder_detail)
        fid = intent.safeId("fid", "mf1")
        val folder = MusicMockData.folder(fid) ?: run { finish(); return }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvTitle).text = folder.name
        findViewById<TextView>(R.id.tvSub).text = folder.path
        val detailArt = findViewById<com.novera.app.util.MusicArt>(R.id.detailArt)
        detailArt.variant = folder.id.hashCode() % 4
        com.novera.app.util.MusicCover.bindRepresentative(detailArt, MusicMockData.tracksOfFolder(fid))
        findViewById<TextView>(R.id.tvName).text = folder.name
        val tracks = MusicMockData.tracksOfFolder(fid)
        findViewById<TextView>(R.id.tvMeta).text = ""
        findViewById<TextView>(R.id.tvCounts).text =
            MusicLogic.countLabel(tracks.size).ifBlank { getString(R.string.music_pl_empty_title) }
        findViewById<View>(R.id.btnPlayAll).setOnClickListener {
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }
        }
        findViewById<View>(R.id.btnShuffle).setOnClickListener {
            MusicPlayer.shuffle = true
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }
            Ext.toast(this, getString(R.string.music_act_shuffle))
        }
        findViewById<View>(R.id.btnOverflow).setOnClickListener { v ->
            val pm = PopupMenu(this, v)
            pm.menu.add(getString(R.string.music_act_play_all)).setOnMenuItemClickListener {
                tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }; true
            }
            pm.menu.add(getString(R.string.music_act_add_queue)).setOnMenuItemClickListener {
                tracks.forEach { MusicPlayer.addToQueue(it) }; true
            }
            pm.show()
        }
        render(tracks)
    }

    private fun render(tracks: List<com.novera.app.data.MusicTrack>) {
        val rv = findViewById<RecyclerView>(R.id.rvTracks)
        val state = findViewById<ViewGroup>(R.id.detailState)
        if (tracks.isEmpty()) {
            rv.visibility = View.GONE
            state.visibility = View.VISIBLE
            States.show(state, States.empty(this, R.drawable.music_folder,
                getString(R.string.music_empty_title), getString(R.string.music_pl_empty_body),
                getString(R.string.music_act_scan_again)) {
                rescan()
            })
            return
        }
        state.removeAllViews()
        state.visibility = View.GONE
        rv.visibility = View.VISIBLE
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = TrackAdapter(tracks, showFolderMeta = true,
            onOpen = { t -> MusicSheets.playTrackDemo(this, t, tracks) },
            onMore = { t ->
                MusicSheets.trackActions(this, t,
                    onPlay = { MusicSheets.playTrackDemo(this, t, tracks) },
                    onPlayNext = { MusicPlayer.playNextInQueue(t); Ext.toast(this, getString(R.string.music_act_play_next)) },
                    onAddQueue = { MusicPlayer.addToQueue(t); Ext.toast(this, getString(R.string.music_act_add_queue)) },
                    onAddPlaylist = { Ext.go(this, MusicPickerActivity::class.java, "mode" to MusicPickerActivity.MODE_ADD_TO_PLAYLIST, "tid" to t.id) },
                    onDetails = { MusicSheets.trackDetails(this, t) },
                    onOpenAlbum = { t.albumId?.let { a -> Ext.go(this, MusicAlbumDetailActivity::class.java, "aid" to a) } },
                    onOpenArtist = { Ext.go(this, MusicArtistDetailActivity::class.java, "arid" to t.artistId) }
                )
            })
    }

    private fun rescan() {
        com.novera.app.data.MusicFlags.scan = com.novera.app.data.MusicFlags.Scan.RUNNING
        MusicSheets.scanSheet(this, onDone = { render(MusicMockData.tracksOfFolder(fid)) }, onFail = { render(MusicMockData.tracksOfFolder(fid)) })
    }
}
