package com.novera.app.media

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.novera.app.R
import com.novera.app.ui.music.MusicNowPlayingActivity
import com.novera.app.util.SleepTimerStore

/**
 * M6: satu engine pemutaran untuk seluruh aplikasi.
 *
 * - `ExoPlayer` memegang audio + antrean; `MediaSession` memberi kontrol ke notifikasi,
 *   lock screen, headset/Bluetooth, dan `MediaController` di UI.
 * - Audio focus ditangani ExoPlayer (`setAudioAttributes(..., handleAudioFocus = true)`);
 *   kabel tercabut dijeda otomatis (`setHandleAudioBecomingNoisy`).
 * - Service ini `exported="false"`: hanya aplikasi ini yang boleh mengontrol sesi.
 * - Sesinya berhenti bersih saat tugas dihapus dan tidak sedang memutar.
 *
 * v0.9.17: **sleep timer tinggal di sini**, bukan di layar. UI mengirim custom command
 * Media3 berisi batas akhir (waktu dinding); service menjadwalkan sendiri dan menjeda
 * pemutar saat waktunya habis. Karena ExoPlayer memegang wake lock selama memutar,
 * timer tetap tepat saat layar mati / aplikasi di latar, dan notifikasi ikut berhenti
 * (state pemutar menjadi dijeda). Batas akhir juga dipulihkan dari prefs saat service
 * dibuat ulang, jadi timer tidak hilang bila proses pernah dihentikan sistem.
 */
class NoveraMediaService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var session: MediaSession? = null

    private companion object {
        /** Kanal notifikasi pemutar (nama "Novera Music", deskripsi di strings). */
        const val NOTIFICATION_CHANNEL_ID = "novera_music_playback"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var timerTask: Runnable? = null

    // AcceptedResultBuilder masih ditandai UnstableApi di Media3 1.4.1.
    @androidx.annotation.OptIn(UnstableApi::class)
    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            // Tanpa ini controller tidak boleh mengirim command sleep timer.
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(SessionCommand(SleepTimerStore.CMD_TIMER, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == SleepTimerStore.CMD_TIMER) {
                when (args.getString(SleepTimerStore.ARG_COMMAND)) {
                    SleepTimerStore.CMD_SCHEDULE ->
                        armTimer(args.getLong(SleepTimerStore.ARG_DEADLINE, 0L))
                    SleepTimerStore.CMD_CANCEL -> armTimer(0L)
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    // AcceptedResultBuilder masih ditandai UnstableApi di Media3 1.4.1; DefaultMediaNotificationProvider juga.
    @androidx.annotation.OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val exo = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        player = exo

        // v0.9.37: notifikasi pemutar memakai identitas Novera Music (monogram N + nada)
        // dan nama kanal sendiri, bukan ikon bawaan Media3. Artwork lagu tetap dipakai sebagai ikon besar.
        val notificationProvider = androidx.media3.session.DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(NOTIFICATION_CHANNEL_ID)
            .setChannelName(R.string.music_notif_channel)
            .build()
        notificationProvider.setSmallIcon(R.drawable.ic_stat_novera_music)
        setMediaNotificationProvider(notificationProvider)

        val openUi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MusicNowPlayingActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        session = MediaSession.Builder(this, exo)
            .setSessionActivity(openUi)
            .setCallback(sessionCallback)
            .build()

        // Timer yang masih berjalan dari sesi/proses sebelumnya langsung dipasang lagi.
        armTimer(SleepTimerStore.deadline(this))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Tugas dihapus + tidak memutar: hentikan service supaya tidak menahan sumber daya. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    /**
     * Pasang satu timer untuk batas akhir [deadlineWallMs] (0 = batal).
     * Jadwal lama selalu dibuang dulu, jadi menambah menit atau membatalkan aman.
     */
    private fun armTimer(deadlineWallMs: Long) {
        timerTask?.let { handler.removeCallbacks(it) }
        timerTask = null
        if (deadlineWallMs <= 0L) return
        val delay = (deadlineWallMs - System.currentTimeMillis()).coerceAtLeast(1L)
        val task = Runnable { fireSleepTimer() }
        timerTask = task
        handler.postDelayed(task, delay)
    }

    /**
     * Waktu habis: jeda pemutar (audio + notifikasi berhenti memutar), lalu beri tahu
     * aplikasi supaya UI/mode tulisan mengikuti. Timer dibersihkan agar tidak terulang.
     */
    private fun fireSleepTimer() {
        timerTask = null
        val stopSession = SleepTimerStore.stopAndEnd(this)
        try {
            player?.pause()
        } catch (t: Exception) {
            // Pemutar sudah dilepas: tidak ada yang perlu dijeda.
        }
        SleepTimerStore.clear(this)
        sendBroadcast(
            Intent(SleepTimerStore.ACTION_TIMER_ENDED)
                .setPackage(packageName)
                .putExtra(SleepTimerStore.EXTRA_STOP_SESSION, stopSession)
        )
    }

    override fun onDestroy() {
        timerTask?.let { handler.removeCallbacks(it) }
        timerTask = null
        session?.let { s ->
            s.player.release()
            s.release()
        }
        session = null
        player = null
        super.onDestroy()
    }
}
