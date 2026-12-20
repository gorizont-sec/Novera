package com.novera.app.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import com.novera.app.R
import kotlin.math.min

/**
 * WavyBarDrawable (v0.9.16) — drawable progres BERGELOMBANG yang dipakai bersama oleh
 * [WavySeekBar] (seekbar yang bisa digeser) dan [WavyProgressBar] (progres baca-saja).
 *
 * - Track garis tipis; bagian terisi digambar sebagai gelombang emas.
 * - Hanya menggambar ulang garis; tidak memicu measure/layout.
 * - [phase] diubah animator (atau 0 saat gelombang diam / reduced motion).
 */
class WavyBarDrawable(private val ctx: Context) : Drawable() {

    var fraction: Float = 0f
    var phase: Float = 0f

    private val density = ctx.resources.displayMetrics.density
    private val amp = WavyProgress.amplitudePx(density)
    private val wavelength = WavyProgress.waveLengthPx(density)
    private val thickness = 5f * density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = thickness
        color = ContextCompat.getColor(ctx, R.color.border)
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = thickness
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = thickness * 2.4f
        color = ContextCompat.getColor(ctx, R.color.gold)
        alpha = 46
    }
    private val path = Path()
    private val pathGlow = Path()
    private val gold = ContextCompat.getColor(ctx, R.color.gold)
    private val goldLight = ContextCompat.getColor(ctx, R.color.splash_gold_light)

    override fun getIntrinsicHeight(): Int = (22 * density).toInt()

    override fun getIntrinsicWidth(): Int = 0

    override fun setAlpha(alpha: Int) { fill.alpha = alpha }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        fill.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT

    override fun setBounds(b: Rect) {
        super.setBounds(b)
        fill.shader = LinearGradient(
            b.left.toFloat(), 0f, b.right.coerceAtLeast(b.left + 1).toFloat(), 0f,
            gold, goldLight, Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val cy = b.exactCenterY().toFloat()

        canvas.drawLine(b.left + thickness / 2f, cy, b.right - thickness / 2f, cy, track)

        val filled = b.width() * fraction.coerceIn(0f, 1f)
        if (filled < thickness * 1.5f) return

        path.reset()
        pathGlow.reset()
        val step = min(6f * density, 2f)
        var x = thickness / 2f
        var first = true
        while (x <= filled - thickness / 2f) {
            val f = (x - thickness / 2f) / filled
            val off = WavyProgress.waveOffset(x, phase, amp, wavelength) * WavyProgress.taper(f)
            if (first) {
                path.moveTo(x, cy + off)
                pathGlow.moveTo(x, cy + off)
                first = false
            } else {
                path.lineTo(x, cy + off)
                pathGlow.lineTo(x, cy + off)
            }
            x += step
        }
        // Tutup tepat di ujung progres supaya ujung garis tidak "pecah".
        val endX = filled - thickness / 2f
        path.lineTo(endX, cy)
        pathGlow.lineTo(endX, cy)

        canvas.drawPath(pathGlow, glow)
        canvas.drawPath(path, fill)
    }
}
