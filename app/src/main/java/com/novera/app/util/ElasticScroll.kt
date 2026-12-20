package com.novera.app.util

import android.os.Build
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.OnScrollListener
import com.novera.app.R

/**
 * ElasticScroll (v0.9.12) — overscroll ELASTIS "jelly" Material 3 Expressive untuk
 * semua daftar/scroll Novera (lagu, album, artis, playlist, antrean, folder, cari,
 * Repo Sumber, Hub, layar novel).
 *
 * Strategi per API:
 * - API 31+  : overscroll STRETCH native Android 12 (tepat seperti spesifikasi M3)
 *              — cukup dipastikan OVER_SCROLL_ALWAYS. Tidak ada efek buatan tambahan.
 * - API 24-30: glow overscroll lama dimatikan (OVER_SCROLL_NEVER) dan diganti
 *              bounce rubber-band sendiri: saat fling menghentam tepi daftar,
 *              konten tergelincir sedikit (translationY) lalu spring balik
 *              (DAMPING_SOFT, tenang "low-bouncy", tidak lebay).
 *
 * Kenapa translation saja? GPU-friendly (pipeline transformasi, tanpa
 * layout/measure) sehingga daftar tetap 60fps+; RecyclerView memang sudah
 * virtualisasi (hanya item terlihat yang di-bind) dan cover memakai cache
 * ByteLruCache — dua pilar performa yang sudah ada tidak disentuh.
 *
 * Idempoten via tag tag_fx_elastic — dipasang MotionFx di semua layar sekali jalan.
 */
object ElasticScroll {

    /** Delta per frame (px) minimal untuk dianggap fling kencang di tepi. */
    private const val FLING_DELTA_PX = 18

    fun recyclerView(rv: RecyclerView) {
        if (rv.getTag(R.id.tag_fx_elastic) == true) return
        rv.setTag(R.id.tag_fx_elastic, true)
        if (Jelly.reducedMotion(rv.context)) return
        if (Build.VERSION.SDK_INT >= 31) {
            // Android 12+: stretch overscroll bawaan — persis M3 Expressive.
            rv.overScrollMode = View.OVER_SCROLL_ALWAYS
            return
        }
        rv.overScrollMode = View.OVER_SCROLL_NEVER
        var lastDx = 0
        var lastDy = 0
        rv.addOnScrollListener(object : OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                lastDx = dx; lastDy = dy
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) return
                val lm = recyclerView.layoutManager
                val vertical = lm?.canScrollVertically() ?: true
                if (vertical) {
                    val canUp = recyclerView.canScrollVertically(-1)
                    val canDown = recyclerView.canScrollVertically(1)
                    if (!canDown && lastDy >= FLING_DELTA_PX) {
                        bounce(recyclerView, MotionCurves.ELASTIC_BOUNCE_DP)
                    } else if (!canUp && lastDy <= -FLING_DELTA_PX) {
                        bounce(recyclerView, -MotionCurves.ELASTIC_BOUNCE_DP)
                    }
                } else {
                    val canLeft = recyclerView.canScrollHorizontally(-1)
                    val canRight = recyclerView.canScrollHorizontally(1)
                    if (!canRight && lastDx >= FLING_DELTA_PX) {
                        bounce(recyclerView, MotionCurves.ELASTIC_BOUNCE_DP, horizontal = true)
                    } else if (!canLeft && lastDx <= -FLING_DELTA_PX) {
                        bounce(recyclerView, -MotionCurves.ELASTIC_BOUNCE_DP, horizontal = true)
                    }
                }
                lastDx = 0; lastDy = 0
            }
        })
    }

    fun nested(sv: NestedScrollView) = scrollViewLike(sv) { sv.scrollY }

    fun classic(sv: ScrollView) = scrollViewLike(sv) { sv.scrollY }

    fun horizontal(hsv: HorizontalScrollView) = scrollViewLike(hsv, axisX = true) { hsv.scrollX }

    /** Bounce tepi untuk ScrollView keluarga (dipanggil saat scroll mengendap di tepi). */
    private inline fun scrollViewLike(
        v: View, axisX: Boolean = false, crossinline offset: () -> Int
    ) {
        if (v.getTag(R.id.tag_fx_elastic) == true) return
        v.setTag(R.id.tag_fx_elastic, true)
        if (Jelly.reducedMotion(v.context)) return
        if (Build.VERSION.SDK_INT >= 31) {
            v.overScrollMode = View.OVER_SCROLL_ALWAYS
            return
        }
        v.overScrollMode = View.OVER_SCROLL_NEVER
        v.viewTreeObserver.addOnScrollChangedListener {
            // Dipanggil tiap frame scroll; cukup bandingkan posisi via tag.
            val prev = (v.getTag(R.id.tag_fx_offset) as? Int) ?: offset()
            val cur = offset()
            v.setTag(R.id.tag_fx_offset, cur)
            val delta = cur - prev
            if (delta == 0) return@addOnScrollChangedListener
            if (axisX) {
                val canLeft = v.canScrollHorizontally(-1)
                val canRight = v.canScrollHorizontally(1)
                if (!canRight && delta >= FLING_DELTA_PX) bounce(v, MotionCurves.ELASTIC_BOUNCE_DP, horizontal = true)
                else if (!canLeft && delta <= -FLING_DELTA_PX) bounce(v, -MotionCurves.ELASTIC_BOUNCE_DP, horizontal = true)
            } else {
                val canUp = v.canScrollVertically(-1)
                val canDown = v.canScrollVertically(1)
                if (!canDown && delta >= FLING_DELTA_PX) bounce(v, MotionCurves.ELASTIC_BOUNCE_DP)
                else if (!canUp && delta <= -FLING_DELTA_PX) bounce(v, -MotionCurves.ELASTIC_BOUNCE_DP)
            }
        }
    }

    /**
     * Rubber-band: tergelincir sebesar `ampDp` (sudah bertanda arah) lalu spring balik.
     * Arah vertikal memakai translationY, horizontal translationX (baris Hub, chip).
     * Tidak melakukan apa-apa bila efek sebelumnya masih berjalan.
     */
    fun bounce(v: View, ampDp: Float, horizontal: Boolean = false) {
        if (Jelly.reducedMotion(v.context)) return
        val cur = if (horizontal) v.translationX else v.translationY
        if (cur != 0f) return // bounce masih berjalan
        val d = v.resources.displayMetrics.density
        val amp = ampDp * d
        val enter = android.animation.ValueAnimator.ofFloat(0f, amp)
            .setDuration(MotionCurves.DUR_ELASTIC_IN)
        enter.addUpdateListener { an ->
            if (horizontal) v.translationX = an.animatedValue as Float
            else v.translationY = an.animatedValue as Float
        }
        enter.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                Jelly.springBack(v)
            }
        })
        enter.start()
    }
}
