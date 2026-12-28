package com.novera.app.util

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes bus reaktivitas NovelStore (v0.9.35) — kontrak layar reaktif:
 * setiap create/update/delete → `StoreBus.bump()` → nilai berubah (monotonik,
 * selalu unik walau dipanggil dua kali pada milidetik yang sama).
 */
class StoreBusTest {

    @Test
    fun bumpAlwaysIncreasesValue() {
        StoreBus.resetForTest()
        val initial = StoreBus.current
        StoreBus.bump(1000L)
        StoreBus.bump(1000L)          // ms sama → tetap naik (previous + 1)
        StoreBus.bump(999L)           // mundur → tetap naik
        assertTrue(StoreBus.current > initial)
        assertEquals(initial + 3, StoreBus.current)
    }

    @Test
    fun observersReceiveLatestValue() = runBlocking {
        StoreBus.resetForTest()
        StoreBus.bump(1234L)
        assertEquals(1234L, StoreBus.changes.first())
    }
}
