package com.novera.app.ui.stats

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.novera.app.R
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * ParticlesView (v0.9.33) — partikel glow Warm Gold lembut untuk slide pembuka Recap.
 *
 * Partikel bergerak naik perlahan + berkelip (sinus) — hanya `Canvas.invalidate`
 * ringan; berhenti otomatis saat View dilepas dari jendela.
 */
class ParticlesView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private class P(var x: Float, var y: Float, val speed: Float, val radius: Float, val phase: Float)

    private val particles = mutableListOf<P>()
    private var frame = 0L
    private var running = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    init {
        val rnd = Random(20261226)
        repeat(28) {
            particles.add(P(
                x = rnd.nextFloat(),
                y = rnd.nextFloat(),
                speed = 0.0012f + rnd.nextFloat() * 0.0022f,
                radius = (1.5f + rnd.nextFloat() * 3.2f) * resources.displayMetrics.density,
                phase = rnd.nextFloat() * 6.28f
            ))
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        running = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!running) return
        val gold = context.getColor(R.color.gold)
        frame++
        for (p in particles) {
            p.y -= p.speed
            if (p.y < -0.02f) p.y = 1.02f
            val twinkle = (0.45f + 0.55f * abs(sin(frame / 42f + p.phase)))
            paint.color = (((twinkle * 190).toInt()) shl 24) or (gold and 0x00FFFFFF)
            val x = (p.x + 0.02f * sin(frame / 120f + p.phase)) * width
            canvas.drawCircle(x, p.y * height, p.radius * (0.8f + twinkle * 0.4f), paint)
        }
        postInvalidateOnAnimation()
    }
}
