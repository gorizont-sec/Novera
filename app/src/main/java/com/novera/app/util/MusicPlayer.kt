package com.novera.app.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.data.MusicTrack

/**
 * STATE playback Music — r1.5: AUDIO ENGINE NYATA.
 *
 * - Track ber-path (hasil pemindaian MediaStore) dimainkan MediaPlayer sungguhan:
 *   audio focus (telepon/navigasi otomatis menjeda), seek nyata, lanjut otomatis
 *   ke lagu berikutnya (OnCompletion), error jujur (toast + status).
 * - Track demo (konten "Muat Data Demo", tanpa path) tetap memakai ticker simulasi
 *   agar peninjau tanpa file audio tetap bisa mengeksplorasi UI.
 * - KONTRAK INTEGRASI CLAUDE tetap berlaku: API mirip controller
 *   (play/toggle/next/prev/seekTo/jumpTo/queue) — migrasi Media3 MediaSessionService nanti minim.
 * - Sleep timer & Writing Session punya ticker INDEPENDEN (jalan tanpa musik).
 * - Listener pendek: layar memanggil addListener di onResume dan removeListener di onPause
 *   (tidak memegang Activity yang sudah hancur — pelajaran handoff §11.8).
 */
object MusicPlayer {

    enum class Repeat { OFF, ALL, ONE }

    private val handler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private var ticker: Runnable? = null

    // ---------- engine nyata (r1.5) ----------
    private var engine: MediaPlayer? = null
    private var engineReady = false
    private var appContext: Context? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var focusHeld = false

    // ---------- efek audio (r1.7) ----------
    /** Kecepatan 0.5x..2.0x — nyata untuk lagu perangkat (PlaybackParams.setSpeed). */
    var speed: Float = 1f
        private set
    /** Nada dalam semitone −6..+6 — nyata untuk lagu perangkat (PlaybackParams.setPitch). */
    var pitchSemi: Int = 0
        private set
    /** Mode suara: 0 Datar, 1 Vokal, 2 Bass, 3 Treble (Equalizer nyata). */
    var soundMode: Int = 0
        private set
    /** Kunci hubungkan: menggeser kecepatan ikut menggeser nada (dan sebaliknya). */
    var linkFx: Boolean = false
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    // anchor posisi simulasi (track demo tanpa file): presisi ms berbasis waktu nyata
    private var anchorReal = 0L
    private var anchorPosMs = 0L

    /** Pesan error playback nyata terakhir (null = tidak ada). */
    var lastError: String? = null
        private set

    var queue: List<MusicTrack> = emptyList()
    var index: Int = -1
        private set
    var playing: Boolean = false
        private set
    var positionSec: Int = 0
        private set

    // ---------- shuffle (M3): Fisher-Yates + riwayat ----------
    /** Sumber acak dapat diganti pada unit test agar deterministik. */
    var random: Random = Random.Default

    private var shuffleOn = false
    /** Permutasi indeks antrean (Fisher-Yates) untuk mode shuffle. */
    private var order: List<Int> = emptyList()
    private var orderPos = -1
    /** Riwayat indeks yang sudah diputar (untuk Previous yang konsisten). */
    private val history = ArrayDeque<Int>()

    var shuffle: Boolean
        get() = shuffleOn
        set(value) {
            if (shuffleOn == value) return
            shuffleOn = value
            MusicPrefs.setShuffleDefault(value)
            rebuildShuffleOrder()
            broadcast()
        }

    var repeat: Repeat = Repeat.OFF
        set(value) {
            field = value
            MusicPrefs.setRepeatMode(value.ordinal)
            // Antrean ExoPlayer memutar sendiri: mode ulang harus ikut sesi, bukan hanya UI.
            if (MusicSession.connected) MusicSession.setRepeatMode(value.ordinal)
        }

    val current: MusicTrack? get() = queue.getOrNull(index)
    val hasTrack: Boolean get() = current != null

    /** Posisi presisi (ms): engine nyata = currentPosition; demo = simulasi berbasis anchor. */
    fun positionMs(): Long {
        val c = current ?: return 0L
        if (realTrack(c)) {
            if (MusicSession.connected) return MusicSession.positionMs().coerceAtLeast(0L)
            engine?.let { p -> try { return p.currentPosition.toLong() } catch (t: Exception) {} }
            return positionSec * 1000L
        }
        val add = if (playing) ((SystemClock.elapsedRealtime() - anchorReal) * speed).toLong() else 0L
        return (anchorPosMs + add).coerceIn(0L, c.durationSec * 1000L)
    }

