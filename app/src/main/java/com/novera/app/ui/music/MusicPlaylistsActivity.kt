package com.novera.app.ui.music

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.util.Ext
import com.novera.app.util.MusicLogic
import com.novera.app.util.States

/** I. PLAYLISTS — daftar playlist pengguna + CTA buat + empty state. */
class MusicPlaylistsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_playlists)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnCreate).setOnClickListener {
            Ext.go(this, MusicPlaylistEditActivity::class.java)
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val rv = findViewById<RecyclerView>(R.id.rvPlaylists)
        val state = findViewById<ViewGroup>(R.id.playlistsState)
        val playlists = MusicMockData.playlists
        findViewById<TextView>(R.id.tvCount).text = MusicLogic.unitCount(playlists.size,
            getString(R.string.music_unit_playlist))
        if (playlists.isEmpty()) {
            rv.visibility = View.GONE
            state.visibility = View.VISIBLE
            States.show(state, States.empty(this, R.drawable.music_playlist,
                getString(R.string.music_pl_empty_title), getString(R.string.music_pl_empty_body),
                getString(R.string.music_pl_create)) {
                Ext.go(this, MusicPlaylistEditActivity::class.java)
            })
            return
        }
        state.removeAllViews()
        state.visibility = View.GONE
        rv.visibility = View.VISIBLE
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = PlaylistAdapter(playlists, showMore = true,
            onOpen = { pl -> Ext.go(this, MusicPlaylistDetailActivity::class.java, "pid" to pl.id) },
            onMore = { pl -> playlistMenu(pl) })
    }

    private fun playlistMenu(pl: com.novera.app.data.MusicPlaylist) {
        val tracks = MusicMockData.tracksOfPlaylist(pl.id)
        MusicSheets.playlistActions(this, pl,
            onPlay = { tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) } },
            onShuffle = {
                com.novera.app.util.MusicPlayer.shuffle = true
                tracks.firstOrNull()?.let { MusicSheets.playTrackDemo(this, it, tracks) }
            },
            onEdit = { Ext.go(this, MusicPlaylistEditActivity::class.java, "pid" to pl.id) },
            onToWriting = {
                MusicMockData.lastWritingPlaylistId = pl.id
                Ext.demoToast(this, getString(R.string.music_act_to_writing))
            },
            onDelete = {
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(getString(R.string.music_pl_delete_title))
                    .setMessage(getString(R.string.music_pl_delete_body, pl.name))
                    .setNegativeButton(R.string.music_act_cancel, null)
                    .setPositiveButton(R.string.music_act_delete) { _, _ ->
                        com.novera.app.util.MusicUserStore.deletePlaylist(pl.id)
                        if (MusicMockData.lastWritingPlaylistId == pl.id) MusicMockData.lastWritingPlaylistId = null
                        Ext.demoToast(this, getString(R.string.music_pl_deleted))
                        render()
                    }
                    .show()
            })
    }
}
