package com.novera.app.ui.music

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.novera.app.R
import com.novera.app.data.MusicAlbum
import com.novera.app.data.MusicFlags
import com.novera.app.data.MusicMockData
import com.novera.app.data.MusicPlaylist
import com.novera.app.data.MusicTrack
import com.novera.app.util.MusicAccess
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicPlayer
import com.novera.app.util.Ext
import com.novera.app.util.MusicRepo
import com.novera.app.util.dp

/**
 * Seluruh bottom sheet Music bertema Novera (bg_sheet + radius token + touch target cukup).
 * Tidak memakai AlertDialog polos untuk halaman penting — sesuai spesifikasi §7.
 */
object MusicSheets {

    private fun show(activity: Activity, layout: Int, bind: (View, BottomSheetDialog) -> Unit) {
        val sheet = BottomSheetDialog(activity)
        val v = LayoutInflater.from(activity).inflate(layout, null)
        sheet.setContentView(v)
        com.novera.app.util.MotionFx.install(v) // v0.9.12: jelly pada isi sheet
        v.findViewById<ImageButton?>(R.id.sheetClose)?.setOnClickListener { sheet.dismiss() }
        bind(v, sheet)
        sheet.show()
    }

    /** Sheet daftar aksi generik (menu overflow layar: Hub/Artis/Folder/Now Playing). */
    fun listSheet(
        activity: Activity, title: String, sub: String?,
        items: List<SheetItem>
    ) {
        val sheet = BottomSheetDialog(activity)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(0.dp(activity), 10.dp(activity), 0.dp(activity), 24.dp(activity))
        }
        val grab = View(activity)
        grab.setBackgroundResource(R.drawable.bg_nav_pill)
        box.addView(grab, LinearLayout.LayoutParams(40.dp(activity), 4.dp(activity)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val t = TextView(activity).apply {
            text = title; textSize = 16f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(activity.getColor(R.color.text_primary))
        }
        box.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = 10.dp(activity); leftMargin = 20.dp(activity)
        })
        if (sub != null) box.addView(TextView(activity).apply {
            text = sub; textSize = 11.5f; setTextColor(activity.getColor(R.color.text_tertiary))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = 2.dp(activity); leftMargin = 20.dp(activity)
        })
        items.forEach { it2 ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = 52.dp(activity); setPadding(20.dp(activity), 0.dp(activity), 16.dp(activity), 0.dp(activity))
                setOnClickListener {
                    sheet.dismiss()
                    if (it2.enabled) it2.onClick?.invoke()
                    else com.novera.app.util.Ext.demoToast(activity, activity.getString(R.string.music_coming_soon))
                }
            }
            row.addView(ImageView(activity).apply {
                setImageResource(it2.icon)
                setColorFilter(activity.getColor(if (it2.danger) R.color.error else R.color.gold_text))
                if (!it2.enabled) alpha = 0.4f
            }, LinearLayout.LayoutParams(22.dp(activity), 22.dp(activity)))
            row.addView(TextView(activity).apply {
                text = if (it2.enabled) it2.label else it2.label + " · " + activity.getString(R.string.music_coming_soon)
                textSize = 15f
                setTextColor(activity.getColor(if (it2.danger) R.color.error else R.color.text_primary))
                if (!it2.enabled) alpha = 0.5f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 14.dp(activity) })
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        sheet.setContentView(box)
        com.novera.app.util.MotionFx.install(box) // v0.9.12: jelly pada isi sheet
        sheet.show()
    }

    // ---------- Track Actions (7 aksi) ----------
    fun trackActions(
        activity: Activity, track: MusicTrack,
        onPlay: () -> Unit, onPlayNext: () -> Unit, onAddQueue: () -> Unit,
        onAddPlaylist: () -> Unit, onDetails: () -> Unit,
        onOpenAlbum: () -> Unit, onOpenArtist: () -> Unit
    ) {
        show(activity, R.layout.sheet_music_track_actions) { v, sheet ->
            v.findViewById<TextView>(R.id.trackActionsTitle).text = track.title
            v.findViewById<TextView>(R.id.trackActionsSub).text =
                (MusicMockData.artist(track.artistId)?.name ?: activity.getString(R.string.music_unknown_artist)) +
                    " · " + MusicLogic.durationLabel(track.durationSec)
            val fav = v.findViewById<LinearLayout>(R.id.rowFavorite)
            fav.findViewById<TextView>(R.id.rowFavoriteLabel).text = activity.getString(
                if (track.favorite) R.string.music_act_favorite_remove else R.string.music_act_favorite_add)
            bindRow(v, R.id.rowPlay) { sheet.dismiss(); onPlay() }
            bindRow(v, R.id.rowPlayNext) { sheet.dismiss(); onPlayNext() }
            bindRow(v, R.id.rowAddQueue) { sheet.dismiss(); onAddQueue() }
            bindRow(v, R.id.rowAddPlaylist) { sheet.dismiss(); onAddPlaylist() }
            bindRow(fav, 0) {
                sheet.dismiss()
                com.novera.app.util.MusicUserStore.setFavorite(track, !track.favorite)
                com.novera.app.util.Ext.demoToast(activity, if (track.favorite)
                    activity.getString(R.string.music_act_favorite_add) else activity.getString(R.string.music_act_favorite_remove))
            }
            if (com.novera.app.util.MusicAvailability.isMissing(track)) {
                // M3/M5: jangan memutar file yang tidak ada; beri alasan, bukan diam.
                v.findViewById<View>(R.id.missingHint)?.visibility = View.VISIBLE
                v.findViewById<View>(R.id.rowPlay)?.alpha = 0.5f
            }
            bindRow(v, R.id.rowDetails) { sheet.dismiss(); onDetails() }
            if (track.albumId == null) v.findViewById<LinearLayout>(R.id.rowOpenAlbum).visibility = View.GONE
            bindRow(v, R.id.rowOpenAlbum) { sheet.dismiss(); onOpenAlbum() }
            bindRow(v, R.id.rowOpenArtist) { sheet.dismiss(); onOpenArtist() }
        }
    }

    // ---------- Album Actions ----------
    fun albumActions(activity: Activity, album: MusicAlbum,
                     onPlay: () -> Unit, onShuffle: () -> Unit, onAddQueue: () -> Unit, onAddPlaylist: () -> Unit) {
        show(activity, R.layout.sheet_music_album_actions) { v, sheet ->
            v.findViewById<TextView>(R.id.sheetTitle).text = album.name
            v.findViewById<TextView>(R.id.sheetSub).text =
                (MusicMockData.artist(album.artistId)?.name ?: "") +
                    " · " + MusicLogic.countLabel(MusicMockData.tracksOfAlbum(album.id).size)
            bindRow(v, R.id.rowAlbumPlay) { sheet.dismiss(); onPlay() }
            bindRow(v, R.id.rowAlbumShuffle) { sheet.dismiss(); onShuffle() }
            bindRow(v, R.id.rowAlbumAddQueue) { sheet.dismiss(); onAddQueue() }
            bindRow(v, R.id.rowAlbumAddPlaylist) { sheet.dismiss(); onAddPlaylist() }
        }
    }

    // ---------- Playlist Actions ----------
    fun playlistActions(activity: Activity, pl: MusicPlaylist,
                        onPlay: () -> Unit, onShuffle: () -> Unit, onEdit: () -> Unit,
                        onToWriting: () -> Unit, onDelete: () -> Unit) {
        show(activity, R.layout.sheet_music_playlist_actions) { v, sheet ->
            v.findViewById<TextView>(R.id.sheetTitle).text = pl.name
            v.findViewById<TextView>(R.id.sheetSub).text =
                MusicLogic.countLabel(pl.trackIds.size) + " · " + pl.updatedLabel
            bindRow(v, R.id.rowPlPlay) { sheet.dismiss(); onPlay() }
            bindRow(v, R.id.rowPlShuffle) { sheet.dismiss(); onShuffle() }
            bindRow(v, R.id.rowPlEdit) { sheet.dismiss(); onEdit() }
            bindRow(v, R.id.rowPlToWriting) { sheet.dismiss(); onToWriting() }
            bindRow(v, R.id.rowPlDelete) { sheet.dismiss(); onDelete() }
        }
    }

    // ---------- Queue Actions ----------
    fun queueActions(activity: Activity, track: MusicTrack,
                     onPlayNow: () -> Unit, onMoveUp: () -> Unit, onMoveDown: () -> Unit, onRemove: () -> Unit) {
        show(activity, R.layout.sheet_music_queue_actions) { v, sheet ->
            v.findViewById<TextView>(R.id.sheetTitle).text = track.title
            v.findViewById<TextView>(R.id.sheetSub).text =
                (MusicMockData.artist(track.artistId)?.name ?: "") + " · " + MusicLogic.durationLabel(track.durationSec)
            bindRow(v, R.id.rowQPlay) { sheet.dismiss(); onPlayNow() }
            bindRow(v, R.id.rowQMoveUp) { sheet.dismiss(); onMoveUp() }
            bindRow(v, R.id.rowQMoveDown) { sheet.dismiss(); onMoveDown() }
            bindRow(v, R.id.rowQRemove) { sheet.dismiss(); onRemove() }
        }
    }

    // ---------- Sort & filter ----------
    fun sortFilterSheet(activity: Activity, sortIdx: Int, filterIdx: Int,
                        onApply: (Int, Int) -> Unit) {
        show(activity, R.layout.sheet_music_sort_filter) { v, sheet ->
            val sorts = listOf(
                activity.getString(R.string.music_sort_name), activity.getString(R.string.music_sort_artist),
                activity.getString(R.string.music_sort_album), activity.getString(R.string.music_sort_duration),
                activity.getString(R.string.music_sort_added), activity.getString(R.string.music_sort_recent))
            var curSort = sortIdx
            val sortRows = v.findViewById<LinearLayout>(R.id.sortRows)
            sorts.forEachIndexed { i, label ->
                val r = TextView(activity).apply {
                    text = if (i == curSort) "●  $label" else "○  $label"
                    textSize = 14.5f
                    setTextColor(activity.getColor(if (i == curSort) R.color.gold_text else R.color.text_primary))
                    minimumHeight = 44.dp(activity)
                    gravity = Gravity.CENTER_VERTICAL
                    setOnClickListener { curSort = i; sheet.dismiss(); onApply(curSort, filterIdx) }
                }
                sortRows.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            var curFilter = filterIdx
            val filters = listOf(activity.getString(R.string.music_filter_all),
                activity.getString(R.string.music_filter_fav), activity.getString(R.string.music_filter_new))
            val chips = v.findViewById<LinearLayout>(R.id.filterChips)
            filters.forEachIndexed { i, label ->
                val c = TextView(activity).apply {
                    text = label
                    setPadding(13.dp(activity), 6.dp(activity), 13.dp(activity), 6.dp(activity))
                    gravity = Gravity.CENTER; textSize = 13f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setBackgroundResource(R.drawable.bg_chip)
                    setTextColor(activity.getColor(if (i == curFilter) R.color.gold_text else R.color.text_secondary))
                    setOnClickListener { curFilter = i; sheet.dismiss(); onApply(curSort, curFilter) }
                }
                chips.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 34.dp(activity)).apply { rightMargin = 8.dp(activity) })
            }
        }
    }

    // ---------- Sleep Timer ----------
    fun sleepTimerSheet(activity: Activity) {
        show(activity, R.layout.sheet_music_sleep_timer) { v, sheet ->
            val state = v.findViewById<TextView>(R.id.timerState)
            val countdown = v.findViewById<TextView>(R.id.timerCountdown)
            val pauseBtn = v.findViewById<TextView>(R.id.btnTimerPause)
            val cancelBtn = v.findViewById<TextView>(R.id.btnTimerCancel)
            fun render() {
                val st = MusicPlayer.SleepTimer
                when {
                    !st.active -> {
                        state.text = activity.getString(R.string.music_sleep_inactive)
                        countdown.text = "0:00"
                        pauseBtn.text = activity.getString(R.string.music_act_pause_timer)
                        pauseBtn.isEnabled = false; pauseBtn.alpha = 0.4f
                        cancelBtn.isEnabled = false; cancelBtn.alpha = 0.4f
                    }
                    st.paused -> {
                        state.text = activity.getString(R.string.music_sleep_paused)
                        countdown.text = MusicLogic.clockLabel(st.remainingSec)
                        pauseBtn.text = activity.getString(R.string.music_act_resume_timer)
                        pauseBtn.isEnabled = true; pauseBtn.alpha = 1f
                        cancelBtn.isEnabled = true; cancelBtn.alpha = 1f
                    }
                    st.remainingSec <= 60 -> {
                        state.text = activity.getString(R.string.music_sleep_almost)
                        countdown.text = MusicLogic.clockLabel(st.remainingSec)
                        pauseBtn.text = activity.getString(R.string.music_act_pause_timer)
                        pauseBtn.isEnabled = true; pauseBtn.alpha = 1f
                        cancelBtn.isEnabled = true; cancelBtn.alpha = 1f
                    }
                    else -> {
                        state.text = activity.getString(R.string.music_sleep_running)
                        countdown.text = MusicLogic.clockLabel(st.remainingSec)
                        pauseBtn.text = activity.getString(R.string.music_act_pause_timer)
                        pauseBtn.isEnabled = true; pauseBtn.alpha = 1f
                        cancelBtn.isEnabled = true; cancelBtn.alpha = 1f
                    }
                }
            }
            val l = { render() }
            MusicPlayer.addListener(l)
            render()
            // chips durasi cepat
            val chips = v.findViewById<LinearLayout>(R.id.timerChips)
            MusicLogic.sleepOptions.forEach { m ->
                val c = TextView(activity).apply {
                    text = activity.getString(R.string.music_write_minutes_fmt, m)
                    setPadding(13.dp(activity), 6.dp(activity), 13.dp(activity), 6.dp(activity))
                    gravity = Gravity.CENTER; textSize = 13f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setBackgroundResource(R.drawable.bg_chip)
                    setTextColor(activity.getColor(R.color.text_secondary))
                    setOnClickListener {
                        MusicPlayer.SleepTimer.start(m, false)
                        com.novera.app.util.Ext.demoToast(activity, activity.getString(R.string.music_sleep_started, m))
                        render()
                    }
                }
                chips.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 34.dp(activity)).apply { rightMargin = 8.dp(activity) })
            }
            // aksi akhir (pilihan) — dua baris pilihan bertema
            val endBox = v.findViewById<LinearLayout>(R.id.timerEndActions)
            var stopAndEnd = MusicPlayer.SleepTimer.stopAndEndSession
            fun renderEnd() {
                endBox.removeAllViews()
                listOf(false to activity.getString(R.string.music_sleep_action_stop),
                    true to activity.getString(R.string.music_sleep_action_stop_session)).forEach { (val_, label) ->
                    val r = TextView(activity).apply {
                        text = if (stopAndEnd == val_) "●  $label" else "○  $label"
                        textSize = 14f
                        setTextColor(activity.getColor(if (stopAndEnd == val_) R.color.gold_text else R.color.text_primary))
                        minimumHeight = 42.dp(activity)
                        gravity = Gravity.CENTER_VERTICAL
                        setOnClickListener { stopAndEnd = val_; renderEnd() }
                    }
                    endBox.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                }
            }
            renderEnd()
            pauseBtn.setOnClickListener {
                val st = MusicPlayer.SleepTimer
                if (!st.active) return@setOnClickListener
                if (st.paused) st.resume() else st.pause()
            }
            v.findViewById<TextView>(R.id.btnTimerAdd).setOnClickListener {
                MusicPlayer.SleepTimer.addMinutes(10); render()
            }
            cancelBtn.setOnClickListener { MusicPlayer.SleepTimer.cancel() }
            v.findViewById<TextView>(R.id.btnTimerCustom).setOnClickListener {
                val et = v.findViewById<EditText>(R.id.etTimerCustom)
                val m = et.text.toString().toIntOrNull()
                if (m != null && m in 1..600) {
                    MusicPlayer.SleepTimer.start(m, stopAndEnd)
                    com.novera.app.util.Ext.demoToast(activity, activity.getString(R.string.music_sleep_started, m))
                    render()
                } else {
                    com.novera.app.util.Ext.demoToast(activity, "Masukkan menit 1–600")
                }
            }
            sheet.setOnDismissListener { MusicPlayer.removeListener(l) }
        }
    }

    // ---------- Editor music panel ----------
    fun editorPanel(activity: Activity) {
        show(activity, R.layout.sheet_music_editor_panel) { v, sheet ->
            val art = v.findViewById<com.novera.app.util.MusicArt>(R.id.panelArt)
            val title = v.findViewById<TextView>(R.id.panelTitle)
            val sub = v.findViewById<TextView>(R.id.panelSub)
            val toggle = v.findViewById<ImageButton>(R.id.panelToggle)
            fun render() {
                val cur = MusicPlayer.current
                val sel = cur ?: MusicMockData.lastWritingTrackId?.let { MusicMockData.track(it) }
                if (sel == null) {
                    title.text = activity.getString(R.string.music_write_none)
                    sub.text = ""
                    toggle.isEnabled = false; toggle.alpha = 0.4f
                } else {
                    title.text = sel.title
                    sub.text = (MusicMockData.artist(sel.artistId)?.name ?: "") + " · " +
                        activity.getString(if (MusicPlayer.playing) R.string.music_state_playing else R.string.music_state_paused)
                    art.variant = sel.id.hashCode() % 4
                    com.novera.app.util.MusicCover.bind(art, sel)
                    toggle.setImageResource(if (MusicPlayer.playing && cur?.id == sel.id) R.drawable.music_pause else R.drawable.music_play)
                    toggle.isEnabled = true; toggle.alpha = 1f
                    toggle.contentDescription = activity.getString(if (MusicPlayer.playing) R.string.music_cd_pause else R.string.music_cd_play)
                }
            }
            val l = { render() }
            MusicPlayer.addListener(l)
            render()
            toggle.setOnClickListener {
                val cur = MusicPlayer.current
                if (cur != null) MusicPlayer.toggle()
                else {
                    val sel = MusicMockData.lastWritingTrackId?.let { MusicMockData.track(it) }
                    if (sel != null) playTrackDemo(activity, sel, fromWriting = true)
                }
            }
            bindRow(v, R.id.panelPickTrack) { sheet.dismiss(); MusicPickerActivity.start(activity, MusicPickerActivity.MODE_WRITING_TRACK) }
            bindRow(v, R.id.panelPickPlaylist) { sheet.dismiss(); MusicPickerActivity.start(activity, MusicPickerActivity.MODE_WRITING_PLAYLIST) }
            bindRow(v, R.id.panelSession) { sheet.dismiss(); com.novera.app.util.Ext.go(activity, MusicWritingAmbienceActivity::class.java) }
            bindRow(v, R.id.panelOpenHub) { sheet.dismiss(); com.novera.app.util.Ext.go(activity, MusicHubActivity::class.java) }
            sheet.setOnDismissListener { MusicPlayer.removeListener(l) }
        }
    }

    /** Aksi pemutaran demo yang sama untuk semua layar (dengan dialog format tidak didukung). */
    fun playTrackDemo(activity: Activity, track: MusicTrack, queue: List<MusicTrack>? = null, fromWriting: Boolean = false) {
        if (MusicFlags.demoPlaybackError && MusicFlags.demoContent) {
            com.novera.app.util.Ext.demoToast(activity, activity.getString(R.string.music_playback_error_title))
            MusicPlayer.play(track, queue ?: listOf(track))
            return
        }
        if (track.unsupported) {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.music_unsupported_title)
                .setMessage(R.string.music_unsupported_body)
                .setPositiveButton(R.string.music_act_close, null)
                .show()
            return
        }
        val q = queue ?: listOf(track)
        MusicPlayer.play(track, q)
        if (fromWriting) {
            MusicMockData.lastWritingTrackId = track.id
        }
    }

    // ---------- Scan progress (demo) ----------
    fun scanSheet(activity: Activity, onDone: () -> Unit, onFail: (() -> Unit)? = null) {
        show(activity, R.layout.sheet_music_scan) { v, sheet ->
            v.findViewById<TextView>(R.id.btnScanCancel).setOnClickListener {
                MusicAccess.cancelScan()
                sheet.dismiss()
            }
            // Pemindaian NYATA MediaStore (r1.4; sebelumnya timer demo 1,4 detik).
            MusicAccess.scanAsync(activity.applicationContext,
                onDone = { n ->
                    if (!activity.isFinishing) sheet.dismiss()
                    android.widget.Toast.makeText(activity,
                        activity.getString(R.string.music_scan_done) + " · " +
                            MusicLogic.countLabel(n), android.widget.Toast.LENGTH_SHORT).show()
                    onDone()
                },
                onFail = {
                    if (!activity.isFinishing) sheet.dismiss()
                    onFail?.invoke()
                })
        }
    }

    // ---------- Track details ----------
    fun trackDetails(activity: Activity, track: MusicTrack) {
        show(activity, R.layout.sheet_music_track_details) { v, _ ->
            val art = v.findViewById<com.novera.app.util.MusicArt>(R.id.detailArt)
            art.variant = track.id.hashCode() % 4
            com.novera.app.util.MusicCover.bind(art, track)
            v.findViewById<TextView>(R.id.detailTitle).text = track.title
            v.findViewById<TextView>(R.id.detailArtist).text =
                MusicMockData.artist(track.artistId)?.name ?: activity.getString(R.string.music_unknown_artist)
            val rows = v.findViewById<LinearLayout>(R.id.detailRows)
            fun kv(k: String, vv: String) {
                rows.addView(TextView(activity).apply {
                    text = k; textSize = 11f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(activity.getColor(R.color.text_tertiary))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = 10.dp(activity)
                })
                rows.addView(TextView(activity).apply {
                    text = vv; textSize = 13.5f; setTextColor(activity.getColor(R.color.text_secondary))
                })
            }
            kv(activity.getString(R.string.music_sort_album), MusicMockData.album(track.albumId)?.name
                ?: activity.getString(R.string.music_no_album))
            kv(activity.getString(R.string.music_title_folders), MusicMockData.folder(track.folderId)?.path ?: "")
            kv(activity.getString(R.string.music_sort_duration), MusicLogic.durationLabel(track.durationSec))
            kv(activity.getString(R.string.music_section_presets), track.tag)
            kv(activity.getString(R.string.music_set_scan_info),
                if (track.missingMeta) activity.getString(R.string.music_meta_state_missing)
                else activity.getString(R.string.music_meta_state_ok))
        }
    }

    // ---------- Permission explanation ----------
    fun permissionSheet(activity: Activity, onAllow: () -> Unit, onLater: () -> Unit) {
        show(activity, R.layout.sheet_music_permission) { v, sheet ->
            v.findViewById<Button>(R.id.btnPermAllow).setOnClickListener { sheet.dismiss(); onAllow() }
            v.findViewById<Button>(R.id.btnPermLater).setOnClickListener { sheet.dismiss(); onLater() }
        }
    }

    // ---------- Efek Audio (r1.7): kecepatan, nada, mode suara, kunci hubungkan ----------
    fun audioFxSheet(activity: Activity) {
        show(activity, R.layout.sheet_music_fx) { v, _ ->
            val speedVal = v.findViewById<TextView>(R.id.fxSpeedVal)
            val pitchVal = v.findViewById<TextView>(R.id.fxPitchVal)
            val sbSpeed = v.findViewById<SeekBar>(R.id.fxSpeedSeek)
            val sbPitch = v.findViewById<SeekBar>(R.id.fxPitchSeek)
            val link = v.findViewById<SwitchCompat>(R.id.fxLink)
            fun speedText(f: Float): String = String.format(java.util.Locale.US, "%.2fx", f)
            fun semiText(s: Int): String =
                (if (s > 0) "+" else "") + s + " " + activity.getString(R.string.music_fx_unit_semi)
            sbSpeed.max = 150
            sbSpeed.progress = ((MusicPlayer.speed * 100f).toInt() - 50).coerceIn(0, 150)
            speedVal.text = speedText(MusicPlayer.speed)
            sbPitch.max = 12
            sbPitch.progress = MusicPlayer.pitchSemi + 6
            pitchVal.text = semiText(MusicPlayer.pitchSemi)
            link.isChecked = MusicPlayer.linkFx
            sbSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val spd = (p + 50) / 100f
                    if (MusicPlayer.linkFx) {
                        val semi = Math.round((spd - 1f) * 6f).toInt().coerceIn(-6, 6)
                        if (semi != MusicPlayer.pitchSemi) {
                            MusicPlayer.setPitchSemi(semi)
                            sbPitch.progress = semi + 6
                            pitchVal.text = semiText(semi)
                        }
                    }
                    MusicPlayer.setSpeed(spd)
                    speedVal.text = speedText(spd)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            sbPitch.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val semi = p - 6
                    if (MusicPlayer.linkFx) {
                        val spd = (1f + semi / 6f).coerceIn(0.5f, 2f)
                        if (Math.abs(spd - MusicPlayer.speed) > 0.004f) {
                            MusicPlayer.setSpeed(spd)
                            sbSpeed.progress = ((spd * 100f).toInt() - 50).coerceIn(0, 150)
                            speedVal.text = speedText(spd)
                        }
                    }
                    MusicPlayer.setPitchSemi(semi)
                    pitchVal.text = semiText(semi)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            link.setOnCheckedChangeListener { _, checked -> MusicPlayer.linkFx = checked }
            // chip mode suara (Equalizer nyata untuk lagu perangkat)
            val chips = v.findViewById<LinearLayout>(R.id.fxModeChips)
            val modes = listOf(
                R.string.music_fx_mode_flat, R.string.music_fx_mode_vocal,
                R.string.music_fx_mode_bass, R.string.music_fx_mode_treble)
            fun paintChips() {
                for (j in 0 until chips.childCount) {
                    val c = chips.getChildAt(j) as TextView
                    c.setTextColor(activity.getColor(
                        if (j == MusicPlayer.soundMode) R.color.gold_text else R.color.text_secondary))
                }
            }
            modes.forEachIndexed { i, res ->
                val t = TextView(activity)
                t.text = activity.getString(res)
                t.setPadding(13.dp(activity), 6.dp(activity), 13.dp(activity), 6.dp(activity))
                t.gravity = Gravity.CENTER; t.textSize = 13f
                t.setTypeface(t.typeface, Typeface.BOLD)
                t.setBackgroundResource(R.drawable.bg_chip)
                t.setOnClickListener { MusicPlayer.setSoundMode(i); paintChips() }
                chips.addView(t, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, (34).dp(activity)).apply {
                    rightMargin = 8.dp(activity)
                })
            }
            paintChips()
        }
    }

    // ================= v0.9.11: menu titik tiga Now Playing (banyak aksi) =================

    /** Kartu grup menu (bg_sheet_group) — pola grup terpisah seperti referensi Proposal 2. */
    private fun menuGroup(activity: Activity): LinearLayout =
        LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet_group)
            setPadding(4.dp(activity), 4.dp(activity), 4.dp(activity), 4.dp(activity))
        }

    /**
     * Baris menu: ikon emas + label + chevron. Dinonaktifkan = redup (tanpa label "Segera"
     * otomatis — pemanggil yang menentukan labelnya, alasan bisa via [disabledMsg]).
     */
    private fun menuRow(
        activity: Activity, icon: Int, label: String,
        chevron: Boolean = true, enabled: Boolean = true,
        disabledMsg: String? = null, onClick: (() -> Unit)? = null
    ): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 50.dp(activity)
            setPadding(14.dp(activity), 4.dp(activity), 14.dp(activity), 4.dp(activity))
        }
        row.addView(ImageView(activity).apply {
            setImageResource(icon)
            setColorFilter(activity.getColor(R.color.gold_text))
            if (!enabled) alpha = 0.4f
        }, LinearLayout.LayoutParams(22.dp(activity), 22.dp(activity)))
        row.addView(TextView(activity).apply {
            text = label
            textSize = 15f
            setTextColor(activity.getColor(R.color.text_primary))
            if (!enabled) alpha = 0.5f
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = 14.dp(activity)
        })
        if (chevron) row.addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_chevron_right)
            setColorFilter(activity.getColor(R.color.text_tertiary))
            if (!enabled) alpha = 0.4f
        }, LinearLayout.LayoutParams(16.dp(activity), 16.dp(activity)))
        row.setOnClickListener {
            if (enabled) onClick?.invoke()
            else disabledMsg?.let { m -> com.novera.app.util.Ext.demoToast(activity, m) }
        }
        return row
    }

    /**
     * Menu titik tiga Now Playing v0.9.11 — 12 aksi dalam 3 grup kartu (referensi
     * Proposal 2): aksi lagu (unduh/album/artis/detail/bagikan), pemutaran (timer,
     * equalizer, kecepatan & nada, bar dinamis, volume), navigasi (lirik/antrean/
     * pemutar eksternal/pengaturan). Semua fitur tombol lama tetap ada di sini.
     */
    fun playerMenuSheet(activity: Activity) {
        val c = MusicPlayer.current
        val sheet = BottomSheetDialog(activity)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(0.dp(activity), 10.dp(activity), 0.dp(activity), 24.dp(activity))
        }
        val grab = View(activity)
        grab.setBackgroundResource(R.drawable.bg_nav_pill)
        box.addView(grab, LinearLayout.LayoutParams(40.dp(activity), 4.dp(activity)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        box.addView(TextView(activity).apply {
            text = activity.getString(R.string.music_np_menu_title)
            textSize = 16f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(activity.getColor(R.color.text_primary))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = 10.dp(activity); leftMargin = 20.dp(activity)
        })
        box.addView(TextView(activity).apply {
            text = c?.title ?: activity.getString(R.string.music_write_none)
            textSize = 11.5f; setTextColor(activity.getColor(R.color.text_tertiary))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = 2.dp(activity); leftMargin = 20.dp(activity)
        })

        fun group(rows: List<View>) {
            val g = menuGroup(activity)
            rows.forEach { g.addView(it) }
            box.addView(g, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 12.dp(activity); leftMargin = 12.dp(activity); rightMargin = 12.dp(activity) })
        }
        fun row(icon: Int, labelRes: Int, enabled: Boolean = true, disabledMsg: String? = null,
                chevron: Boolean = true, action: (() -> Unit)? = null): LinearLayout =
            menuRow(activity, icon, activity.getString(labelRes), chevron, enabled, disabledMsg) {
                sheet.dismiss(); action?.invoke()
            }
        fun rowText(icon: Int, label: String, chevron: Boolean = true, disabledMsg: String? = null,
                    action: (() -> Unit)? = null): LinearLayout =
            menuRow(activity, icon, label, chevron, true, disabledMsg) {
                sheet.dismiss(); action?.invoke()
            }

        // ---- grup 1: aksi lagu ----
        val g1 = ArrayList<View>()
        if (c?.streamUrl != null) {
            val cur = c!!
            g1.add(row(R.drawable.ic_download, R.string.music_menu_download, action = {
                downloadSheet(activity, cur)
            }))
        }
        g1.add(row(R.drawable.music_album, R.string.music_act_open_album,
            enabled = c?.albumId != null && c?.netAlbum == null, action = {
                c?.albumId?.let { a -> Ext.go(activity, MusicAlbumDetailActivity::class.java, "aid" to a) }
            }))
        g1.add(row(R.drawable.music_artist, R.string.music_act_open_artist,
            enabled = c != null && c.netArtist == null, action = {
                c?.let { Ext.go(activity, MusicArtistDetailActivity::class.java, "arid" to it.artistId) }
            }))
        g1.add(row(R.drawable.ic_info, R.string.music_act_details,
            enabled = c != null, action = { c?.let { trackDetails(activity, it) } }))
        g1.add(row(R.drawable.ic_send, R.string.music_menu_share_track,
            enabled = c != null, action = { c?.let { shareTrack(activity, it) } }))
        g1.add(row(R.drawable.ic_file_text, R.string.music_menu_share_lyrics,
            enabled = c != null, action = { c?.let { shareLyrics(activity, it) } }))
        group(g1)

        // ---- grup 2: pemutaran & suara ----
        val dynOn = com.novera.app.data.MusicMockData.prefDynamicBar
        val volOn = activity.getSharedPreferences("music_ui", Activity.MODE_PRIVATE)
            .getBoolean("np_volume_row", true)
        group(listOf(
            row(R.drawable.music_timer, R.string.music_sleep_title, action = { sleepTimerSheet(activity) }),
            row(R.drawable.music_settings_note, R.string.music_menu_equalizer, action = { audioFxSheet(activity) }),
            row(R.drawable.ic_zap, R.string.music_menu_speed, action = { audioFxSheet(activity) }),
            rowText(R.drawable.music_note,
                activity.getString(R.string.music_np_btn_dynbar) + ": " + if (dynOn) "ON" else "OFF",
                action = {
                    com.novera.app.data.MusicMockData.prefDynamicBar = !dynOn
                    Ext.demoToast(activity, activity.getString(R.string.music_np_btn_dynbar) + ": " +
                        if (!dynOn) "ON" else "OFF")
                    com.novera.app.util.MusicPlayer.refreshUi()
                }),
            rowText(R.drawable.ic_eye_off,
                activity.getString(if (volOn) R.string.music_menu_hide_volume else R.string.music_menu_show_volume),
                action = {
                    activity.getSharedPreferences("music_ui", Activity.MODE_PRIVATE).edit()
                        .putBoolean("np_volume_row", !volOn).apply()
                    com.novera.app.util.MusicPlayer.refreshUi()  // bar volume langsung menyesuaikan
                })
        ))

        // ---- grup 3: navigasi & lainnya ----
        group(listOf(
            row(R.drawable.music_note, R.string.music_np_btn_lyrics,
                enabled = c != null, action = { Ext.go(activity, MusicLyricsActivity::class.java) }),
            row(R.drawable.music_queue, R.string.music_title_queue, action = {
                Ext.go(activity, MusicQueueActivity::class.java)
            }),
            row(R.drawable.ic_external, R.string.music_menu_external,
                enabled = c?.contentUri != null,
                disabledMsg = activity.getString(R.string.music_menu_external_none),
                action = { openExternal(activity) }),
            row(R.drawable.ic_settings, R.string.music_act_settings, action = {
                Ext.go(activity, MusicSettingsActivity::class.java)
            })
        ))

        sheet.setContentView(box)
        com.novera.app.util.MotionFx.install(box) // v0.9.12: jelly pada isi sheet
        sheet.show()
    }

    /** Bagikan lagu: berkas audio lokal (contentUri) atau teks "sedang memutar" untuk lagu internet. */
    private fun shareTrack(activity: Activity, t: com.novera.app.data.MusicTrack) {
        val artist = t.netArtist
            ?: MusicMockData.artist(t.artistId)?.name
            ?: activity.getString(R.string.music_unknown_artist)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND)
        if (t.contentUri != null) {
            send.type = "audio/*"
            send.putExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri.parse(t.contentUri))
            send.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            send.type = "text/plain"
            send.putExtra(android.content.Intent.EXTRA_TEXT,
                activity.getString(R.string.music_share_track_text, t.title, artist))
        }
        activity.startActivity(android.content.Intent.createChooser(
            send, activity.getString(R.string.music_share_chooser)))
    }

    /** Bagikan lirik (teks polos, tanpa stempel waktu) — jujur bila lirik tidak ada. */
    private fun shareLyrics(activity: Activity, t: com.novera.app.data.MusicTrack) {
        com.novera.app.util.MusicLyrics.load(t) { doc ->
            val body = doc?.lines?.joinToString("\n") { it.text.trim() }?.trim() ?: ""
            if (body.isEmpty()) {
                Ext.demoToast(activity, activity.getString(R.string.music_share_no_lyrics))
            } else {
                val artist = t.netArtist
                    ?: MusicMockData.artist(t.artistId)?.name
                    ?: activity.getString(R.string.music_unknown_artist)
                val text = activity.getString(R.string.music_share_lyrics_header, t.title, artist) + "\n\n" + body
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, text)
                }
                activity.startActivity(android.content.Intent.createChooser(
                    send, activity.getString(R.string.music_share_chooser)))
            }
        }
    }

    /** Buka lagu lokal di pemutar lain (ACTION_VIEW content://audio). */
    private fun openExternal(activity: Activity) {
        val c = MusicPlayer.current ?: return
        val uri = c.contentUri ?: return
        try {
            activity.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(android.net.Uri.parse(uri), "audio/*")
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (e: Exception) {
            Ext.demoToast(activity, activity.getString(R.string.music_menu_external_none))
        }
    }

    // ================= v0.9.11: sheet "Download Dari" (referensi Proposal 3) =================

    /**
     * Sheet unduhan yang MUNCUL DARI BAWAH (BottomSheetDialog animasi bawaan):
     * header lagu → chip "Download Dari" (sumber terinstal; sumber pratinjau redup)
     * → "Pilih Kualitas" per sumber → unduh nyata via MusicNet.downloadFromSource.
     */
    fun downloadSheet(activity: Activity, track: com.novera.app.data.MusicTrack) {
        val sheet = BottomSheetDialog(activity)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(0.dp(activity), 12.dp(activity), 0.dp(activity), 24.dp(activity))
        }
        val grab = View(activity)
        grab.setBackgroundResource(R.drawable.bg_nav_pill)
        box.addView(grab, LinearLayout.LayoutParams(40.dp(activity), 4.dp(activity)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })

        // header lagu
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20.dp(activity), 10.dp(activity), 20.dp(activity), 0.dp(activity))
        }
        val art = ImageView(activity).apply { setBackgroundResource(R.drawable.bg_card_soft) }
        head.addView(art, LinearLayout.LayoutParams(52.dp(activity), 52.dp(activity)))
        com.novera.app.util.MusicNet.art(track, art)
        val headCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        headCol.addView(TextView(activity).apply {
            text = track.title; textSize = 15.5f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(activity.getColor(R.color.text_primary))
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        headCol.addView(TextView(activity).apply {
            text = track.netArtist
                ?: MusicMockData.artist(track.artistId)?.name
                ?: activity.getString(R.string.music_unknown_artist)
            textSize = 12f; setTextColor(activity.getColor(R.color.text_tertiary))
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = 2.dp(activity)
        })
        head.addView(headCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = 14.dp(activity)
        })
        box.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        fun label(res: Int, topDp: Int): TextView = TextView(activity).apply {
            text = activity.getString(res); textSize = 14f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(activity.getColor(R.color.text_primary))
        }
        box.addView(label(R.string.music_dl_title, 0), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 18.dp(activity); leftMargin = 20.dp(activity) })

        val chipsWrap = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        box.addView(chipsWrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = 16.dp(activity); rightMargin = 16.dp(activity); topMargin = 10.dp(activity) })

        box.addView(label(R.string.music_dl_quality, 0), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 16.dp(activity); leftMargin = 20.dp(activity) })

        val qualWrap = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        box.addView(qualWrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = 16.dp(activity); rightMargin = 16.dp(activity); topMargin = 8.dp(activity) })

        box.addView(TextView(activity).apply {
            text = activity.getString(R.string.music_dl_note); textSize = 10.5f
            setTextColor(activity.getColor(R.color.text_tertiary))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = 14.dp(activity); leftMargin = 20.dp(activity); rightMargin = 20.dp(activity)
        })

        val sources = MusicRepo.downloadSources(activity)
        val previews = MusicRepo.previewSources(activity)
        // v0.9.27: sumber terpilih awal mengikuti asal lagu (bila lagu itu sendiri
        // datang dari sumber unduhan) — ketuk unduh di baris Commons → chip Commons.
        var selected: String? = sources.firstOrNull { it.id == track.netProvider }?.id
            ?: sources.firstOrNull()?.id

        fun paintQualities() {
            qualWrap.removeAllViews()
            val quals = MusicRepo.qualityOptionsFor(selected ?: "")
            if (quals.isEmpty()) {
                qualWrap.addView(TextView(activity).apply {
                    text = activity.getString(R.string.music_dl_none_installed)
                    textSize = 12f; setTextColor(activity.getColor(R.color.text_tertiary))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = 6.dp(activity); leftMargin = 4.dp(activity)
                })
                val goRepo = TextView(activity).apply {
                    text = activity.getString(R.string.music_dl_open_repo)
                    textSize = 13f; setTypeface(typeface, Typeface.BOLD)
                    setTextColor(activity.getColor(R.color.gold_text))
                    setBackgroundResource(R.drawable.bg_btn_soft)
                    setPadding(14.dp(activity), 9.dp(activity), 14.dp(activity), 9.dp(activity))
                }
                goRepo.setOnClickListener { sheet.dismiss(); Ext.go(activity, MusicRepoActivity::class.java) }
                qualWrap.addView(goRepo, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 10.dp(activity) })
                return
            }
            quals.forEach { q ->
                val qRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = 56.dp(activity)
                    setBackgroundResource(R.drawable.bg_sheet_group)
                    setPadding(12.dp(activity), 8.dp(activity), 14.dp(activity), 8.dp(activity))
                }
                val ic = ImageView(activity).apply {
                    setImageResource(R.drawable.ic_download)
                    setColorFilter(activity.getColor(R.color.gold_text))
                    setBackgroundResource(R.drawable.bg_card_soft)
                    setPadding(8.dp(activity), 8.dp(activity), 8.dp(activity), 8.dp(activity))
                }
                qRow.addView(ic, LinearLayout.LayoutParams(34.dp(activity), 34.dp(activity)))
                val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                col.addView(TextView(activity).apply {
                    text = q.label; textSize = 14f; setTypeface(typeface, Typeface.BOLD)
                    setTextColor(activity.getColor(R.color.text_primary))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                col.addView(TextView(activity).apply {
                    text = q.sub; textSize = 11f
                    setTextColor(activity.getColor(R.color.text_tertiary))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = 1.dp(activity)
                })
                qRow.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    leftMargin = 12.dp(activity)
                })
                qRow.addView(ImageView(activity).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(activity.getColor(R.color.text_tertiary))
                }, LinearLayout.LayoutParams(16.dp(activity), 16.dp(activity)))
                qRow.setOnClickListener {
                    val src = selected ?: return@setOnClickListener
                    sheet.dismiss()
                    com.novera.app.util.MusicNetSources.downloadFromSource(activity, track, src, q.id) { _, msg ->
                        Ext.demoToast(activity, msg)
                    }
                }
                qualWrap.addView(qRow, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 8.dp(activity) })
            }
        }

        fun paintSources() {
            chipsWrap.removeAllViews()
            var rowLl: LinearLayout? = null
            fun chipFor(ext: MusicRepo.Ext, downloadable: Boolean) {
                if (rowLl == null || rowLl!!.childCount >= 2) {
                    rowLl = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                    chipsWrap.addView(rowLl, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = 8.dp(activity) })
                }
                val ch = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundResource(R.drawable.bg_chip)
                    setPadding(12.dp(activity), 8.dp(activity), 12.dp(activity), 8.dp(activity))
                    isSelected = downloadable && ext.id == selected
                    if (!downloadable) alpha = 0.45f
                }
                val dot = View(activity)
                val gd = android.graphics.drawable.GradientDrawable()
                gd.shape = android.graphics.drawable.GradientDrawable.OVAL
                gd.setColor(activity.getColor(if (downloadable) R.color.success else R.color.text_tertiary))
                dot.background = gd
                ch.addView(dot, LinearLayout.LayoutParams(8.dp(activity), 8.dp(activity)))
                ch.addView(TextView(activity).apply {
                    text = ext.name; textSize = 12.5f
                    setTextColor(activity.getColor(
                        if (ext.id == selected && downloadable) R.color.gold_text else R.color.text_primary))
                    setTypeface(typeface, Typeface.BOLD)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = 8.dp(activity)
                })
                ch.setOnClickListener {
                    if (downloadable) {
                        selected = ext.id
                        paintSources()
                        paintQualities()
                    } else {
                        Ext.demoToast(activity, activity.getString(R.string.music_dl_preview_only, ext.name))
                    }
                }
                rowLl!!.addView(ch, LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ).apply { rightMargin = 8.dp(activity) })
            }
            sources.forEach { chipFor(it, true) }
            previews.forEach { chipFor(it, false) }
        }

        paintSources()
        paintQualities()
        sheet.setContentView(box)
        com.novera.app.util.MotionFx.install(box) // v0.9.12: jelly pada isi sheet
        sheet.show()
    }

    private fun bindRow(v: View, rowId: Int, onClick: () -> Unit) {
        val row = if (rowId == 0) v else v.findViewById<View>(rowId)
        row.setOnClickListener { onClick() }
    }

    /** Item sheet generik (dipakai listSheet). */
    data class SheetItem(val icon: Int, val label: String, val onClick: (() -> Unit)?, val danger: Boolean = false, val enabled: Boolean = true)
}
