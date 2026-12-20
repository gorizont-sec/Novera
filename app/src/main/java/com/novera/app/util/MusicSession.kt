package com.novera.app.util

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.novera.app.data.MusicTrack
import com.novera.app.media.NoveraMediaService

/**
 * M6: klien `MediaController` untuk `NoveraMediaService`.
 *
 * - Koneksi dibuka sekali di `NoveraApp` dan dipakai bersama semua layar → pemutaran tidak
 *   bergantung pada Activity yang sedang terbuka (pindah layar, kunci layar, Activity ditutup).
 * - Semua call aman dipanggil sebelum koneksi siap (no-op), sehingga UI tidak pernah crash.
 * - Callback [onStateChanged]/[onEnded] memakai main thread.
 *
 * Fallback: bila controller belum tersambung (mis. proses baru dibuka), `MusicPlayer`
 * memakai engine lama sementara sampai sesi siap — dijaga di satu tempat, bukan di UI.
 */
object MusicSession {

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    @Volatile
    var connected: Boolean = false
        private set

    var onStateChanged: (() -> Unit)? = null
    var onEnded: (() -> Unit)? = null

    fun connect(context: Context) {
        if (future != null) return
        val app = context.applicationContext
        val token = SessionToken(
            app,
            ComponentName(app, NoveraMediaService::class.java)
        )
        val f = MediaController.Builder(app, token).buildAsync()
        future = f
        f.addListener({
            runCatching {
                val c = f.get()
                controller = c
                c.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) onEnded?.invoke()
                        onStateChanged?.invoke()
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        onStateChanged?.invoke()
                    }

                    override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                        onStateChanged?.invoke()
                    }
                })
                connected = true
                onStateChanged?.invoke()
            }
        }, ContextCompat.getMainExecutor(app))
    }

    /**
     * Ganti antrean dan mulai dari trek [trackId] pada posisi [positionMs].
     *
     * Indeks awal dicari lewat `mediaId`, BUKAN nomor urut: lagu tanpa sumber audio
     * dilewati saat konversi `MediaItem`, jadi nomor urut antrean bisa bergeser.
     */
    fun setQueue(tracks: List<MusicTrack>, trackId: String?, positionMs: Long = 0L) {
        val c = controller ?: return
        val items = MusicMediaItems.of(tracks)
        if (items.isEmpty()) return
        val found = if (trackId == null) -1 else items.indexOfFirst { it.mediaId == trackId }
        val start = if (found >= 0) found else 0
        c.setMediaItems(items, start, positionMs)
    }

    /**
     * Kirim perubahan antrean UI ke playlist sesi sebagai operasi SESEMPIT mungkin.
     *
     * Dipakai saat antrean berubah di tengah pemutaran (tambah lagu, putar berikutnya,
     * hapus, pindah). Dulu playlist di service tetap berisi antrean lama, sehingga
     * `mediaId` lagu aktif tidak lagi cocok dengan antrean UI dan sinkronisasi notifikasi
     * memilih indeks yang salah.
     *
     * `setMediaItems` TIDAK dipakai di sini: perintah itu menyiapkan ulang lagu aktif.
     * Operasi [QueueDiff] hanya menyisipkan/menghapus/memindah item LAIN, jadi lagu yang
     * sedang diputar terus berbunyi tanpa jeda. Pos parsial yang sudah terkirim tetap jalan.
     *
     * @return true bila playlist sesi benar-benar diubah.
     */
    fun syncQueue(tracks: List<MusicTrack>): Boolean {
        val c = controller ?: return false
        val desired = MusicMediaItems.of(tracks)
        if (desired.isEmpty()) return false
        val ids = desired.map { it.mediaId }
        // Jaring aman: jangan pernah membuang lagu yang sedang diputar.
        if (!QueueDiff.keepsActive(ids, c.currentMediaItem?.mediaId)) return false
        val ops = QueueDiff.plan(controllerIds(c), ids)
        if (ops.isEmpty()) return false
        ops.forEach { op ->
            when (op) {
                is QueueDiff.Op.Remove -> c.removeMediaItem(op.index)
                is QueueDiff.Op.Insert -> c.addMediaItem(op.index, desired[op.index])
                is QueueDiff.Op.Move -> c.moveMediaItem(op.from, op.to)
            }
        }
        return true
    }

    /** Daftar `mediaId` di playlist sesi (urutan = urutan antrean ExoPlayer). */
    fun playlistIds(): List<String> = controller?.let { controllerIds(it) } ?: emptyList()

    /** `mediaId` playlist yang sedang dipegang controller, urut sesuai antrean sesi. */
    private fun controllerIds(c: MediaController): List<String> =
        (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId.orEmpty() }

    /** `mediaId` lagu yang sedang aktif di ExoPlayer (null = belum ada). */
    fun currentMediaId(): String? = controller?.currentMediaItem?.mediaId

    /** Niat memutar menurut sesi; tetap true selama buffering setelah transisi lagu. */
    fun playWhenReady(): Boolean = controller?.playWhenReady == true

    fun play() { controller?.play() }

    fun pause() { controller?.pause() }

    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs.coerceAtLeast(0L)) }

    fun positionMs(): Long = controller?.currentPosition ?: 0L

    fun durationMs(): Long = controller?.duration?.takeIf { it > 0L } ?: 0L

    fun isPlaying(): Boolean = controller?.isPlaying == true

    /** 0 = OFF, 1 = ALL, 2 = ONE — sama dengan enum `MusicPlayer.Repeat`. */
    fun setRepeatMode(mode: Int) {
        controller?.repeatMode = when (mode) {
            1 -> Player.REPEAT_MODE_ALL
            2 -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /**
     * v0.9.17: minta service pemutaran memegang sleep timer sampai [deadlineWallMs]
     * (epoch ms). Timer hidup di `NoveraMediaService`, jadi hitungan tetap jalan saat
     * aplikasi di latar dan notifikasi ikut berhenti saat waktunya habis.
     *
     * @return future hasil command, atau null bila sesi belum tersambung.
     */
    fun sendSleepTimer(deadlineWallMs: Long, stopSession: Boolean): ListenableFuture<SessionResult>? {
        val c = controller ?: return null
        val args = Bundle().apply {
            putString(SleepTimerStore.ARG_COMMAND, SleepTimerStore.CMD_SCHEDULE)
            putLong(SleepTimerStore.ARG_DEADLINE, deadlineWallMs)
            putBoolean(SleepTimerStore.ARG_STOP_SESSION, stopSession)
        }
        return runCatching {
            c.sendCustomCommand(SessionCommand(SleepTimerStore.CMD_TIMER, Bundle.EMPTY), args)
        }.getOrNull()
    }

    /** Batalkan sleep timer di service (session command). */
    fun cancelSleepTimer() {
        val c = controller ?: return
        val args = Bundle().apply { putString(SleepTimerStore.ARG_COMMAND, SleepTimerStore.CMD_CANCEL) }
        runCatching {
            c.sendCustomCommand(SessionCommand(SleepTimerStore.CMD_TIMER, Bundle.EMPTY), args)
        }
    }

    fun setPlaybackParams(speed: Float, pitchSemitone: Int) {
        val pitch = Math.pow(2.0, pitchSemitone / 12.0).toFloat()
        controller?.setPlaybackParameters(PlaybackParameters(speed, pitch))
    }

    fun release() {
        future?.let { f -> runCatching { MediaController.releaseFuture(f) } }
        future = null
        controller = null
        connected = false
    }
}
