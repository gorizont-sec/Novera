package com.novera.app.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.novera.app.R
import com.novera.app.util.Jelly
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Loader tunggal Novera: simbol Infinity (∞) yang digambar dengan Canvas + Path +
 * PathMeasure. Dua segmen cahaya (emas #F5C767 dan cyan kosmik #60C5F1) saling
 * kejar-kejaran di sepanjang angka delapan, memanjang lalu terlepas dan menyatu
 * kembali, dianimasikan 60fps dengan satu ValueAnimator.
 *
 * Dua mode:
 *  - [start] / [stop]     : segmen berputar tanpa henti (loading di tengah layar).
 *  - [setPullProgress]    : garis ∞ tergambar progresif mengikuti jarak tarikan
 *                           (indikator pull-to-refresh).
 */
class NoveraInfinityLoaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** Mulai otomatis saat view terpasang (dipakai di XML). Matikan untuk mode tarik. */
    var autoStart: Boolean = true

    private val path = Path()
    private val measure = PathMeasure()
    private val segment = Path()

    private val gold = ContextCompat.getColor(context, R.color.splash_gold)
    private val goldLight = ContextCompat.getColor(context, R.color.splash_gold_light)
    private val cyan = ContextCompat.getColor(context, R.color.splash_cyan)
    private val white = ContextCompat.getColor(context, R.color.splash_star_white)

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = gold
    }
    private val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val cyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var animator: ValueAnimator? = null
    private var running = false
    private var pullMode = false
    private var pullProgress = 1f
    private var phase = 0f
    private var pathLength = 0f

    init {
        contentDescription = context.getString(R.string.cd_loading)
    }

    // ---------------------------------------------------------------- publik

    fun start() {
        if (running) return
        // v0.9.16: hormati "kurangi gerakan" — ∞ tetap tampil, tetapi tidak berputar.
        if (Jelly.reducedMotion(context)) {
            pullMode = false
            invalidate()
            return
        }
        running = true
        pullMode = false
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
        }
        animator?.start()
    }

    fun stop() {
        running = false
        animator?.cancel()
        animator = null
        invalidate()
    }

    /** Mode indikator tarik: ∞ tergambar sebagian sesuai [progress] 0..1. */
    fun setPullProgress(progress: Float) {
        animator?.cancel()
        animator = null
        running = false
        pullMode = true
        pullProgress = progress.coerceIn(0f, 1f)
        invalidate()
    }

    val isRunning: Boolean get() = running

    // ---------------------------------------------------------------- ukuran

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        buildPath(w.toFloat(), h.toFloat())
    }

    /**
     * Lemniskat Gerono yang SIMETRIS: x = cx + ampX·cos t, y = cy + ampY·sin t·cos t.
     *
     * - Lebar = 2·ampX (dipusatkan), tinggi puncak-ke-puncak = ampY.
     * - ampY dibatasi 0,5·lebar dan 0,84·tinggi view → bentuk ∞ selalu rapi di tengah,
     *   tidak gepeng/terpotong, dan kedua cuping kiri-kanan sama besar.
     */
    private fun buildPath(w: Float, h: Float) {
        path.reset()
        if (w <= 0f || h <= 0f) {
            pathLength = 0f
            return
        }
        val cx = w / 2f
        val cy = h / 2f
        val ampX = w * 0.42f
        val ampY = min(w * 0.42f, h * 0.84f)
        val steps = 240
        for (i in 0..steps) {
            val t = i * TAU / steps
            val x = cx + ampX * cos(t)
            val y = cy + ampY * sin(t) * cos(t)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        measure.setPath(path, false)
        pathLength = measure.length

        val stroke = min(w, h) * 0.10f
        trackPaint.strokeWidth = stroke
        goldPaint.strokeWidth = stroke
        cyanPaint.strokeWidth = stroke
        goldPaint.shader = LinearGradient(0f, 0f, w, h, gold, goldLight, Shader.TileMode.CLAMP)
        cyanPaint.shader = LinearGradient(0f, 0f, w, h, cyan, white, Shader.TileMode.CLAMP)
    }

    // ---------------------------------------------------------------- gambar

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pathLength <= 0f) return

        if (pullMode) {
            trackPaint.alpha = 55
            canvas.drawPath(path, trackPaint)
            if (pullProgress > 0f) {
                segment.reset()
                if (measure.getSegment(0f, pathLength * pullProgress, segment, true)) {
                    goldPaint.alpha = 255
                    canvas.drawPath(segment, goldPaint)
                }
            }
            return
        }

        if (!running) return

        trackPaint.alpha = 34
        canvas.drawPath(path, trackPaint)

        // Panjang segmen bernapas: memanjang, terlepas, lalu menyatu kembali.
        val segLen = pathLength * (0.20f + 0.10f * sin(TAU * phase * 2f))
        goldPaint.alpha = 255
        cyanPaint.alpha = 235
        drawArc(canvas, phase * pathLength, segLen, goldPaint)
        drawArc(canvas, phase * pathLength + pathLength * 0.5f, segLen, cyanPaint)
    }

    private fun drawArc(canvas: Canvas, startRaw: Float, len: Float, paint: Paint) {
        var start = startRaw % pathLength
        if (start < 0f) start += pathLength
        segment.reset()
        if (start + len <= pathLength) {
            if (measure.getSegment(start, start + len, segment, true)) canvas.drawPath(segment, paint)
            return
        }
        // Bungkus ujung jalur: gambar dua potong agar tidak ada garis lurus palsu.
        if (measure.getSegment(start, pathLength, segment, true)) canvas.drawPath(segment, paint)
        segment.reset()
        val rest = start + len - pathLength
        if (rest > 0f && measure.getSegment(0f, rest, segment, true)) canvas.drawPath(segment, paint)
    }

    // ---------------------------------------------------------------- siklus

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (autoStart) start()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) {
            animator?.pause()
        } else if (running) {
            animator?.resume()
        }
    }

    private companion object {
        val TAU = (2 * PI).toFloat()
    }
}