    /** Ikat konteks aplikasi (dipanggil NoveraApp.onCreate) — untuk toast error jujur. */
    fun bindContext(ctx: Context) {
        appContext = ctx.applicationContext
        audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // M6: sambungkan MediaController ke NoveraMediaService (engine utama).
        MusicSession.connect(ctx)
        MusicSession.onEnded = { handler.post { onSessionEnded() } }
        MusicSession.onStateChanged = { handler.post { syncFromSession() } }
        // v0.9.17: sleep timer dijalankan service pemutaran. Aplikasi hanya menerima
        // kabar "waktu habis" untuk memperbarui UI dan mode tulisan.
        if (!sleepReceiverRegistered) {
            ContextCompat.registerReceiver(
                appContext!!,
                sleepReceiver,
                IntentFilter(SleepTimerStore.ACTION_TIMER_ENDED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            sleepReceiverRegistered = true
        }
        SleepTimer.restore(appContext!!)
        // M3: preferensi persisten menjadi nilai awal pemutar.
        shuffleOn = MusicPrefs.shuffleDefault
        repeat = when (MusicPrefs.repeatMode) {
            1 -> Repeat.ALL
            2 -> Repeat.ONE
            else -> Repeat.OFF
        }
        speed = 1f
    }

    /** Track nyata = punya Content URI, path file lokal, ATAU URL streaming internet. */
    private fun realTrack(t: MusicTrack?) = t != null &&
        (!t.contentUri.isNullOrBlank() || !t.path.isNullOrBlank() || !t.streamUrl.isNullOrBlank())

    // ---------- listener ----------
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun broadcast() { listeners.forEach { it() } }

    /** v0.9.11: minta semua layar me-render ulang (menu sheet menyembunyikan bar volume). */
    fun refreshUi() = broadcast()

    // ---------- kontrol ----------
    fun play(track: MusicTrack, newQueue: List<MusicTrack>) {
        if (track.unsupported) { playing = false; broadcast(); return }
        queue = newQueue
        val i = newQueue.indexOfFirst { it.id == track.id }
        index = if (i >= 0) i else 0
        history.clear()
        rebuildShuffleOrder()
        positionSec = 0
        resetAnchor(0L)
        playing = true
        lastError = null
        engineStart()
        rememberRecent(track)
        startTicker()
        broadcast()
    }

    fun toggle() {
        val c = current ?: return
        if (playing) resetAnchor(positionMs())   // bekukan posisi simulasi saat menjeda
        playing = !playing
        if (realTrack(c)) {
            if (MusicSession.connected) {
                if (playing) MusicSession.play() else MusicSession.pause()
            } else if (playing) { requestFocus(); tryStart() }
            else { engine?.let { p -> try { p.pause() } catch (t: Exception) {} } }
        }
        if (playing) { resetAnchor(anchorPosMs); startTicker() } else stopTicker()
        broadcast()
    }

    /** Skip manual SELALU berpindah: antrean <=1 diisi dari perpustakaan, ujung antrean berputar. */
    fun next() { ensureSkipQueue(); step(+1, manual = true) }
    fun prev() {
        if (positionSec > 5) { seekTo(0); return }
        ensureSkipQueue(); step(-1, manual = true)
    }

    private fun ensureSkipQueue() {
        if (queue.size > 1) return
        val lib = MusicMockData.tracks
        if (lib.isEmpty()) return
        val curId = current?.id
        val merged = ArrayList<MusicTrack>(lib.size + 1)
        if (curId != null) current?.let { merged.add(it) }
        merged.addAll(lib)
        queue = merged
        index = merged.indexOfFirst { it.id == curId }.coerceAtLeast(0)
    }

    fun seekTo(sec: Int) {
        val c = current ?: return
        positionSec = sec.coerceIn(0, c.durationSec)
        resetAnchor(positionSec * 1000L)
        if (realTrack(c)) {
            if (MusicSession.connected) MusicSession.seekTo(positionSec * 1000L)
            else engine?.let { p -> try { p.seekTo(positionSec * 1000) } catch (t: Exception) {} }
        }
        broadcast()
    }

    /** Loncat ke track di antrean (dari Queue "Putar sekarang"). */
    fun jumpTo(trackId: String) {
        val i = queue.indexOfFirst { it.id == trackId }
        if (i < 0) return
        if (index >= 0 && index != i) history.addLast(index)
        index = i; orderPos = order.indexOf(i).coerceAtLeast(0)
        positionSec = 0; resetAnchor(0L); playing = true
        lastError = null
        engineStart()
        rememberRecent(queue[i])
        startTicker()
        broadcast()
    }

    /** Progress 0..100 untuk bar mini/hero. */
    fun positionProgress(): Int {
        val c = current ?: return 0
        if (c.durationSec <= 0) return 0
        val s = (positionMs() / 1000L).toInt()
        return (s * 100 / c.durationSec).coerceIn(0, 100)
    }

    // ---------- efek audio: setter panel Efek (Now Playing) ----------
    private fun resetAnchor(ms: Long) {
        anchorPosMs = ms
        anchorReal = SystemClock.elapsedRealtime()
    }

    fun setSpeed(f: Float) {
        val frozen = positionMs()               // posisi dengan kecepatan lama
        speed = f.coerceIn(0.5f, 2f)
        resetAnchor(frozen)
        applyAudioFx()
        broadcast()
    }

    fun setPitchSemi(s: Int) {
        pitchSemi = s.coerceIn(-6, 6)
        applyAudioFx()
        broadcast()
    }

    fun setSoundMode(m: Int) {
        soundMode = m.coerceIn(0, 3)
        applyAudioFx()
        broadcast()
    }

    /** Terapkan efek ke engine nyata (aman untuk track demo: engine tidak ada → no-op). */
    fun applyAudioFx() {
        val p = engine ?: return
        try {
            val params = PlaybackParams().setSpeed(speed)
            if (pitchSemi != 0) params.setPitch(Math.pow(2.0, pitchSemi / 12.0).toFloat())
            p.playbackParams = params
        } catch (t: Exception) {}
        try {
            if (eq == null) eq = Equalizer(0, p.audioSessionId)
            eq?.let { e ->
                e.enabled = soundMode != 0
                if (soundMode != 0) {
                    val n = e.numberOfBands.toInt()
                    for (i in 0 until n) {
                        val hz = e.getCenterFreq(i.toShort()) / 1000
                        val gain = when (soundMode) {
                            1 -> if (hz in 300..4000) 4000 else if (hz < 150) -2000 else 0
                            2 -> if (hz < 200) 5000 else if (hz > 4000) -1000 else 0
                            else -> if (hz > 3000) 4000 else if (hz < 250) -1500 else 0
                        }
                        e.setBandLevel(i.toShort(), gain.toShort())
                    }
                }
            }
        } catch (t: Exception) {}
        try {
            if (soundMode == 2) {
                if (bass == null) bass = BassBoost(0, p.audioSessionId)
                bass?.enabled = true
                bass?.setStrength(800.toShort())
            } else bass?.enabled = false
        } catch (t: Exception) {}
    }

    /**
     * Teruskan antrean terbaru ke playlist `MediaSession`.
     *
     * Tanpa ini playlist di service masih lagu lama setelah antrean diubah, sehingga
     * `mediaId` lagu aktif tidak cocok lagi dengan antrean UI (Next/Previous dari
     * notifikasi bisa melompat ke lagu yang salah). Operasi yang dikirim seminimal
     * mungkin — lagu yang sedang diputar tidak diputus (lihat [MusicSession.syncQueue]).
     */
    private fun publishQueue() {
        if (MusicSession.connected) MusicSession.syncQueue(queue)
    }

    /** "Tambahkan ke Antrean": bila belum ada pemutaran, mulai dengan lagu ini. */
    fun addToQueue(t: MusicTrack) {
        if (current == null) { play(t, listOf(t)); return }
        if (queue.any { it.id == t.id }) return
        val out = queue.toMutableList()
        out.add(t)
        queue = out
        publishQueue()
        broadcast()
    }

    /** "Putar Berikutnya": sisip setelah lagu berjalan. */
    fun playNextInQueue(t: MusicTrack) {
        if (current == null) { play(t, listOf(t)); return }
        val curId = current?.id
        val out = queue.toMutableList()
        val pos = out.indexOfFirst { it.id == t.id }
        if (pos >= 0) out.removeAt(pos)
        out.add((index + 1).coerceAtMost(out.size), t)
        queue = out
        index = queue.indexOfFirst { it.id == curId }.coerceAtLeast(0)
        publishQueue()
        broadcast()
    }

    /** Hapus satu lagu dari antrean (file asli tidak disentuh). */
    fun removeFromQueue(trackId: String) {
        val i = queue.indexOfFirst { it.id == trackId }
        if (i < 0 || i == index) return
        val out = queue.toMutableList()
        out.removeAt(i)
        queue = out
        if (i < index) index -= 1
        publishQueue()
        broadcast()
    }

    /** Untuk "Kosongkan Antrean": sisakan lagu berjalan saja (file asli tidak disentuh). */
    fun clearUpcoming() {
        val cur = current ?: run { queue = emptyList(); broadcast(); return }
        queue = listOf(cur)
        index = 0
        publishQueue()
        broadcast()
    }

    /** Pindahkan lagu antrean ke atas/bawah. */
    fun moveQueue(trackId: String, up: Boolean) {
        val i = queue.indexOfFirst { it.id == trackId }
        if (i < 0 || i == index) return
        val j = if (up) i - 1 else i + 1
        if (j < 0 || j >= queue.size || j == index) return
        val curId = current?.id
        val out = queue.toMutableList()
        val item = out.removeAt(i)
        out.add(j, item)
        queue = out
        index = queue.indexOfFirst { it.id == curId }.coerceAtLeast(0)
        publishQueue()
        broadcast()
    }

    fun stop() {
        if (current != null) resetAnchor(positionMs())
        playing = false
        // v0.9.16: hentikan SEMUA engine. Dulu hanya MediaPlayer cadangan yang dijeda,
        // sehingga notifikasi (MediaSession/ExoPlayer) tetap berbunyi — mis. saat
        // sleep timer selesai: mini player berhenti, notifikasi masih jalan.
        if (MusicSession.connected) MusicSession.pause()
        engine?.let { p -> try { if (p.isPlaying) p.pause() } catch (t: Exception) {} }
        stopTicker()
        broadcast()
    }

    /** Akhiri sesi (mini player disembunyikan). Melepas fokus audio + engine. */
    fun clearSession() {
        stop()
        engineRelease()
        abandonFocus()
        queue = emptyList()
        index = -1
        positionSec = 0
        broadcast()
    }

    private fun rememberRecent(t: MusicTrack) {
        if (t.id.startsWith(MusicNet.ID_PREFIX)) return  // r1.8: lagu internet tidak masuk riwayat perpustakaan lokal
        // M5: riwayat juga ditulis ke Room (bertahan setelah proses mati).
        MusicUserStore.recordRecent(t)
    }

    /**
     * Samakan state tampilan dengan MediaSession (dipanggil di main thread).
     *
     * Ini sumber kebenaran untuk perubahan lagu dari LUAR UI: tombol Next/Previous di
     * notifikasi media, lock screen, atau headset Bluetooth — dan juga transisi otomatis
     * saat lagu habis. Pencocokan memakai `mediaId` stabil, jadi mode Shuffle tetap akurat.
     */
    private fun syncFromSession() {
        if (!MusicSession.connected) return
        if (queue.isEmpty()) {
            if (playing) { playing = false; stopTicker(); broadcast() }
            return
        }
        val wasPlaying = playing
        val result = MusicSyncLogic.resolve(
            queueIds = queue.map { it.id },
            currentIndex = index,
            activeMediaId = MusicSession.currentMediaId(),
            sessionIsPlaying = MusicSession.isPlaying(),
            playWhenReady = MusicSession.playWhenReady()
        )
        if (result.trackChanged) {
            if (index >= 0) {
                history.addLast(index)
                if (history.size > 50) history.removeFirst()
            }
            index = result.index
            orderPos = order.indexOf(index).coerceAtLeast(0)
            lastError = null
            current?.let { rememberRecent(it) }
        } else if (result.index >= 0 && result.index != index) {
            index = result.index
            orderPos = order.indexOf(index).coerceAtLeast(0)
        }
        result.positionSec?.let { sec -> positionSec = sec; resetAnchor(sec * 1000L) }
        val c = current
        if (c != null && realTrack(c) && result.positionSec == null) {
            positionSec = (MusicSession.positionMs() / 1000L).toInt()
        }
        playing = visiblePlaying(result.playing, wasPlaying)
        if (result.trackChanged || wasPlaying != playing) {
            if (playing) startTicker() else stopTicker()
        }
        broadcast()
    }

    /**
     * ExoPlayer melaporkan `isPlaying = false` sesaat saat buffering setelah pindah lagu.
     * Bila sebelumnya memutar dan sesi masih ingin memutar, tampilan tetap "memutar"
     * supaya Mini Player tidak berkedip jeda.
     */
    private fun visiblePlaying(sessionPlaying: Boolean, wasPlaying: Boolean): Boolean {
        if (sessionPlaying) return true
        if (wasPlaying && MusicSession.playWhenReady()) return true
        return false
    }

    /**
     * Antrean sesi selesai (STATE_ENDED).
     *
     * Bila MediaController tersambung, ExoPlayer sudah memindahkan lagu sendiri lewat
     * playlist-nya, jadi di sini TIDAK boleh memajukan indeks lagi (dulu inilah yang
     * membuat lagu tampil loncat/salah). Perilaku lama tetap dipakai saat engine
     * cadangan (MediaPlayer) yang aktif.
     */
    private fun onSessionEnded() {
        if (!MusicSession.connected) { onCompleted(); return }
        playing = false
        stopTicker()
        broadcast()
    }

    /** Bangun ulang permutasi Fisher-Yates saat antrean/mode berubah. */
    private fun rebuildShuffleOrder() {
        order = ShuffleLogic.fisherYates(queue.size, random)
        orderPos = if (index >= 0) order.indexOf(index).coerceAtLeast(0) else -1
    }

    /**
     * Pindah lagu. Shuffle memakai permutasi Fisher-Yates + riwayat (Previous konsisten).
     * Aturan: lagu yang sama tidak diputar dua kali berturut-turut bila antrean > 1.
     */
    private fun step(dir: Int, manual: Boolean) {
        if (queue.isEmpty()) return
        if (shuffleOn && order.size != queue.size) rebuildShuffleOrder()
        val currentIdx = index
        val wrap = repeat == Repeat.ALL || manual
        val nextIdx: Int = if (shuffleOn) {
            if (dir >= 0) {
                val result = ShuffleLogic.next(order, orderPos, currentIdx, wrap, random)
                    ?: run { stop(); positionSec = 0; resetAnchor(0L); broadcast(); return }
                orderPos = result.second
                result.first
            } else {
                val previous = ShuffleLogic.prev(history.toList(), order, currentIdx, wrap)
                    ?: return
                orderPos = order.indexOf(previous).coerceAtLeast(0)
                previous
            }
        } else {
            if (dir >= 0) {
                var i = currentIdx + 1
                if (i >= queue.size) {
                    when {
                        wrap -> i = 0              // Repeat ALL / skip manual berputar
                        else -> { stop(); positionSec = 0; resetAnchor(0L); broadcast(); return }
                    }
                }
                i
            } else {
                ShuffleLogic.prev(history.toList(), queue.indices.toList(), currentIdx, wrap) ?: return
            }
        }
        if (currentIdx >= 0) {
            history.addLast(currentIdx)
            if (history.size > 50) history.removeFirst()
        }
        index = nextIdx
        positionSec = 0
        resetAnchor(0L)
        playing = true
        lastError = null
        engineStart()
        current?.let { rememberRecent(it) }
        startTicker()
        broadcast()
    }

    // ---------- engine MediaPlayer nyata ----------

    /**
     * v0.9.31: kait persiapan lagu internet SEBELUM diputar (diisi MusicNet.bindContext).
     * Sebelumnya hanya tap pertama yang di-upgrade (M3Telusuri.playNet) — lagu berikutnya
     * lewat auto-next/prev/jumpTo langsung di-start dengan data mentah: preview Apple/
     * Deezer tetap 30 detik dan lagu YouTube Music belum ber-URL (tidak bunyi).
     * Kait ini menyatukan semuanya: preview → versi penuh Audius, URL CDN Audius & YT
     * di-segarkan. cb dipanggil di thread utama dengan lagu siap (atau asli bila gagal).
     */
    var prepareTrack: ((MusicTrack, cb: (MusicTrack) -> Unit) -> Unit)? = null

    /** Id lagu yang sedang disiapkan — mencegah rekursi tak berujung saat hasil kait
     *  sama dengan lagu asli (gagal jaringan). Id dihapus setelah cb, jadi pemutaran
     *  BERIKUTNYA dari lagu yang sama tetap melewati kait (URL segar). */
    private val preparing = HashSet<String>()

    private fun engineStart() {
        engineRelease()
        val t = current
        if (!realTrack(t)) return
        // v0.9.31: lagu internet disiapkan dulu, baru engine jalan dengan URL final.
        val hook = prepareTrack
        if (hook != null && t!!.netProvider != null && !preparing.contains(t.id)) {
            preparing.add(t.id)
            hook(t) { up ->
                handler.post {
                    val cur = current
                    if (cur == null || cur.id != t.id) {
                        preparing.remove(t.id)
                        return@post  // pengguna pindah lagu
                    }
                    if (up != t) {
                        queue = queue.toMutableList().also { it[index] = up }
                        publishQueue()
                    }
                    engineStart()          // putaran kedua: id masih di `preparing` → langsung main
                    preparing.remove(t.id) // pemutaran berikutnya lewat kait lagi (URL segar)
                }
            }
            return
        }
        // M6: ExoPlayer di service adalah engine utama; MediaPlayer hanya cadangan
        // sebelum koneksi MediaController siap.
        if (MusicSession.connected) {
            MusicSession.setQueue(queue, t?.id, 0L)
            MusicSession.setRepeatMode(repeat.ordinal)
            MusicSession.play()
            return
        }
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build())
            val stream = t!!.streamUrl
            val content = t.contentUri
            when {
                stream != null -> mp.setDataSource(appContext!!, Uri.parse(stream)) // streaming internet
                // M3: Content URI lebih stabil daripada path DATA (berubah saat file dipindah)
                content != null -> mp.setDataSource(appContext!!, Uri.parse(content))
                else -> mp.setDataSource(t.path!!)
            }
            mp.setOnPreparedListener { engineReady = true; applyAudioFx(); tryStart() }
            mp.setOnCompletionListener { handler.post { onCompleted() } }
            mp.setOnErrorListener { _, _, _ -> handler.post { onEngineError() }; true }
            mp.prepareAsync()
            engine = mp
            requestFocus()
        } catch (t: Exception) {
            engineRelease()
            onEngineError()
        }
    }

