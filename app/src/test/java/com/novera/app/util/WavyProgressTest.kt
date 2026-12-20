package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Uji matematika gelombang WavyProgress (v0.9.15) — murni JVM.
 * Menjaga agar gelombang selalu di dalam batas amplitudo, rata di ujung garis,
 * dan fasenya tidak pernah "melompat".
 */
class WavyProgressTest {

    @Test
    fun `taper nol di ujung garis dan penuh di tengah`() {
        assertEquals(0f, WavyProgress.taper(0f), 1e-6f)
        assertEquals(0f, WavyProgress.taper(1f), 1e-6f)
        assertEquals(1f, WavyProgress.taper(0.5f), 1e-6f)
        for (i in 0..100) {
            val v = WavyProgress.taper(i / 100f)
            assertTrue("taper keluar batas di i=$i: $v", v in 0f..1f)
        }
    }

    @Test
    fun `simpangan gelombang tidak pernah melewati amplitudo`() {
        val amp = 6f
        val lambda = 24f
        for (i in 0..500) {
            val phase = i / 500f * 6.2832f
            for (x in 0..200 step 4) {
                val y = WavyProgress.waveOffset(x.toFloat(), phase, amp, lambda)
                assertTrue("x=$x phase=$phase y=$y", y >= -amp - 1e-4f && y <= amp + 1e-4f)
            }
        }
    }

    @Test
    fun `gelombang periodik per satu panjang gelombang`() {
        val lambda = 30f
        val amp = 4f
        val phase = 1.1f
        assertEquals(
            WavyProgress.waveOffset(2f, phase, amp, lambda),
            WavyProgress.waveOffset(2f + lambda, phase, amp, lambda),
            1e-4f
        )
    }

    @Test
    fun `amplitudo nol berarti garis rata`() {
        assertEquals(0f, WavyProgress.waveOffset(10f, 1f, 0f, 20f), 0f)
        assertTrue(WavyProgress.isStill(0f))
        assertTrue(!WavyProgress.isStill(2f))
    }

    @Test
    fun `fase selalu dalam satu putaran dan naik terhadap waktu`() {
        val tau = 6.2832f
        for (ms in 0..3000 step 50) {
            val p = WavyProgress.phaseFor(ms.toLong())
            assertTrue("ms=$ms phase=$p", p >= 0f && p < tau + 1e-3f)
        }
        assertTrue(WavyProgress.phaseFor(200L) > WavyProgress.phaseFor(100L))
        assertEquals(0f, WavyProgress.phaseFor(0L), 0f)
    }

    @Test
    fun `ukuran piksel mengikuti kepadatan layar`() {
        assertEquals(WavyProgress.AMP_DP * 3f, WavyProgress.amplitudePx(3f), 1e-5f)
        assertEquals(WavyProgress.WAVE_LENGTH_DP * 2f, WavyProgress.waveLengthPx(2f), 1e-5f)
        assertTrue(WavyProgress.PERIOD_MS > 500L)
    }
}
