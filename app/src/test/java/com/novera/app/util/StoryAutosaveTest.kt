package com.novera.app.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Collections

/**
 * Tes autosave naskah: debounce, serial, dan anti-timpa versi lama.
 * Tidak memakai Room — `writer` diganti agar urutan tulis dapat diamati.
 */
class StoryAutosaveTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val writes = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
    private lateinit var autosave: StoryAutosave

    @Before
    fun setUp() {
        autosave = StoryAutosave(scope = scope, debounceMs = 30L) { _, content, _ ->
            writes += "ch1" to content
            true
        }
    }

    @After
    fun tearDown() {
        autosave.close()
        scope.cancel()
    }

    @Test
    fun debounceWritesOnlyTheLastTypedContent() = runBlocking {
        autosave.schedule("ch1", "a")
        autosave.schedule("ch1", "ab")
        autosave.schedule("ch1", "abc")
        delay(400)

        assertEquals(listOf("ch1" to "abc"), writes.toList())
        assertEquals(StoryAutosave.Status.SAVED, autosave.status.value)
    }

    @Test
    fun flushWritesImmediatelyAndCancelsPendingDebounce() = runBlocking {
        autosave.schedule("ch1", "draft lama")
        autosave.flush("ch1", "naskah final")

        assertEquals("naskah final", writes.last().second)
        assertEquals(1, writes.size)   // draft lama tidak pernah ditulis
        assertTrue(autosave.lastWrittenVersion("ch1") >= 1L)
    }

    @Test
    fun flushIsSerialAndKeepsNewestContent() = runBlocking {
        autosave.flush("ch1", "versi 1")
        autosave.flush("ch1", "versi 2")
        autosave.flush("ch1", "versi 3")

        assertEquals(listOf("versi 1", "versi 2", "versi 3"), writes.map { it.second })
    }

    @Test
    fun staleScheduledWriteNeverOverwritesNewerFlush() = runBlocking {
        // Penulis lambat: meniru IO yang tertahan.
        autosave.writer = { _, content, _ ->
            if (content == "lama") delay(200)
            writes += "ch1" to content
            true
        }
        autosave.schedule("ch1", "lama")
        autosave.flush("ch1", "baru")
        delay(400)

        val contents = writes.map { it.second }
        assertEquals("baru", contents.last())
        assertTrue("konten lama tidak boleh ditulis setelah yang baru", contents.indexOf("lama") < 0)
    }

    @Test
    fun roundTripPreservesNewlinesAndUnicode() = runBlocking {
        val text = "Baris satu\r\nBaris dua — “kutipan” ◆\n\nBaris empat, émoji 🖋️"
        autosave.flush("ch1", text)
        assertEquals(text, writes.last().second)
    }

    @Test
    fun failedWriteSurfacesFailedStatus() = runBlocking {
        autosave.writer = { _, _, _ -> throw IllegalStateException("disk penuh") }
        val ok = autosave.flush("ch1", "isi")
        assertEquals(StoryAutosave.Status.FAILED, autosave.status.value)
        assertTrue("flush harus melapor gagal, bukan pura-pura sukses", !ok)
    }

    @Test
    fun v0935_failedVersionIsNeverMarkedWritten() = runBlocking {
        autosave.writer = { _, _, _ -> false }   // penulis jujur: gagal
        autosave.flush("ch1", "isi gagal")
        assertEquals("versi gagal tidak boleh dianggap written", 0L, autosave.lastWrittenVersion("ch1"))
    }

    @Test
    fun v0935_transientFailureIsRetriedUntilSuccess() = runBlocking {
        var calls = 0
        autosave.writer = { _, content, _ ->
            calls++
            if (calls == 1) false else { writes += "ch1" to content; true }
        }
        val ok = autosave.flush("ch1", "isi retry")
        assertTrue("percobaan kedua harus sukses", ok)
        assertEquals(2, calls)
        assertEquals(1, writes.size)
        assertTrue(autosave.lastWrittenVersion("ch1") >= 1L)
    }

    @Test
    fun wordCountHelperCountsUnicodeAndWhitespaceCorrectly() {
        assertEquals(0, com.novera.app.data.NovelStore.countWords("   \n  "))
        assertEquals(3, com.novera.app.data.NovelStore.countWords("satu dua tiga"))
        assertEquals(2, com.novera.app.data.NovelStore.countWords("halo\n\ndunia"))
    }
}
