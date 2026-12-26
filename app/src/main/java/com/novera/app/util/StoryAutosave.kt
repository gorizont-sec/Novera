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
 *    menulis permintaan yang versinya lebih besar dari versi yang sudah ditulis, sehingga
 *    simpan lama tidak mungkin menimpa simpan baru walau selesai belakangan.
 * 4. **Paksa simpan**: [flush] dipakai saat kehilangan fokus, `onStop`, navigasi keluar,
 *    dan perubahan konfigurasi (`onSaveInstanceState`).
 * 5. Status jujur: [status] = IDLE / TYPING / SAVING / SAVED / FAILED untuk teks UI.
 * 6. v0.9.33: [onSaved] memberi tahu pemanggil setiap simpan BERHASIL — dipakai Editor
 *    untuk menyinkronkan ulang `tvWordCount`. Hitungan kata SATU SUMBER KEBENARAN ada
 *    di `NovelStore.saveContent` → `WordCountEngine` (database = Editor = Statistik).
 *
 * `writer` dapat diganti pada tes agar urutan versi dapat dibuktikan tanpa Room.
 */
class StoryAutosave(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val debounceMs: Long = 700L,
    var writer: suspend (chapterId: String, content: String, formatVersion: Int) -> Unit =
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
    private val written = ConcurrentHashMap<String, Long>()
    private val debounceJobs = ConcurrentHashMap<String, Job>()
    private val _status = MutableStateFlow(Status.IDLE)
    val status: StateFlow<Status> = _status

    private val consumer = scope.launch {
        for (request in queue) {
            if ((written[request.chapterId] ?: 0L) >= request.version) continue // sudah ada versi lebih baru
            _status.value = Status.SAVING
            val result = runCatching {
                writer(request.chapterId, request.content, request.formatVersion)
            }
            written[request.chapterId] = maxOf(written[request.chapterId] ?: 0L, request.version)
            _status.value = if (result.isSuccess) Status.SAVED else Status.FAILED
            if (result.isSuccess) onSaved?.invoke(request.chapterId, request.content)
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

    /** Simpan segera (tanpa menunggu debounce) dan tunggu sampai benar-benar ditulis. */
    fun flush(chapterId: String, content: String, formatVersion: Int = 1) {
        val version = (versions[chapterId] ?: 0L) + 1
        versions[chapterId] = version
        debounceJobs.remove(chapterId)?.cancel()
        runBlocking {
            queue.send(Request(chapterId, content, formatVersion, version))
            withTimeoutOrNull(5_000L) {
                while ((written[chapterId] ?: 0L) < version) {
                    delay(10L)
                }
            }
        }
    }

    fun lastWrittenVersion(chapterId: String): Long = written[chapterId] ?: 0L

    fun close() {
        debounceJobs.values.forEach { it.cancel() }
        debounceJobs.clear()
        consumer.cancel()
    }
}
