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
import com.novera.app.util.MusicPlayer
import com.novera.app.util.States
import com.novera.app.util.safeText
import com.novera.app.util.safeIdOrNull

/**
 * P. SELECT TRACK / SELECT PLAYLIST — satu layar picker dengan mode:
 *  - MODE_ADD_TO_PLAYLIST: pilih lagu untuk ditambahkan ke playlist (tidak menghapus file).
 *  - MODE_ADD_ALBUM_TO_PLAYLIST: pilih playlist tujuan untuk seluruh lagu album.
 *  - MODE_PICK_FOR_PLAYLIST: pilih lagu untuk diisi ke playlist kosong/ditambah.
 *  - MODE_WRITING_TRACK: pilih lagu untuk Writing Ambience.
 *  - MODE_WRITING_PLAYLIST: pilih playlist untuk Writing Ambience.
 */
class MusicPickerActivity : AppCompatActivity() {

    companion object {
        const val MODE_ADD_TO_PLAYLIST = "add_to_playlist"
        const val MODE_ADD_ALBUM_TO_PLAYLIST = "add_album_to_playlist"
        const val MODE_PICK_FOR_PLAYLIST = "pick_for_playlist"
        const val MODE_WRITING_TRACK = "writing_track"
        const val MODE_WRITING_PLAYLIST = "writing_playlist"

        /** Pembuka satu pintu agar pemanggil tidak menyusun extra manual. */
        fun start(context: android.content.Context, mode: String) =
            com.novera.app.util.Ext.go(context, MusicPickerActivity::class.java, "mode" to mode)
    }

    private var mode = MODE_ADD_TO_PLAYLIST
    private var pid: String? = null
    private var aid: String? = null
    private var tid: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_picker)
        mode = intent.safeText("mode", MODE_ADD_TO_PLAYLIST)
        pid = intent.safeIdOrNull("pid")
        aid = intent.safeIdOrNull("aid")
        tid = intent.safeIdOrNull("tid")
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        render()
    }

    private fun render() {
        val tvTitle = findViewById<TextView>(R.id.tvTitle)
        val tvSub = findViewById<TextView>(R.id.tvSub)
        val rv = findViewById<RecyclerView>(R.id.rvPicker)
        val state = findViewById<ViewGroup>(R.id.pickerState)
        when (mode) {
            MODE_ADD_TO_PLAYLIST, MODE_PICK_FOR_PLAYLIST -> {
                val target = pid?.let { MusicMockData.playlist(it) }
                tvTitle.text = getString(R.string.music_pl_pick_title, target?.name ?: "")
                tvSub.text = getString(R.string.music_act_add_tracks)
                val list = pid?.let { MusicMockData.pickableForPlaylist(it) } ?: emptyList()
                if (list.isEmpty()) {
                    rv.visibility = View.GONE
                    States.show(state, States.empty(this, R.drawable.music_note,
                        getString(R.string.music_pl_empty_title),
                        getString(R.string.music_search_no_results_body)))
                    return
                }
                state.removeAllViews()
                rv.visibility = View.VISIBLE
                rv.layoutManager = LinearLayoutManager(this)
                rv.adapter = TrackAdapter(list,
                    onOpen = { t ->
                        pid?.let { p -> com.novera.app.util.MusicUserStore.addTracks(p, listOf(t)) }
                        Ext.toast(this, getString(R.string.music_pl_added_toast, t.title))
                        finish()
                    })
            }
            MODE_ADD_ALBUM_TO_PLAYLIST -> {
                tvTitle.text = getString(R.string.music_pl_pick_title, "")
                tvSub.text = getString(R.string.music_act_add_playlist)
                val playlists = MusicMockData.playlists
                rv.visibility = View.VISIBLE
                state.removeAllViews()
                rv.layoutManager = LinearLayoutManager(this)
                rv.adapter = PlaylistAdapter(playlists, showMore = false,
                    onOpen = { pl ->
                        val tracks = aid?.let { MusicMockData.tracksOfAlbum(it) } ?: emptyList()
                        com.novera.app.util.MusicUserStore.addTracks(pl.id, tracks)
                        Ext.toast(this, getString(R.string.music_pl_added_toast, pl.name))
                        finish()
                    },
                    onMore = null)
            }
            MODE_WRITING_TRACK -> {
                tvTitle.text = getString(R.string.music_title_picker)
                tvSub.text = getString(R.string.music_act_use_this_song)
                val list = MusicMockData.tracks
                rv.visibility = View.VISIBLE
                state.removeAllViews()
                rv.layoutManager = LinearLayoutManager(this)
                rv.adapter = TrackAdapter(list, showFolderMeta = true,
                    onOpen = { t ->
                        // r1.7: memilih lagu = LANGSUNG memindahkan pemutaran (revisi pengguna:
                        // sebelumnya hanya menyimpan pilihan sehingga lagu A tidak berganti ke B).
                        MusicMockData.lastWritingPlaylistId = null
                        MusicMockData.lastWritingTrackId = t.id
                        MusicPlayer.play(t, list)
                        Ext.toast(this, getString(R.string.music_act_use_this_song))
                        finish()
                    })
            }
            else -> { // MODE_WRITING_PLAYLIST
                tvTitle.text = getString(R.string.music_title_pick_playlist)
                tvSub.text = getString(R.string.music_act_use_this_playlist)
                val list = MusicMockData.playlists
                rv.visibility = View.VISIBLE
                state.removeAllViews()
                rv.layoutManager = LinearLayoutManager(this)
                rv.adapter = PlaylistAdapter(list, showMore = false,
                    onOpen = { pl ->
                        // r1.7: pilih playlist = langsung putar seluruh lagunya sebagai antrean.
                        MusicMockData.lastWritingPlaylistId = pl.id
                        val q = MusicMockData.tracksOfPlaylist(pl.id)
                        q.firstOrNull()?.let { MusicPlayer.play(it, q) }
                        Ext.toast(this, getString(R.string.music_act_use_this_playlist))
                        finish()
                    },
                    onMore = null)
            }
        }
        // r1.7: bila daftar tampil, area state (sebelumnya separuh layar kosong di atas) ditutup
        state.visibility = if (rv.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        if (rv.visibility == View.VISIBLE) state.removeAllViews()
    }
}
