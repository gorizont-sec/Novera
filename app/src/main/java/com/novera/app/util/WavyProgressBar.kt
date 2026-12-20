package com.novera.app.util

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * WavyProgressBar (v0.9.16) — progres BACA-SAJA bergelombang untuk unduhan
 * (dialog pembaruan APK, unduh album). Tidak bisa digeser dan tidak menerima sentuhan,
 * jadi aman dipakai sebagai indikator di dialog/sheet mana pun.
 *
 * - Hanya properti gambar (Canvas + ValueAnimator fase) — tidak ada layout shift.
 * - Reduced motion: gelombang tetap tampil tetapi DIAM (tanpa animator).
 */
class WavyProgressBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val bar = WavyBarDrawable(context)
    private var animator: ValueAnimator? = null
    private var running = false

    /** Nilai progres 0..[max] (sama seperti ProgressBar). */
    var progress: Int = 0
        set(value) {
            field = value.coerceIn(0, max)
            bar.fraction = if (max > 0) field.toFloat() / max else 0f
            invalidate()
        }

    var max: Int = 100

    init {
        minimumHeight = dp(24)
        isClickable = false
        isFocusable = false
    }

    /** Nyalakan gelombang saat unduhan berjalan; hentikan saat selesai/gagal. */
    fun setWaveRunning(active: Boolean) {
        running = active && !Jelly.reducedMotion(context)
        if (!running) {
            animator?.cancel()
            animator?.removeAllUpdateListeners()
            animator = null
            bar.invalidateSelf()
            return
        }
        if (animator != null) return
        val a = ValueAnimator.ofFloat(0f, WavyProgress.PERIOD_MS.toFloat()).apply {
            duration = WavyProgress.PERIOD_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                bar.phase = WavyProgress.phaseFor((it.animatedValue as Float).toLong())
                bar.invalidateSelf()
            }
        }
        a.start()
        animator = a
    }

    val isWaveRunning: Boolean get() = running

    override fun onDraw(canvas: Canvas) {
        bar.fraction = if (max > 0) progress.toFloat() / max else 0f
        bar.setBounds(0, 0, width, height)
        bar.draw(canvas)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) animator?.pause()
        else if (animator != null) animator?.resume()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        running = false
        super.onDetachedFromWindow()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
