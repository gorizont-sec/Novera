package com.novera.app.util

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.novera.app.R
import kotlin.math.abs

/**
 * ElasticScroll (v0.9.14) — overscroll ELASTIS "jelly" Material 3 Expressive untuk
 * semua daftar/scroll Novera (lagu, album, artis, playlist, antrean, folder, cari,
 * Repo Sumber, Hub, layar novel).
 *
 * Dua lapis efek:
 * 1. TARIK (drag) — selama jari menarik di tepi daftar, konten benar-benar MEMANJANG
 *    mengikuti jarak tarik (scaleY/scaleX maks 10%, redaman rubber-band) plus geser
 *    kecil mengikuti jari. Hanya pipeline transformasi GPU: tanpa layout/measure.
 *    Di Android 12+ (API 31+) efek ini TIDAK dipasang karena Android sudah punya
 *    stretch overscroll native — memasang keduanya akan menggandakan regangan.
 * 2. LEPAS — saat jari diangkat, regangan kembali ke nol memakai spring
 *    [MotionCurves.DAMPING_JELLY] sehingga konten sedikit melewati posisi diam
 *    (menyusut sesaat) lalu memantul tenang: itulah rasa "jelly".
 * 3. FLING ke tepi (tanpa tarik) tetap mendapat bounce kecil [MotionCurves.ELASTIC_BOUNCE_DP]
 *    seperti v0.9.12; tidak dipicu bila tarik-lepas baru saja berjalan.
 *
 * Reduced motion (skala durasi animasi sistem = 0) -> tidak ada efek sama sekali.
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
        val horizontal = isHorizontal(rv.layoutManager)
        val stretch = PullStretch(rv, horizontal).also { it.attach() }
        var lastDx = 0
        var lastDy = 0
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                lastDx = dx; lastDy = dy
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) return
                // Tarik-lepas baru saja berjalan -> jangan tambah bounce kedua.
                if (stretch.isBusy()) { lastDx = 0; lastDy = 0; return }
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

    /**
     * Pasang tarik-elastis + bounce fling untuk keluarga ScrollView.
     * Bounce fling tetap memakai scroll-change karena scrollY hanya berubah saat fling.
     */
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
        PullStretch(v, axisX).attach()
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
        val enter = ValueAnimator.ofFloat(0f, amp)
            .setDuration(MotionCurves.DUR_ELASTIC_IN)
        enter.addUpdateListener { an ->
            if (horizontal) v.translationX = an.animatedValue as Float
            else v.translationY = an.animatedValue as Float
        }
        enter.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                Jelly.springBack(v)
            }
        })
        enter.start()
    }

    private fun isHorizontal(lm: RecyclerView.LayoutManager?): Boolean =
        (lm is LinearLayoutManager && lm.orientation == LinearLayoutManager.HORIZONTAL) ||
            (lm is StaggeredGridLayoutManager && lm.orientation == StaggeredGridLayoutManager.HORIZONTAL)

    /**
     * Pelacak tarik-jari di tepi daftar. TIDAK mengonsumsi sentuhan (listener selalu
     * `return false`) sehingga scroll, fling, klik, dan long-press tetap normal.
     *
     * `pull > 0` = menarik ke AWAL (atas/kiri); `pull < 0` = ke AKHIR (bawah/kanan).
     * Pivot regangan diletakkan di tepi yang ditarik supaya tepi itu diam dan konten
     * memanjang ke dalam layar — persis rasa stretch overscroll M3.
     */
    private class PullStretch(
        private val v: View,
        private val horizontal: Boolean
    ) {
        private val density = v.resources.displayMetrics.density
        private var last = 0f
        private var pull = 0f
        private var anim: ValueAnimator? = null

        fun attach() {
            if (v.getTag(R.id.tag_fx_stretch) == true) return
            v.setTag(R.id.tag_fx_stretch, true)
            v.setOnTouchListener { _, ev ->
                handle(ev)
                false // TIDAK dikonsumsi
            }
            v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {}
                override fun onViewDetachedFromWindow(view: View) {
                    anim?.cancel(); anim = null
                    pull = 0f
                    rest()
                }
            })
        }

        /** true bila tarik sedang berjalan atau pantulan lepas belum selesai. */
        fun isBusy(): Boolean = anim?.isRunning == true || abs(pull) > 1f

        private fun handle(ev: MotionEvent) {
            val pos = if (horizontal) ev.rawX else ev.rawY
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    last = pos
                    anim?.cancel(); anim = null
                    // Sentuhan baru saat pantulan belum selesai: kembali ke posisi diam.
                    if (pull != 0f) { pull = 0f; rest() }
                }
                MotionEvent.ACTION_MOVE -> {
                    val delta = pos - last
                    last = pos
                    if (delta == 0f) return
                    val canStart = if (horizontal) v.canScrollHorizontally(-1) else v.canScrollVertically(-1)
                    val canEnd = if (horizontal) v.canScrollHorizontally(1) else v.canScrollVertically(1)
                    if (delta > 0f) {
                        // Tarik ke awal: hanya bisa menegang bila daftar sudah di awal.
                        pull = if (canStart) 0f else (pull + delta).coerceAtLeast(0f)
                    } else {
                        pull = if (canEnd) 0f else (pull + delta).coerceAtMost(0f)
                    }
                    transform(pull)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> springBack()
            }
        }

        private fun transform(pullPx: Float) {
            val mag = abs(pullPx)
            val grow = MotionCurves.stretchScale(mag, density)
            val shift = MotionCurves.stretchShift(mag, density)
            val sign = if (pullPx >= 0f) 1f else -1f
            if (horizontal) {
                v.pivotX = if (sign > 0f) 0f else v.width.toFloat()
                v.pivotY = v.height / 2f
                v.scaleX = 1f + grow
                v.translationX = shift * sign
            } else {
                v.pivotY = if (sign > 0f) 0f else v.height.toFloat()
                v.pivotX = v.width / 2f
                v.scaleY = 1f + grow
                v.translationY = shift * sign
            }
        }

        /**
         * Lepas jari: regangan + geser kembali ke nol dengan spring jelly.
         * Kurva spring melewati 1 (overshoot), jadi sesaat konten MENYUSUT di bawah
         * ukuran aslinya lalu memantul tenang — rasa "pantulan" yang diminta.
         */
        private fun springBack() {
            val p0 = pull
            pull = 0f
            val mag = abs(p0)
            val grow0 = MotionCurves.stretchScale(mag, density)
            val shift0 = MotionCurves.stretchShift(mag, density)
            if (grow0 <= 0f && shift0 <= 0f) {
                rest()
                return
            }
            val sign = if (p0 >= 0f) 1f else -1f
            val a = ValueAnimator.ofFloat(0f, 1f)
                .setDuration(MotionCurves.DUR_STRETCH_OUT)
            a.addUpdateListener { an ->
                val remain = 1f - MotionCurves.spring(
                    an.animatedValue as Float, MotionCurves.DAMPING_JELLY)
                val grow = grow0 * remain
                val shift = shift0 * remain
                if (horizontal) {
                    v.scaleX = 1f + grow
                    v.translationX = shift * sign
                } else {
                    v.scaleY = 1f + grow
                    v.translationY = shift * sign
                }
            }
            a.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (anim === animation) anim = null
                    rest()
                }
            })
            anim = a
            a.start()
        }

        private fun rest() {
            if (horizontal) {
                v.scaleX = 1f
                v.translationX = 0f
            } else {
                v.scaleY = 1f
                v.translationY = 0f
            }
        }
    }
}
