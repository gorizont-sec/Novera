package com.novera.app.ui.music

import com.novera.app.R
import com.novera.app.data.MusicFlags
import com.novera.app.data.MusicMockData
import com.novera.app.ui.settings.SimpleSettingsActivity
import com.novera.app.util.Ext

/**
 * R. MUSIC SETTINGS — mengikuti pola Settings Novera (SimpleSettingsActivity).
 * Semua toggle punya deskripsi; tidak ada toggle dekoratif tanpa state.
 */
class MusicSettingsActivity : SimpleSettingsActivity() {

    override val titleText get() = getString(R.string.music_title_settings)

    override fun build(content: android.widget.LinearLayout) {
        val d = MusicMockData

        label(content, getString(R.string.music_set_group_library))
        rowLink(content, getString(R.string.music_set_scan_again),
            getString(R.string.music_set_scan_last) + ": " + getString(R.string.music_set_scan_last_val)) {
            MusicFlags.scan = MusicFlags.Scan.RUNNING
            MusicSheets.scanSheet(this, onDone = { Ext.demoToast(this, getString(R.string.music_scan_done)) },
                onFail = { Ext.demoToast(this, getString(R.string.music_scan_failed_title)) })
        }
        card(content,
            getString(R.string.music_set_scan_count) to com.novera.app.util.MusicLogic.countLabel(d.tracks.size)
                .ifBlank { getString(R.string.music_empty_title) })
        rowLink(content, getString(R.string.music_set_excluded),
            if (d.excludedFolders.isEmpty()) getString(R.string.music_set_excluded_none)
            else d.excludedFolders.joinToString(", ")) { excludeSheet() }
        rowLink(content, getString(R.string.music_set_pick_folder),
            getString(R.string.music_set_pick_folder_note)) {
            Ext.demoToast(this, getString(R.string.music_set_pick_folder_note))
        }

        label(content, getString(R.string.music_set_group_playback))
        rowSwitch(content, getString(R.string.music_set_resume), getString(R.string.music_set_resume_sub), d.prefResume) {
            d.prefResume = it
        }
        rowSwitch(content, getString(R.string.music_set_autoplay), getString(R.string.music_set_autoplay_sub), d.prefAutoplay) {
            d.prefAutoplay = it
        }
        rowSwitch(content, getString(R.string.music_set_shuffle_default), "", d.prefShuffleDefault) {
            d.prefShuffleDefault = it
        }
        rowLink(content, getString(R.string.music_set_repeat), repeatLabel(d.prefRepeatIdx)) {
            d.prefRepeatIdx = (d.prefRepeatIdx + 1) % 3
            Ext.demoToast(this, repeatLabel(d.prefRepeatIdx))
        }
        rowSwitch(content, getString(R.string.music_set_remember_queue), "", d.prefRememberQueue) {
            d.prefRememberQueue = it
        }
        rowSwitch(content, getString(R.string.music_set_stop_exit), getString(R.string.music_set_stop_exit_sub), d.prefStopOnExit) {
            d.prefStopOnExit = it
        }

        label(content, getString(R.string.music_set_group_background))
        rowSwitch(content, getString(R.string.music_set_background), getString(R.string.music_set_background_sub), true) { }
        rowSwitch(content, getString(R.string.music_set_notif), getString(R.string.music_set_notif_sub), d.prefMediaNotification) {
            d.prefMediaNotification = it
        }
        rowSwitch(content, getString(R.string.music_set_lock), getString(R.string.music_set_lock_sub), d.prefLockScreen) {
            d.prefLockScreen = it
        }
        rowSwitch(content, getString(R.string.music_set_headset), getString(R.string.music_set_headset_sub), d.prefHeadset) {
            d.prefHeadset = it
        }

        label(content, getString(R.string.music_set_group_writing))
        rowLink(content, getString(R.string.music_set_default_pl),
            d.defaultWritingPlaylistId?.let { MusicMockData.playlist(it)?.name }
                ?: getString(R.string.music_write_none)) {
            Ext.go(this, MusicPickerActivity::class.java, "mode" to MusicPickerActivity.MODE_WRITING_PLAYLIST)
        }
        rowSwitch(content, getString(R.string.music_set_restore_track), "", d.prefRestoreWriting) {
            d.prefRestoreWriting = it
        }
        card(content, getString(R.string.music_set_session_duration) to
            getString(R.string.music_write_minutes_fmt, d.prefWritingSessionMin))
        rowSwitch(content, getString(R.string.music_set_stop_on_end), "", d.prefStopMusicOnSessionEnd) {
            d.prefStopMusicOnSessionEnd = it
        }

        label(content, getString(R.string.music_set_group_storage))
        rowLink(content, getString(R.string.music_set_perm_status), permLabel()) {
            Ext.go(this, MusicPermissionActivity::class.java)
        }
        rowLink(content, getString(R.string.music_set_perm_manage), getString(R.string.music_set_perm_manage_note)) {
            Ext.demoToast(this, getString(R.string.music_set_perm_manage_note))
        }
        noteBox(content, getString(R.string.music_set_privacy_note))

        label(content, getString(R.string.music_set_group_player))
        rowSwitch(content, getString(R.string.music_set_dynbar), getString(R.string.music_set_dynbar_note),
            com.novera.app.data.MusicMockData.prefDynamicBar) {
            com.novera.app.data.MusicMockData.prefDynamicBar = it
        }

        label(content, getString(R.string.music_set_group_demo))
        rowSwitch(content, getString(R.string.music_set_demo_failscan), "", MusicFlags.demoFailScan) {
            MusicFlags.demoFailScan = it
        }
        rowSwitch(content, getString(R.string.music_set_demo_error), "", MusicFlags.demoPlaybackError) {
            MusicFlags.demoPlaybackError = it
        }
        rowSwitch(content, getString(R.string.music_set_demo_unsupported), "", MusicFlags.demoUnsupported) {
            MusicFlags.demoUnsupported = it
        }
        rowSwitch(content, getString(R.string.music_set_demo_denied), "", MusicFlags.permission == MusicFlags.Permission.DENIED) {
            MusicFlags.permission = if (it) MusicFlags.Permission.DENIED else MusicFlags.Permission.GRANTED
        }
        rowLink(content, getString(R.string.music_act_scan_again), getString(R.string.music_set_demo_reset_hint)) {
            MusicFlags.demoFailScan = false
            MusicFlags.demoPlaybackError = false
            MusicFlags.demoUnsupported = false
            MusicFlags.permission = MusicFlags.Permission.GRANTED
            MusicFlags.scan = MusicFlags.Scan.DONE
            Ext.demoToast(this, getString(R.string.music_act_scan_again))
        }

        label(content, getString(R.string.music_set_group_about))
        card(content,
            getString(R.string.music_set_version) to getString(R.string.music_set_version_val),
            getString(R.string.music_set_license) to getString(R.string.music_set_license_val))
    }

    private fun repeatLabel(idx: Int): String = when (idx) {
        1 -> getString(R.string.music_set_repeat_all)
        2 -> getString(R.string.music_set_repeat_one)
        else -> getString(R.string.music_set_repeat_off)
    }

    private fun permLabel(): String = when (MusicFlags.permission) {
        MusicFlags.Permission.NOT_REQUESTED -> getString(R.string.music_hub_permission_note)
        MusicFlags.Permission.DENIED -> getString(R.string.music_perm_denied_title)
        MusicFlags.Permission.PERMANENT -> getString(R.string.music_perm_permanent_title)
        MusicFlags.Permission.GRANTED -> if (MusicFlags.scan == MusicFlags.Scan.DONE)
            getString(R.string.music_scan_done) else getString(R.string.music_set_perm_status)
    }

    private fun excludeSheet() {
        val items = MusicMockData.folders.map { f ->
            MusicSheets.SheetItem(R.drawable.music_folder, f.path, onClick = {
                MusicMockData.addExcludedFolder(f.path)
                Ext.demoToast(this, getString(R.string.music_set_excluded))
            })
        }
        MusicSheets.listSheet(this, getString(R.string.music_set_excluded),
            getString(R.string.music_set_pick_folder_note), items)
    }
}
