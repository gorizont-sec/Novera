package com.novera.app.ui.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes JVM geometri DonutChartView (v0.9.34 — perbaikan BUG 1).
 *
 * Menguji fungsi geometri MURNI [DonutChartView.outerRadius] tanpa Android:
 * donut (termasuk setengah tebal stroke + ruang pop irisan terpilih) harus
 * selalu utuh di dalam bounds di semua ukuran layar, sekaligus memakai
 * ruang yang tersedia seoptimal mungkin (tidak kekecilan).
 */
class DonutChartViewTest {

    /** Jarak terluar donut: r + ring/2 + pop. Harus persis memenuhi ruang aman. */
    private fun outerExtent(shortest: Float, pad: Float, expand: Float): Float {
        val r = DonutChartView.outerRadius(shortest, pad, expand)
        return r + DonutChartView.ringWidth(r) / 2f + DonutChartView.popOut(r)
    }

    /** Donut utuh di dalam bounds pada beragam ukuran view (BUG 1: tak terpotong). */
    @Test fun donut_staysFullyInsideBounds_onAllSizes() {
        val sizes = floatArrayOf(220f, 300f, 480f, 560f, 720f, 1000f, 1500f)
        for (s in sizes) {
            val avail = s / 2f   // tanpa padding & expand ekstra
            val extent = outerExtent(s, 0f, 0f)
            assertTrue(
                "extent $extent harus <= setengah sisi terpendek $avail (sisi $s)",
                extent <= avail + 0.01f
            )
            // Memakai ruang maksimal: hampir menyentuh batas, bukan kekecilan.
            assertTrue("donut tidak boleh jauh lebih kecil dari bounds (sisi $s)",
                extent >= avail - 0.01f)
        }
    }

    /** Dengan padding aman + ruang pop: tetap utuh dan presisi memenuhi ruang. */
    @Test fun donut_respectsSafePaddingAndPopSpace() {
        for (s in floatArrayOf(240f, 560f, 1200f)) {
            val pad = 24f; val expand = 8f
            val avail = s / 2f - pad - expand
            val extent = outerExtent(s, pad, expand)
            assertTrue(extent <= avail + 0.01f)
            assertTrue(extent >= avail - 0.01f)
        }
    }

    /**
     * Irisan terpilih "pop": radius meluas sebesar popOut + setengah stroke
     * ekstra (4px di onDraw). Dengan geometri NYATA view (padding aman 6dp ≈ 12px
     * @density 2 + ruang pop 2dp ≈ 4px) lingkaran tetap utuh di dalam bounds —
     * padding aman itulah yang menyerap stroke ekstra saat irisan dipilih.
     */
    @Test fun donut_popOutStillInsideBounds() {
        val s = 560f
        val r = DonutChartView.outerRadius(s, 12f, 4f)   // dp(6)+dp(2) @density 2 = geometri view
        val extentWithPop = r + DonutChartView.popOut(r) +
            (DonutChartView.ringWidth(r) + 4f) / 2f
        assertTrue(
            "dengan pop lingkaran tetap utuh: $extentWithPop <= ${s / 2f}",
            extentWithPop <= s / 2f + 0.01f
        )
        // Keadaan tenang (tanpa stroke ekstra) memenuhi ruang aman secara presisi.
        val calm = outerExtent(s, 12f, 4f)
        assertTrue(calm <= s / 2f - 12f - 4f + 0.01f)
        assertTrue(calm >= s / 2f - 12f - 4f - 0.01f)
    }

    /** View terlalu kecil (padding melebihi ruang) → radius 0, tanpa crash. */
    @Test fun donut_tinyViewClampsToZero() {
        assertEquals(0f, DonutChartView.outerRadius(40f, 50f, 0f))
        assertEquals(0f, DonutChartView.outerRadius(0f, 0f, 0f))
    }

    /** Rasio ring & pop konstan — dipakai animasi & tes di atas. */
    @Test fun donut_ratiosAreStable() {
        assertEquals(0.38f, DonutChartView.RING_RATIO, 0.0001f)
        assertEquals(0.22f, DonutChartView.POP_RATIO, 0.0001f)
        val r = DonutChartView.outerRadius(800f, 0f, 0f)
        assertEquals(r * DonutChartView.RING_RATIO, DonutChartView.ringWidth(r), 0.01f)
        assertEquals(DonutChartView.ringWidth(r) * DonutChartView.POP_RATIO,
            DonutChartView.popOut(r), 0.01f)
    }

    /**
     * Angka referensi dari kasus nyata (donut 240dp @ xxhdpi ≈ 720px): radius
     * luar + ring/2 + pop tidak boleh melewati 360px (= 720/2).
     */
    @Test fun donut_realCase240dpXxhdpi() {
        val extent = outerExtent(720f, 0f, 0f)
        assertTrue("extent $extent <= 360", extent <= 360f + 0.01f)
        assertTrue(extent >= 360f - 0.01f)
    }
}
