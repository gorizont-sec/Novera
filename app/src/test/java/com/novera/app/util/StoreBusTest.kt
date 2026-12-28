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
        StoreBus.bump(1000L)          // maju → nilai = atMs
        StoreBus.bump(1000L)          // ms sama → tetap naik (previous + 1)
        StoreBus.bump(999L)           // mundur → tetap naik
        // Kontrak: 1000 → 1001 → 1002 (monotonik naik walau atMs sama/mundur)
        assertEquals(1002L, StoreBus.current)
        assertTrue(StoreBus.current > initial)
    }

    @Test
    fun observersReceiveLatestValue() = runBlocking {
        StoreBus.resetForTest()
        StoreBus.bump(1234L)
        assertEquals(1234L, StoreBus.changes.first())
    }
}
