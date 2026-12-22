package com.novera.app.ui.music

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.data.MusicFlags
import com.novera.app.data.MusicMockData
import com.novera.app.util.Ext
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicPlayer
import com.novera.app.util.States

/** B. ALL SONGS — daftar lagu dengan filter chip + urutkan/saring sheet. */
class MusicSongsActivity : AppCompatActivity() {

    private var sortIdx = MusicLogic.SORT_NAME
    private var filterIdx = MusicLogic.FILTER_ALL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_songs)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSearch).setOnClickListener {
            Ext.go(this, MusicSearchActivity::class.java)
        }
        findViewById<View>(R.id.btnFilter).setOnClickListener {
            MusicSheets.sortFilterSheet(this, sortIdx, filterIdx) { s, f ->
                sortIdx = s; filterIdx = f; render()
            }
        }
        buildChips()
        render()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildChips() {
        val box = findViewById<LinearLayout>(R.id.filterChips)
        box.removeAllViews()
        val filters = listOf(getString(R.string.music_filter_all),
            getString(R.string.music_filter_fav), getString(R.string.music_filter_new))
        filters.forEachIndexed { i, label ->
            val t = TextView(this)
            t.text = label
            t.setPadding(dp(13), dp(6), dp(13), dp(6))
            t.gravity = Gravity.CENTER
            t.textSize = 13f
            t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
            t.setBackgroundResource(R.drawable.bg_chip)
            t.setTextColor(getColor(if (i == filterIdx) R.color.gold_text else R.color.text_secondary))
            t.setOnClickListener { filterIdx = i; buildChips(); render() }
            box.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply { rightMargin = dp(8) })
        }
    }

    private fun render() {
        val rv = findViewById<RecyclerView>(R.id.rvSongs)
        val state = findViewById<ViewGroup>(R.id.songsState)
        val all = MusicMockData.tracks
        findViewById<TextView>(R.id.tvCount).text = MusicLogic.countLabel(all.size).ifBlank {
            getString(R.string.music_empty_title)
        }
        val list = MusicLogic.applySort(
            MusicLogic.applyFilter(all, filterIdx), sortIdx,
            { t -> MusicMockData.album(t.albumId)?.name ?: getString(R.string.music_no_album) },
            { t -> MusicMockData.artist(t.artistId)?.name ?: getString(R.string.music_unknown_artist) },
            { t -> MusicMockData.recentOrder.indexOf(t.id).let { if (it < 0) Int.MAX_VALUE else it } }
        )
        if (all.isEmpty()) {
            rv.visibility = View.GONE
            state.visibility = View.VISIBLE
            States.show(state, States.empty(this, R.drawable.music_note, getString(R.string.music_empty_title),
                getString(R.string.music_empty_body), getString(R.string.music_act_scan_again)) {
                MusicFlags.scan = MusicFlags.Scan.RUNNING
                MusicSheets.scanSheet(this, onDone = { render() }, onFail = { render() })
            })
            return
        }
        if (list.isEmpty()) {
            rv.visibility = View.GONE
            state.visibility = View.VISIBLE
            // Kosong-karena-filter: tombol kembali ke Semua (pelajaran Library r5)
            val v = States.empty(this, R.drawable.music_note, getString(R.string.music_search_no_results, ""),
                getString(R.string.music_search_no_results_body), getString(R.string.music_filter_all)) {
                filterIdx = MusicLogic.FILTER_ALL; buildChips(); render()
            }
            States.show(state, v)
            return
        }
        state.removeAllViews()
        state.visibility = View.GONE
        rv.visibility = View.VISIBLE
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = TrackAdapter(list,
            onOpen = { t -> MusicSheets.playTrackDemo(this, t, all) },
            onMore = { t -> trackMenu(t, all) })
    }

    private fun trackMenu(t: com.novera.app.data.MusicTrack, all: List<com.novera.app.data.MusicTrack>) {
        MusicSheets.trackActions(this, t,
            onPlay = { MusicSheets.playTrackDemo(this, t, all) },
            onPlayNext = { MusicPlayer.playNextInQueue(t); Ext.toast(this, getString(R.string.music_act_play_next)) },
            onAddQueue = { MusicPlayer.addToQueue(t); Ext.toast(this, getString(R.string.music_act_add_queue)) },
            onAddPlaylist = { Ext.go(this, MusicPickerActivity::class.java, "mode" to MusicPickerActivity.MODE_ADD_TO_PLAYLIST, "tid" to t.id) },
            onDetails = { MusicSheets.trackDetails(this, t) },
            onOpenAlbum = { t.albumId?.let { a -> Ext.go(this, MusicAlbumDetailActivity::class.java, "aid" to a) } },
            onOpenArtist = { Ext.go(this, MusicArtistDetailActivity::class.java, "arid" to t.artistId) }
        )
    }
}
