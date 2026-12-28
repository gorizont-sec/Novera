package com.novera.app.util

import com.novera.app.data.NovelStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Autosave naskah yang andal.
 *
 * Jaminan:
 * 1. **Debounce**: ketikan cepat hanya menulis sekali setelah [debounceMs] tenang.
 * 2. **Serial**: satu penulis (channel + satu consumer) — tidak ada dua tulis paralel.
 * 3. **Anti timpa**: setiap permintaan membawa nomor versi per chapter. Penulis hanya
 *    menulis permintaan yang versinya lebih besar dari versi yang sudah BERHASIL
 *    ditulis, sehingga simpan lama tidak mungkin menimpa simpan baru walau selesai
 *    belakangan.
 * 4. **Paksa simpan**: [flush] dipakai saat kehilangan fokus, `onPause`, navigasi
 *    keluar, dan perubahan konfigurasi (`onSaveInstanceState`).
 * 5. Status jujur: [status] = IDLE / TYPING / SAVING / SAVED / FAILED untuk teks UI.
 * 6. v0.9.33: [onSaved] memberi tahu pemanggil setiap simpan BERHASIL.
 * 7. **v0.9.35 — kegagalan tidak lagi dianggap "written"**: penulis mengembalikan
 *    `Boolean` sukses; versi yang gagal ditulis DIULANG (maks. 3x) dan hanya versi
 *    yang benar-benar masuk disk yang menaikkan `written`. [flush] menunggu ATTEMPT
 *    versinya selesai (sukses maupun gagal) sehingga tidak pernah menggantung 5
 *    detik saat disk bermasalah, dan mengembalikan `Boolean` ke pemanggil.
 *
 * `writer` dapat diganti pada tes agar urutan versi dapat dibuktikan tanpa Room.
 */
class StoryAutosave(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val debounceMs: Long = 700L,
    var writer: suspend (chapterId: String, content: String, formatVersion: Int) -> Boolean =
        { chapterId, content, version -> NovelStore.saveContent(chapterId, content, version) }
) {

    enum class Status { IDLE, TYPING, SAVING, SAVED, FAILED }

    /**
     * v0.9.33: hook pasca-simpan (thread penulis). Editor memakainya agar label
     * hitungan kata selalu cocok dengan angka yang benar-benar masuk database.
     */
    var onSaved: ((chapterId: String, content: String) -> Unit)? = null

    private data class Request(
        val chapterId: String,
        val content: String,
        val formatVersion: Int,
        val version: Long
    )

    private val queue = Channel<Request>(Channel.UNLIMITED)
    private val versions = ConcurrentHashMap<String, Long>()
    /** Versi terakhir yang BENAR-BENAR berhasil masuk disk (sukses saja). */
    private val written = ConcurrentHashMap<String, Long>()
    /** Versi terakhir yang ATTEMPT-nya sudah selesai (sukses maupun gagal). */
    private val attempted = ConcurrentHashMap<String, Long>()
    private val debounceJobs = ConcurrentHashMap<String, Job>()
    private val _status = MutableStateFlow(Status.IDLE)
    val status: StateFlow<Status> = _status

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val RETRY_DELAY_MS = 150L
        const val FLUSH_WAIT_MS = 5_000L
    }

    private val consumer = scope.launch {
        for (request in queue) {
            if ((written[request.chapterId] ?: 0L) >= request.version) continue // sudah ada versi lebih baru yang sukses
            _status.value = Status.SAVING
            var success = false
            var attempts = 0
            while (attempts < MAX_ATTEMPTS && !success) {
                attempts++
                success = runCatching {
                    writer(request.chapterId, request.content, request.formatVersion)
                }.getOrDefault(false)
                if (!success && attempts < MAX_ATTEMPTS) delay(RETRY_DELAY_MS)
            }
            // ATTEMPT selalu dicatat (flush tidak menggantung saat gagal);
            // WRITTEN hanya naik saat sukses (versi gagal boleh ditulis ulang).
            attempted[request.chapterId] = maxOf(attempted[request.chapterId] ?: 0L, request.version)
            if (success) {
                written[request.chapterId] = maxOf(written[request.chapterId] ?: 0L, request.version)
                _status.value = Status.SAVED
                onSaved?.invoke(request.chapterId, request.content)
            } else {
                _status.value = Status.FAILED
            }
        }
    }

    /** Jadwalkan simpan setelah jeda mengetik. */
    fun schedule(chapterId: String, content: String, formatVersion: Int = 1) {
        _status.value = Status.TYPING
        val version = (versions[chapterId] ?: 0L) + 1
        versions[chapterId] = version
        debounceJobs.remove(chapterId)?.cancel()
        debounceJobs[chapterId] = scope.launch {
            delay(debounceMs)
            queue.send(Request(chapterId, content, formatVersion, version))
        }
    }

    /**
     * Simpan segera (tanpa menunggu debounce) dan tunggu attempt-nya selesai.
     * Mengembalikan `true` hanya bila konten versi ini benar-benar masuk disk.
     */
    fun flush(chapterId: String, content: String, formatVersion: Int = 1): Boolean {
        val version = (versions[chapterId] ?: 0L) + 1
        versions[chapterId] = version
        debounceJobs.remove(chapterId)?.cancel()
        var success = false
        runBlocking {
            queue.send(Request(chapterId, content, formatVersion, version))
            withTimeoutOrNull(FLUSH_WAIT_MS) {
                while ((attempted[chapterId] ?: 0L) < version) {
                    delay(10L)
                }
            }
            success = (written[chapterId] ?: 0L) >= version
        }
        return success
    }

    fun lastWrittenVersion(chapterId: String): Long = written[chapterId] ?: 0L

    fun close() {
        debounceJobs.values.forEach { it.cancel() }
        debounceJobs.clear()
        consumer.cancel()
    }
}
