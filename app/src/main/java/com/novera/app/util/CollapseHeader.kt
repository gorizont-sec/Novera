package com.novera.app.util

import android.view.View
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R

/**
 * CollapseHeader (v0.9.12) — judul bar atas "menyusut" halus mengikuti offset scroll
 * (Material 3 Expressive collapsing header):
 *
 * - Judul layar (tvTitle) mengecil + memudar terkendali (scale 1 -> 0.86, alpha 1 -> 0.55)
 *   seiring daftar bergulir hingga ~48dp — proporsional, bukan on/off.
 * - Subjudul jumlah item (tvCount) memudar penuh.
 * - Bar mendapat elevasi (bayangan lembut) setelah konten bergulir — sinyal visual M3
 *   "top app bar terangkat".
 *
 * Hanya properti GPU (scale/alpha/translation + elevation shadow standar).
 * Idempoten via tag tag_fx_collapse; no-op bila sistem reduced-motion aktif.
 */
object CollapseHeader {

    /** Jarak scroll (dp) dari 0 sampai penyusutan penuh. */
    private const val SHRINK_RANGE_DP = 48f

    /**
     * Pasang efek collapse pada bar yang berisi `title`. Bar = parent langsung judul.
     * @return true bila efek terpasang pada minimal satu container scroll.
     */
    fun bind(title: TextView, scrolls: List<View>): Boolean {
        if (title.getTag(R.id.tag_fx_collapse) == true) return true
        val bar = title.parent as? View ?: return false
        title.setTag(R.id.tag_fx_collapse, true)
        if (Jelly.reducedMotion(title.context)) return true
        val d = title.resources.displayMetrics.density
        val range = SHRINK_RANGE_DP * d
        val count = (bar as? android.view.ViewGroup)?.let { grp ->
            (0 until grp.childCount).mapNotNull { i ->
                val c = grp.getChildAt(i)
                if (c !== title && c is TextView && c.id != View.NO_ID) c else null
            }.firstOrNull()
        }

        fun apply(offset: Int) {
            // v0.9.14: easing smoothstep supaya penyusutan mulai & berhenti tanpa hentakan.
            val k = MotionCurves.smooth(MotionCurves.fraction(offset.toFloat(), range))
            title.scaleX = 1f - 0.14f * k
            title.scaleY = 1f - 0.14f * k
            title.alpha = 1f - 0.45f * k
            title.pivotX = 0f
            title.translationX = -2f * d * k
            count?.alpha = 1f - k
            bar.elevation = if (k > 0.02f) 8f * d * k else 0f
        }

        var attached = false
        scrolls.forEach { sv ->
            when (sv) {
                is RecyclerView -> {
                    // Daftar HORIZONTAL (baris Hub dsb.) tidak pernah menggulir vertikal —
                    // dilewati supaya tidak menimpa offset bar dengan 0 saat digulir samping.
                    val lm = sv.layoutManager
                    val horizontal = (lm is androidx.recyclerview.widget.LinearLayoutManager &&
                        lm.orientation == androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL) ||
                        (lm is androidx.recyclerview.widget.StaggeredGridLayoutManager &&
                        lm.orientation == androidx.recyclerview.widget.StaggeredGridLayoutManager.HORIZONTAL)
                    if (horizontal) return@forEach
                    var last = -1
                    sv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                        override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                            val off = rv.computeVerticalScrollOffset()
                            if (off != last) { last = off; apply(off) }
                        }
                        override fun onScrollStateChanged(rv: RecyclerView, state: Int) {
                            if (state == RecyclerView.SCROLL_STATE_IDLE) {
                                last = rv.computeVerticalScrollOffset()
                                apply(last)
                            }
                        }
                    })
                    attached = true
                }
                is NestedScrollView -> {
                    sv.setOnScrollChangeListener { _, _, y, _, _ -> apply(y) }
                    attached = true
                }
                is android.widget.ScrollView -> {
                    sv.setOnScrollChangeListener { _, _, y, _, _ -> apply(y) }
                    attached = true
                }
            }
        }
        apply(0)
        return attached
    }
}
