package com.novera.app.ui.widget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.core.view.NestedScrollingParent3
import androidx.core.view.NestedScrollingParentHelper
import androidx.core.view.ViewCompat
import com.novera.app.util.Jelly
import com.novera.app.util.MotionCurves
import com.novera.app.util.PullRefreshState

/**
 * Pull-to-refresh khas Novera (v0.9.15 — indikator KHUSUS DI AREA HEADER).
 *
 * Perilaku:
 * 1. Saat ditarik: garis ∞ tergambar progresif di atas konten; konten bergeser
 *    mengikuti jari.
 * 2. Saat dilepas melewati ambang: indikator ∞ berputar DI TEMPAT (area header),
 *    konten bergeser ke bawah sejauh tinggi indikator sehingga indikator punya
 *    ruang sendiri dan tidak menimpa border kartu. TIDAK ada overlay tengah layar,
 *    jadi kartu yang sudah ada tetap terlihat.
 * 3. [stopRefreshing]: konten kembali ke tempatnya dengan SPRING halus
 *    (MotionCurves.DAMPING_JELLY) dan indikator memudar. Tidak ada layout shift.
 *
 * Gestur aman terhadap konten yang bisa digulir:
 * - Tarikan hanya dimulai bila konten TIDAK bisa digulir ke atas.
 * - Nested scroll: jarak tak terpakai anak (dyUnconsumed) dibaca, bukan sentuhan mentah.
 * - Hanya sentuhan (TYPE_TOUCH); fling tidak memicu tarikan.
 * - Ambang & reset dihitung [PullRefreshState] (diuji unit di JVM).
 *
 * Pemakaian:
 * ```
 * refresh.onRefresh = { muatUlang() }   // jangan sembunyikan konten lama
 * refresh.stopRefreshing()              // setelah data siap
 * ```
 */
class InfinityRefreshLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs), NestedScrollingParent3 {

    /** Dipanggil ketika tarikan melewati ambang dan jari dilepas. */
    var onRefresh: (() -> Unit)? = null

    private val indicator = NoveraInfinityLoaderView(context).apply { autoStart = false }

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val threshold = 110f * density

    /** Ruang khusus indikator di atas konten (tinggi ∞ + jarak). */
    private val reservePx = (48f + 20f) * density

    private val state = PullRefreshState(threshold)
    private val parentHelper = NestedScrollingParentHelper(this)

    private var downY = 0f

    /** Benar bila gerakan ini BOLEH menjadi tarikan (dimulai saat konten di puncak). */
    private var mayPull = false

    /** Benar bila parent sudah mengambil alih sentuhan sebagai tarikan. */
    private var dragActive = false

    private var settleAnimator: ValueAnimator? = null