    private fun tryStart() {
        val p = engine
        if (p != null && engineReady && playing) {
            try { p.start() } catch (t: Exception) { onEngineError() }
        }
    }

    private fun engineRelease() {
        engineReady = false
        eq?.let { try { it.release() } catch (t: Exception) {} }
        eq = null
        bass?.let { try { it.release() } catch (t: Exception) {} }
        bass = null
        engine?.let { p -> try { p.release() } catch (t: Exception) {} }
        engine = null
    }

    /** "Coba lagi" dari layar Now Playing setelah error playback nyata. */
    fun retryFromError() {
        val c = current ?: return
        lastError = null
        resetAnchor(positionSec * 1000L)
        playing = true
        engineStart()
        startTicker()
        broadcast()
    }

    /** Lagu selesai secara alami: ulangi satu / lanjut antrean (aturan repeat). */
    private fun onCompleted() {
        when (repeat) {
            Repeat.ONE -> { positionSec = 0; resetAnchor(0L); engine?.let { p -> try { p.seekTo(0) } catch (t: Exception) {} }
                playing = true; tryStart(); startTicker(); broadcast() }
            else -> step(+1, manual = false)   // Repeat.OFF di akhir antrean: step() menyetir ke berhenti
        }
    }

    /** Gagal memutar nyata (format/code, file hilang/pindah): jujur + hentikan. */
    private fun onEngineError() {
        engineRelease()
        playing = false
        stopTicker()
        lastError = appContext?.getString(R.string.music_play_error)
        appContext?.let { Toast.makeText(it, it.getString(R.string.music_play_error), Toast.LENGTH_LONG).show() }
        broadcast()
    }

