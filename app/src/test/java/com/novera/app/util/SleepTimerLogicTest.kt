package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes matematika sleep timer (v0.9.17): hitungan berbasis batas akhir waktu dinding,
 * bukan pengurangan per detik yang bisa melenceng saat proses dijeda sistem.
 */
class SleepTimerLogicTest {

    @Test
    fun remainingUsesWallClockDeadline() {
        val now = 1_000_000L
        val deadline = SleepTimerLogic.deadlineMs(now, 5)
        assertEquals(300, SleepTimerLogic.remainingSec(now, deadline))
        assertEquals(240, SleepTimerLogic.remainingSec(now + 60_000L, deadline))
        assertEquals(0, SleepTimerLogic.remainingSec(now + 300_000L, deadline))
        assertEquals(0, SleepTimerLogic.remainingSec(now + 900_000L, deadline))
    }

    @Test
    fun remainingRoundsUpSoItNeverShowsZeroWhileRunning() {
        val now = 0L
        val deadline = 1_001L
        assertEquals(2, SleepTimerLogic.remainingSec(now, deadline))
    }

    @Test
    fun addMinutesExtendsPastNow() {
        val now = 10_000L
        val deadline = 20_000L
        assertEquals(deadline + 600_000L, SleepTimerLogic.addMinutesMs(now, deadline, 10))
        // Timer sudah lewat: tambahan dihitung dari sekarang, bukan dari batas lama.
        assertEquals(now + 600_000L, SleepTimerLogic.addMinutesMs(now, 5_000L, 10))
    }

    @Test
    fun totalSecondsIsClampedToOneToSixHundredMinutes() {
        assertEquals(60, SleepTimerLogic.totalSec(1))
        assertEquals(36_000, SleepTimerLogic.totalSec(600))
        assertEquals(36_000, SleepTimerLogic.totalSec(9_999))
        assertEquals(60, SleepTimerLogic.totalSec(0))
    }

    @Test
    fun remainingNeverExceedsTotal() {
        assertTrue(SleepTimerLogic.clampRemainingSec(900, 300) == 300)
        assertEquals(0, SleepTimerLogic.clampRemainingSec(-5, 300))
    }
}
