package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Uji kurva spring MotionCurves (v0.9.12) — murni JVM tanpa Robolectric.
 * Menjaga properti yang membuat animasi jelly aman:
 * selalu mulai tepat 0, berakhir TEPAT 1 (tidak "nyangkut"), dan overshoot
 * hanya pada zeta < 1 (underdamped).
 */
class MotionCurvesTest {

    @Test
    fun `spring mulai dari 0 dan berakhir tepat di 1`() {
        for (zeta in listOf(0.4f, 0.52f, 0.6f, 0.65f, 0.72f, 0.85f, 1.0f, 1.2f)) {
            assertEquals("zeta=$zeta t=0", 0f, MotionCurves.spring(0f, zeta), 0f)
            assertEquals("zeta=$zeta t=1", 1f, MotionCurves.spring(1f, zeta), 1e-6f)
        }
    }

    @Test
    fun `spring dengan zeta di bawah 1 punya overshoot di atas 1`() {
        val zeta = MotionCurves.DAMPING_PRESS
        val max = (0..1000).maxOf { MotionCurves.spring(it / 1000f, zeta) }
        assertTrue("overshoot kurang dari 1: max=$max", max > 1.01f)
        // Tidak lebay: maksimum di bawah 1.2 (maksimum teoretis ~1.095 untuk 0.60).
        assertTrue("overshoot berlebihan: max=$max", max < 1.2f)
    }

    @Test
    fun `overshoot teoretis sesuai rumus osilator teredam`() {
        // exp(-pi*zeta/sqrt(1-zeta^2)) untuk zeta=0.60 adalah ~0.0947 di atas 1.
        val o = MotionCurves.overshoot(0.6f)
        assertEquals(1.0947f, o, 0.002f)
        // zeta >= 1 tanpa overshoot.
        assertEquals(1f, MotionCurves.spring(0.5f, 1f), 0f)
    }

    @Test
    fun `spring tidak pernah turun jauh di bawah 0 dan selalu dalam batas wajar`() {
        for (zeta in listOf(0.4f, 0.6f, 0.72f)) {
            for (i in 0..1000) {
                val v = MotionCurves.spring(i / 1000f, zeta)
                assertTrue("bawah: zeta=$zeta t=$i v=$v", v > -0.05f)
                assertTrue("atas: zeta=$zeta t=$i v=$v", v < 1.2f)
            }
        }
    }

    @Test
    fun `fraction memetakan offset ke 0-1 dan aman dibagi nol`() {
        assertEquals(0f, MotionCurves.fraction(-10f, 100f), 0f)
        assertEquals(0.5f, MotionCurves.fraction(50f, 100f), 1e-6f)
        assertEquals(1f, MotionCurves.fraction(999f, 100f), 0f)
        assertEquals(0f, MotionCurves.fraction(10f, 0f), 0f)
    }

    @Test
    fun `konstanta motion berada dalam rentang Material 3 Expressive`() {
        // Skala tekan M3 ~0.92-0.96; damping jelly tidak lebih kaku dari 0.8.
        assertTrue(MotionCurves.PRESS_SCALE in 0.90f..0.97f)
        assertTrue(MotionCurves.PRESS_SCALE_SOFT in MotionCurves.PRESS_SCALE..0.97f)
        assertTrue(MotionCurves.DAMPING_SOFT > MotionCurves.DAMPING_PRESS)
        assertTrue(abs(MotionCurves.ELASTIC_BOUNCE_DP - 10f) < 1e-4f)
        // Durasi: tekan cepat, lepas kenyal sedikit lebih lama.
        assertTrue(MotionCurves.DUR_PRESS_IN < MotionCurves.DUR_PRESS_OUT)
        assertTrue(MotionCurves.DUR_PRESS_OUT in 250L..600L)
    }
}