    // ---------- audio focus (telepon/navigasi otomatis menjeda) ----------
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ->
                if (playing) toggle()
            else -> {}
        }
    }

    private fun requestFocus() {
        val am = audioManager ?: return
        if (focusHeld) return
        val res = if (Build.VERSION.SDK_INT >= 26) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setOnAudioFocusChangeListener(focusListener, handler)
                .build().also { focusRequest = it }
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        focusHeld = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { am.abandonAudioFocusRequest(it) }
        else { @Suppress("DEPRECATION") am.abandonAudioFocus(focusListener) }
        focusHeld = false
    }

    // ---------- ticker: real = posisi dari engine; demo = simulasi presisi ms ----------
    private fun startTicker() {
        stopTicker()
        val r = object : Runnable {
            override fun run() {
                val c = current
                if (!playing || c == null) return
                if (realTrack(c)) {
                    try { positionSec = (positionMs() / 1000L).toInt() } catch (t: Exception) {}
                    // akhir lagu dibiarkan OnCompletion memandu (lebih akurat dari estimasi)
                } else {
                    positionSec = (positionMs() / 1000L).toInt()
                    if (positionMs() >= c.durationSec * 1000L) {
                        when (repeat) {
                            Repeat.ONE -> { resetAnchor(0L); positionSec = 0 }
                            else -> { step(+1, manual = false); return }
                        }
                    }
                }
                broadcast()
                handler.postDelayed(this, 250)
            }
        }
        ticker = r
        handler.postDelayed(r, 250)
    }

    private fun stopTicker() { ticker?.let { handler.removeCallbacks(it) }; ticker = null }

    // ---------- sleep timer (v0.9.17: dijalankan service pemutaran) ----------
    /**
     * Batas waktu timer disimpan sebagai waktu dinding dan DIJALANKAN oleh
     * `NoveraMediaService` lewat custom command Media3. Handler di sini hanya:
     * - menampilkan sisa detik di UI, dan
     * - cadangan bila sesi Media3 belum tersambung.
     * Jadi saat aplikasi ke latar, service tetap menjeda pemutar + notifikasi tepat waktu.
     */
    object SleepTimer {
        private val h = Handler(Looper.getMainLooper())
        private var uiTask: Runnable? = null
        private var localTask: Runnable? = null

        var totalSec: Int = 0
            private set
        var running: Boolean = false
            private set
        var paused: Boolean = false
            private set
        var stopAndEndSession: Boolean = false
            private set

        private var deadlineWall = 0L
        private var pausedRemainingSec = 0

        val active: Boolean get() = totalSec > 0

        /** Sisa detik dari batas akhir yang sama dengan yang dipegang service. */
        val remainingSec: Int
            get() = when {
                !active -> 0
                paused -> SleepTimerLogic.clampRemainingSec(pausedRemainingSec, totalSec)
                else -> SleepTimerLogic.clampRemainingSec(
                    SleepTimerLogic.remainingSec(System.currentTimeMillis(), deadlineWall),
                    totalSec
                )
            }

        fun start(minutes: Int, stopAndEnd: Boolean) {
            totalSec = SleepTimerLogic.totalSec(minutes)
            stopAndEndSession = stopAndEnd
            paused = false
            running = true
            pausedRemainingSec = 0
            deadlineWall = SleepTimerLogic.deadlineMs(System.currentTimeMillis(), minutes)
            persist()
            reschedule()
            startUiTicker()
            broadcast()
        }

        fun pause() {
            if (!active || paused) return
            pausedRemainingSec = remainingSec
            paused = true
            running = false
            deadlineWall = 0L
            cancelLocal()
            MusicSession.cancelSleepTimer()
            persist()
            stopUiTicker()
            broadcast()
        }

        fun resume() {
            if (!active || !paused) return
            paused = false
            running = true
            deadlineWall = System.currentTimeMillis() + pausedRemainingSec * 1000L
            pausedRemainingSec = 0
            persist()
            reschedule()
            startUiTicker()
            broadcast()
        }

        fun cancel() {
            cancelInternal(persistToo = true)
            broadcast()
        }

        fun addMinutes(m: Int) {
            if (!active) return
            val extraSec = m.coerceAtLeast(1) * 60
            totalSec += extraSec
            if (paused) {
                pausedRemainingSec += extraSec
            } else {
                deadlineWall = SleepTimerLogic.addMinutesMs(
                    System.currentTimeMillis(), deadlineWall, m.coerceAtLeast(1)
                )
                reschedule()
            }
            persist()
            startUiTicker()
            broadcast()
        }

        /** Pulihkan timer setelah aplikasi/proses dibuka lagi. */
        fun restore(ctx: Context) {
            val total = SleepTimerStore.totalSec(ctx)
            if (total <= 0) {
                SleepTimerStore.clear(ctx)
                return
            }
            totalSec = total
            stopAndEndSession = SleepTimerStore.stopAndEnd(ctx)
            val deadline = SleepTimerStore.deadline(ctx)
            val pausedMs = SleepTimerStore.pausedRemainingMs(ctx)
            when {
                deadline > System.currentTimeMillis() -> {
                    deadlineWall = deadline
                    paused = false
                    running = true
                    startUiTicker()
                }
                pausedMs > 0L -> {
                    paused = true
                    running = false
                    deadlineWall = 0L
                    pausedRemainingSec = ((pausedMs + 999L) / 1000L).toInt()
                }
                else -> {
                    totalSec = 0
                    running = false
                    SleepTimerStore.clear(ctx)
                }
            }
        }

        /** Waktu habis (dari service atau cadangan lokal): bersihkan state tanpa dobel. */
        fun onFired() {
            cancelInternal(persistToo = true)
        }

        private fun cancelInternal(persistToo: Boolean) {
            cancelLocal()
            MusicSession.cancelSleepTimer()
            stopUiTicker()
            totalSec = 0
            running = false
            paused = false
            deadlineWall = 0L
            pausedRemainingSec = 0
            if (persistToo) appContext?.let { SleepTimerStore.clear(it) }
        }

        private fun persist() {
            val ctx = appContext ?: return
            when {
                !active -> SleepTimerStore.clear(ctx)
                paused -> SleepTimerStore.savePaused(ctx, totalSec, pausedRemainingSec * 1000L, stopAndEndSession)
                else -> SleepTimerStore.save(ctx, deadlineWall, totalSec, stopAndEndSession)
            }
        }

        /** 
         * Minta service memegang timer. Bila sesi belum siap, pakai cadangan lokal
         * supaya timer tetap berjalan (mis. sebelum MediaController tersambung).
         */
        private fun reschedule() {
            cancelLocal()
            if (!active || paused) return
            if (scheduleOnHost()) return
            armLocal()
        }

        private fun scheduleOnHost(): Boolean {
            if (!MusicSession.connected) return false
            val f = MusicSession.sendSleepTimer(deadlineWall, stopAndEndSession) ?: return false
            val ctx = appContext ?: return true
            f.addListener({
                val failed = runCatching { f.get() }.isFailure
                // Penjadwalan dari service yang lebih dulu; cadangan hanya bila gagal.
                if (failed && active && !paused) armLocal()
            }, ContextCompat.getMainExecutor(ctx))
            return true
        }

        private fun armLocal() {
            cancelLocal()
            if (!active || paused) return
            val delay = SleepTimerLogic.remainingMs(System.currentTimeMillis(), deadlineWall)
            val r = Runnable {
                localTask = null
                if (!active) return@Runnable
                if (paused) return@Runnable
                if (SleepTimerLogic.remainingMs(System.currentTimeMillis(), deadlineWall) <= 0L) {
                    MusicPlayer.onSleepTimerFired(stopAndEndSession)
                } else {
                    armLocal()
                }
            }
            localTask = r
            h.postDelayed(r, delay.coerceAtLeast(1L))
        }

        private fun cancelLocal() {
            localTask?.let { h.removeCallbacks(it) }
            localTask = null
        }

        private fun startUiTicker() {
            stopUiTicker()
            if (!active || paused) return
            val r = object : Runnable {
                override fun run() {
                    uiTask = null
                    if (!active || paused) return
                    broadcast()
                    if (remainingSec <= 0) return
                    uiTask = this
                    h.postDelayed(this, 1000L)
                }
            }
            uiTask = r
            h.postDelayed(r, 1000L)
        }

        private fun stopUiTicker() {
            uiTask?.let { h.removeCallbacks(it) }
            uiTask = null
        }

        private fun broadcast() { MusicPlayer.broadcast() }
    }

    /** Timer habis: service sudah menjeda pemutar; di sini bereskan sesi & mode tulisan. */
    private fun onSleepTimerFired(stopSession: Boolean) {
        val endSession = stopSession || SleepTimer.stopAndEndSession
        SleepTimer.onFired()
        stop()
        if (endSession && WritingSession.state == WritingSession.State.RUNNING) {
            WritingSession.finish()
        }
        broadcast()
    }

    private val sleepReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != SleepTimerStore.ACTION_TIMER_ENDED) return
            val stopSession = intent.getBooleanExtra(SleepTimerStore.EXTRA_STOP_SESSION, false)
            handler.post { onSleepTimerFired(stopSession) }
        }
    }
    private var sleepReceiverRegistered = false

    // ---------- writing session (ticker independen) ----------
    object WritingSession {
        enum class State { NOT_STARTED, RUNNING, PAUSED, DONE }
        private val h = Handler(Looper.getMainLooper())
        private var task: Runnable? = null
        var totalSec: Int = 25 * 60
        var remainingSec: Int = 25 * 60
        var state: State = State.NOT_STARTED

        fun start(minutes: Int) {
            totalSec = minutes * 60; remainingSec = totalSec
            state = State.RUNNING
            tick()
        }
        fun pause() { if (state == State.RUNNING) { state = State.PAUSED; broadcast() } }
        fun resume() { if (state == State.PAUSED) { state = State.RUNNING; tick() } }
        fun finish() {
            h.removeCallbacksAndMessages(null); task = null
            state = State.DONE; remainingSec = 0; broadcast()
        }
        fun reset() { finish(); state = State.NOT_STARTED; remainingSec = totalSec; broadcast() }

        private fun tick() {
            h.removeCallbacksAndMessages(null)
            val r = object : Runnable {
                override fun run() {
                    if (state != State.RUNNING) return
                    remainingSec -= 1
                    if (remainingSec <= 0) {
                        finish()
                        if (MusicMockData.prefStopMusicOnSessionEnd) MusicPlayer.stop()
                        return
                    }
                    broadcast()
                    h.postDelayed(this, 1000)
                }
            }
            task = r
            h.postDelayed(r, 1000)
        }
        private fun broadcast() { MusicPlayer.broadcast() }
    }
}
