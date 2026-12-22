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

/** J+K. PLAYLIST DETAIL — hero, Play/Acak/Tambah, keluarkan lagu (file asli aman), hapus playlist. */
class MusicPlaylistDetailActivity : AppCompatActivity() {

    private var pid = "mpl1"
    private val listener = { if (!isFinishing) renderNow() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_playlist_detail)
        pid = intent.safeId("pid", "mpl1")
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnAddTracks).setOnClickListener {
            Ext.go(this, MusicPickerActivity::class.java, "mode" to MusicPickerActivity.MODE_PICK_FOR_PLAYLIST, "pid" to pid)
        }
        findViewById<View>(R.id.btnPlayAll).setOnClickListener {
            val tracks = MusicMockData.tracksOfPlaylist(pid)
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }
        }
        findViewById<View>(R.id.btnShuffle).setOnClickListener {
            MusicPlayer.shuffle = true
            val tracks = MusicMockData.tracksOfPlaylist(pid)
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }
            Ext.demoToast(this, getString(R.string.music_act_shuffle))
        }
        findViewById<View>(R.id.btnOverflow).setOnClickListener { v -> overflow(v) }
    }

    override fun onResume() {
        super.onResume()
        render()
        MusicPlayer.addListener(listener)
    }

    override fun onPause() {
        MusicPlayer.removeListener(listener)
        super.onPause()
    }

    private fun overflow(v: View) {
        val pl = MusicMockData.playlist(pid) ?: return
        val tracks = MusicMockData.tracksOfPlaylist(pid)
        val pm = PopupMenu(this, v)
        pm.menu.add(getString(R.string.music_act_edit)).setOnMenuItemClickListener {
            Ext.go(this, MusicPlaylistEditActivity::class.java, "pid" to pid); true
        }
        pm.menu.add(getString(R.string.music_act_to_writing)).setOnMenuItemClickListener {
            MusicMockData.lastWritingPlaylistId = pid
            Ext.demoToast(this, getString(R.string.music_act_to_writing)); true
        }
        pm.menu.add(getString(R.string.music_act_play_all)).setOnMenuItemClickListener {
            tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }; true
        }
        pm.menu.add(getString(R.string.music_act_delete)).setOnMenuItemClickListener {
            confirmDelete(); true
        }
        pm.show()
    }

    private fun confirmDelete() {
        val pl = MusicMockData.playlist(pid) ?: return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.music_pl_delete_title))
            .setMessage(getString(R.string.music_pl_delete_body, pl.name))
            .setNegativeButton(R.string.music_act_cancel, null)
            .setPositiveButton(R.string.music_act_delete) { _, _ ->
                // M5: hapus playlist di Room; lagu asli tidak disentuh.
                com.novera.app.util.MusicUserStore.deletePlaylist(pl.id)
                if (MusicMockData.lastWritingPlaylistId == pid) MusicMockData.lastWritingPlaylistId = null
                Ext.demoToast(this, getString(R.string.music_pl_deleted))
                finish()
            }
            .show()
    }

    private fun renderNow() {
        val rv = findViewById<RecyclerView>(R.id.rvTracks)
        (rv.adapter as? TrackAdapter)?.notifyDataSetChanged()
    }

    private fun render() {
        val pl = MusicMockData.playlist(pid) ?: run { finish(); return }
        val tracks = MusicMockData.tracksOfPlaylist(pid)
        val plArt = findViewById<com.novera.app.util.MusicArt>(R.id.plArt)
        plArt.variant = pl.id.hashCode() % 4
        com.novera.app.util.MusicCover.bindRepresentative(plArt, pl.trackIds.mapNotNull { MusicMockData.track(it) })
        findViewById<TextView>(R.id.tvName).text = pl.name
        findViewById<TextView>(R.id.tvDesc).text = pl.desc.ifBlank { getString(R.string.music_pl_empty_body) }
        findViewById<TextView>(R.id.tvSub).text = pl.updatedLabel
        findViewById<TextView>(R.id.tvCounts).text = buildString {
            append(MusicLogic.countLabel(tracks.size).ifBlank { getString(R.string.music_pl_empty_title) })
            if (tracks.isNotEmpty()) append(" · " + getString(R.string.music_total_duration_fmt,
                MusicLogic.durationLabel(MusicLogic.totalDuration(tracks))))
        }
        val rv = findViewById<RecyclerView>(R.id.rvTracks)
        val state = findViewById<ViewGroup>(R.id.detailState)
        if (tracks.isEmpty()) {
            rv.visibility = View.GONE
            state.visibility = View.VISIBLE
            States.show(state, States.empty(this, R.drawable.music_playlist,
                getString(R.string.music_pl_empty_title), getString(R.string.music_pl_empty_body),
                getString(R.string.music_act_add_tracks)) {
                Ext.go(this, MusicPickerActivity::class.java, "mode" to MusicPickerActivity.MODE_PICK_FOR_PLAYLIST, "pid" to pid)
            })
            return
        }
        state.removeAllViews()
        state.visibility = View.GONE
        rv.visibility = View.VISIBLE
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = TrackAdapter(tracks, showFolderMeta = false,
            onOpen = { t -> MusicSheets.playTrackDemo(this, t, tracks) },
            onLongPress = { t -> confirmRemove(t) },
            onMore = { t ->
                MusicSheets.trackActions(this, t,
                    onPlay = { MusicSheets.playTrackDemo(this, t, tracks) },
                    onPlayNext = { MusicPlayer.playNextInQueue(t); Ext.demoToast(this, getString(R.string.music_act_play_next)) },
                    onAddQueue = { MusicPlayer.addToQueue(t); Ext.demoToast(this, getString(R.string.music_act_add_queue)) },
                    onAddPlaylist = {
                        // di dalam playlist: aksi "Tambahkan ke Playlist" lain lewat picker
                        Ext.go(this, MusicPickerActivity::class.java, "mode" to MusicPickerActivity.MODE_ADD_TO_PLAYLIST, "tid" to t.id)
                    },
                    onDetails = { MusicSheets.trackDetails(this, t) },
                    onOpenAlbum = { t.albumId?.let { a -> Ext.go(this, MusicAlbumDetailActivity::class.java, "aid" to a) } },
                    onOpenArtist = { Ext.go(this, MusicArtistDetailActivity::class.java, "arid" to t.artistId) }
                )
            })
    }

    private fun confirmRemove(t: com.novera.app.data.MusicTrack) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.music_pl_remove_track_title))
            .setMessage(getString(R.string.music_pl_remove_track_body, t.title))
            .setNegativeButton(R.string.music_act_cancel, null)
            .setPositiveButton(R.string.music_act_delete) { _, _ ->
                // M5: hanya tautan playlist yang dihapus (file tetap di perangkat).
                com.novera.app.util.MusicUserStore.removeTrack(pid, t.id)
                Ext.demoToast(this, getString(R.string.music_pl_track_removed))
                render()
            }
            .show()
    }
}
