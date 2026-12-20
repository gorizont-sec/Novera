package com.novera.app.util

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.appcompat.widget.AppCompatSeekBar

/**
 * WavySeekBar (v0.9.15) — seekbar Novera dengan indikator progres BERGELOMBANG halus.
 *
 * - Track tetap garis tipis; bagian yang sudah terisi digambar sebagai gelombang emas
 *   yang bergerak pelan selama media diputar ([setWaveRunning]).
 * - Hanya menggambar ulang area seekbar (garis 5dp); tidak mengubah layout, tidak
 *   memicu measure → aman untuk 60-120fps dan tidak membuat konten bergeser.
 * - Menghormati "kurangi gerakan": bila skala animasi sistem = 0, gelombang tetap
 *   tampil tetapi DIAM (tanpa ValueAnimator).
 * - Thumb, level, dan perilaku seek tidak berubah — semua API SeekBar tetap dipakai.
 */
class WavySeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatSeekBar(context, attrs) {

    private val wave = WavyBarDrawable(context)
    private var animator: ValueAnimator? = null
    private var running = false

    init {
        progressDrawable = wave
        splitTrack = false
        minimumHeight = dp(24)
    }

    /** Nyalakan gelombang (mis. saat lagu diputar) atau hentikan (diam). */
    fun setWaveRunning(active: Boolean) {
        running = active && !Jelly.reducedMotion(context)
        if (!running) {
            animator?.cancel()
            animator?.removeAllUpdateListeners()
            animator = null
            wave.invalidateSelf()
            return
        }
        if (animator != null) return
        val a = ValueAnimator.ofFloat(0f, WavyProgress.PERIOD_MS.toFloat()).apply {
            duration = WavyProgress.PERIOD_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                wave.phase = WavyProgress.phaseFor((it.animatedValue as Float).toLong())
                wave.invalidateSelf()
            }
        }
        a.start()
        animator = a
    }

    val isWaveRunning: Boolean get() = running

    override fun onDraw(canvas: Canvas) {
        val m = max
        wave.fraction = if (m > 0) progress.toFloat() / m else 0f
        super.onDraw(canvas)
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