    init {
        indicator.visibility = INVISIBLE
        indicator.alpha = 0f
        val size = (48 * density).toInt()
        val lp = LayoutParams(size, size, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        lp.topMargin = (10 * density).toInt()
        addView(indicator, lp)
    }

    // ------------------------------------------------------------- publik

    fun stopRefreshing() {
        if (!state.refreshing) {
            settleContent()
            return
        }
        state.finish()
        settleContent()
        indicator.animate().cancel()
        indicator.animate().alpha(0f).setDuration(180L).setListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (!state.refreshing) indicator.visibility = INVISIBLE
                indicator.stop()
            }
        }).start()
    }

    fun setRefreshing(value: Boolean) {
        if (value) {
            if (!state.refreshing) {
                state.setPull(threshold)
                state.release()
                beginLoading()
            }
        } else {
            stopRefreshing()
        }
    }

    val isRefreshing: Boolean get() = state.refreshing

    /** Progres tarik 0..1 (dipakai tes/telemetri UI). */
    val pullProgress: Float get() = state.progress

    // ------------------------------------------------------------- sentuh

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = ev.y
                dragActive = false
                mayPull = state.canStartPull(canChildScrollUp())
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!mayPull || state.refreshing) return false
                if (canChildScrollUp()) {   // konten bergulir naik: jangan curi gestur
                    mayPull = false
                    return false
                }
                val distance = ev.y - downY - touchSlop
                if (distance <= 0f) return false
                dragActive = true
                state.setPull(distance)
                render()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> mayPull = false
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = ev.y
                dragActive = false
                mayPull = state.canStartPull(canChildScrollUp())
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!mayPull || state.refreshing) return dragActive
                if (canChildScrollUp()) {
                    mayPull = false
                    return dragActive
                }
                state.setPull(ev.y - downY - touchSlop)
                dragActive = state.pullDistance > 0f
                render()
                return true
            }
            MotionEvent.ACTION_UP -> {
                finishDrag()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelDrag()
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    // ---------------------------------------------- nested scroll (RecyclerView)

    override fun onStartNestedScroll(child: View, target: View, axes: Int): Boolean =
        onStartNestedScroll(child, target, axes, ViewCompat.TYPE_TOUCH)

    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean {
        if (!isEnabled || type != ViewCompat.TYPE_TOUCH) return false
        if (axes and ViewCompat.SCROLL_AXIS_VERTICAL == 0) return false
        return !state.refreshing
    }

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int) {
        parentHelper.onNestedScrollAccepted(child, target, axes)
    }

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) {
        parentHelper.onNestedScrollAccepted(child, target, axes, type)
    }

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray) {
        // Tarikan tidak pernah mendahului scroll anak — gulir RecyclerView tetap utama.
    }

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) {
    }

    override fun onNestedFling(target: View, velocityX: Float, velocityY: Float, consumed: Boolean): Boolean = false

    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean = false

    override fun onStopNestedScroll(target: View) {
        parentHelper.onStopNestedScroll(target)
    }

    override fun onStopNestedScroll(target: View, type: Int) {
        parentHelper.onStopNestedScroll(target, type)
        if (type == ViewCompat.TYPE_TOUCH) finishDrag()
    }

    override fun onNestedScroll(
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int
    ) {
        onNestedScroll(target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, ViewCompat.TYPE_TOUCH)
    }

    override fun onNestedScroll(
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        type: Int
    ) {
    }

    override fun onNestedScroll(
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        type: Int,
        consumed: IntArray
    ) {
        if (type != ViewCompat.TYPE_TOUCH || !isEnabled) return
        if (state.refreshing) return
        // dyUnconsumed < 0 = konten sudah di puncak, jari masih menarik ke bawah.
        if (dyUnconsumed >= 0 || canChildScrollUp()) return
        if (!state.canStartPull(false)) return
        if (state.addPull((-dyUnconsumed).toFloat())) {
            consumed[1] += dyUnconsumed
            dragActive = true
            render()
        }
    }

    override fun getNestedScrollAxes(): Int = parentHelper.nestedScrollAxes

    // ------------------------------------------------------------- internal

    private fun finishDrag() {
        if (!dragActive && state.pullDistance <= 0f) {
            mayPull = false
            return
        }
        dragActive = false
        mayPull = false
        indicator.visibility = INVISIBLE
        indicator.alpha = 0f
        contentView()?.animate()?.translationY(0f)?.setDuration(150L)?.start()
        if (state.release()) beginLoading() else indicator.stop()
    }

    private fun cancelDrag() {
        dragActive = false
        mayPull = false
        state.reset()
        indicator.visibility = INVISIBLE
        indicator.alpha = 0f
        indicator.stop()
        contentView()?.animate()?.translationY(0f)?.setDuration(150L)?.start()
    }

    /**
     * Mulai muat ulang: indikator ∞ berputar di area header, konten turun sejauh
     * [reservePx] supaya indikator punya ruang sendiri (tidak menimpa kartu).
     */
    private fun beginLoading() {
        indicator.visibility = VISIBLE
        indicator.alpha = 1f
        indicator.start()
        contentView()?.animate()?.translationY(reservePx)?.setDuration(220L)?.start()
        onRefresh?.invoke()
    }

    /** Konten kembali dengan spring jelly (bukan potong mendadak). */
    private fun settleContent() {
        val content = contentView() ?: return
        settleAnimator?.cancel()
        if (Jelly.reducedMotion(context)) {
            content.translationY = 0f
            return
        }
        val from = content.translationY
        if (from == 0f) return
        val a = ValueAnimator.ofFloat(0f, 1f).setDuration(MotionCurves.DUR_ELASTIC)
        a.addUpdateListener {
            val p = MotionCurves.spring(it.animatedValue as Float, MotionCurves.DAMPING_JELLY)
            content.translationY = from * (1f - p)
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                content.translationY = 0f
            }
        })
        a.start()
        settleAnimator = a
    }

    private fun render() {
        if (state.refreshing) {
            indicator.visibility = VISIBLE
            indicator.alpha = 1f
            contentView()?.translationY = reservePx
            return
        }
        indicator.visibility = if (state.indicatorVisible) VISIBLE else INVISIBLE
        indicator.alpha = if (state.indicatorVisible) 1f else 0f
        indicator.setPullProgress(state.progress)
        // Tarik hanya menggeser konten sedikit (diredam), bukan sejauh jari.
        contentView()?.translationY = state.contentOffset
    }

    /** Anak pertama (di bawah indikator) = konten yang digeser. */
    private fun contentView(): View? {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child !== indicator) return child
        }
        return null
    }

    private fun canChildScrollUp(): Boolean {
        val content = contentView() ?: return false
        return content.canScrollVertically(-1)
    }

    override fun onDetachedFromWindow() {
        settleAnimator?.cancel()
        settleAnimator = null
        state.reset()
        dragActive = false
        mayPull = false
        indicator.stop()
        super.onDetachedFromWindow()
    }
}
