package com.novera.app.ui.stats

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import com.novera.app.R
import com.novera.app.util.Ext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * LineChartView (v0.9.33) — grafik garis/area murni Kotlin `Canvas`.
 *
 * - Kurva halus (cubic bezier) + gradasi transparan Warm Gold di bawah kurva.
 * - **Path progress animation**: garis tergambar mengalir kiri→kanan mengikuti data nyata.
 * - **Geser horizontal**: hari-hari sebelumnya bisa dilihat bebas (drag + fling).
 * - **Tooltip interaktif**: tap titik → tanggal, jumlah hari itu, dan delta vs hari sebelumnya.
 */
class LineChartView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    data class Pt(val date: String, val label: String, val value: Int, val delta: Int)

    private val pts = mutableListOf<Pt>()
    private var progress = 1f
    private var anim: ValueAnimator? = null
    private var tooltipIndex = -1

    private val scroller = OverScroller(context)
    private var scrollX = 0f
    private var contentWidth = 0f
    private var maxScroll = 0f
    private var dragStartX = 0f
    private var dragStartScroll = 0f
    private var dragging = false
    private val touchSlop = 24f

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f
        strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f }
    private val tooltipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tooltipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 28f }

    private val linePath = Path()
    private val dstPath = Path()
    private val fillPath = Path()
    private val measure = PathMeasure()
    private val bubbleRect = RectF()
    private val posTan = FloatArray(2)

    /** Format angka untuk tooltip (dari Activity: Ext.fmt + satuan). */
    var formatValue: (Int) -> String = { Ext.fmt(it) }

    private var gold = 0
    private var textPrimary = 0
    private var textTertiary = 0
    private var surfaceLine = 0
    private var bubbleBg = 0

    init {
        gold = context.getColor(R.color.gold)
        textPrimary = context.getColor(R.color.text_primary)
        textTertiary = context.getColor(R.color.text_tertiary)
        surfaceLine = context.getColor(R.color.surface_3)
        bubbleBg = context.getColor(R.color.surface_3)
        labelPaint.color = textTertiary
        tooltipTextPaint.color = textPrimary
        linePaint.color = gold
        dotPaint.color = gold
        dotRingPaint.color = gold
        gridPaint.color = surfaceLine
    }

    private fun blend(c: Int, alpha: Float): Int =
        (((alpha * 255).toInt().coerceIn(0, 255)) shl 24) or (c and 0x00FFFFFF)

    fun setData(points: List<Pt>, animate: Boolean = true) {
        pts.clear(); pts.addAll(points)
        tooltipIndex = -1
        anim?.cancel()
        if (animate && pts.size > 1) {
            progress = 0f
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 950L
                interpolator = DecelerateInterpolator()
                addUpdateListener { progress = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            progress = 1f
        }
        // Tampilkan hari TERBARU dulu; geser ke kiri untuk hari-hari sebelumnya.
        post {
            computeBounds()
            scrollX = maxScroll
            invalidate()
        }
        invalidate()
    }

    override fun onDetachedFromWindow() { anim?.cancel(); anim = null; super.onDetachedFromWindow() }

    private fun chartWidth(): Float = (width - paddingLeft - paddingRight).coerceAtLeast(1).toFloat()
    private fun step(): Float = 120f * resources.displayMetrics.density
    private fun visibleCount(): Int = ceil(chartWidth() / step()).toInt().coerceAtLeast(2)

    private fun computeBounds() {
        contentWidth = pts.size * step()
        maxScroll = max(0f, contentWidth - chartWidth())
    }

    // ------------------------------------------------------------ sentuhan

    private fun pointAt(x: Float, y: Float): Int {
        if (pts.isEmpty()) return -1
        var best = -1; var bestD = Float.MAX_VALUE
        for (i in pts.indices) {
            val px = xFor(i)
            if (px < paddingLeft - 60 || px > width + 60) continue
            val d = abs(px - x) + abs(yFor(i) - y) * 0.6f
            if (d < bestD) { bestD = d; best = i }
        }
        return if (bestD < 200f) best else -1
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                dragStartX = event.x; dragStartScroll = scrollX; dragging = false
                scroller.abortAnimation()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - dragStartX
                if (!dragging && abs(dx) > touchSlop) { dragging = true; tooltipIndex = -1 }
                if (dragging) {
                    scrollX = (dragStartScroll - dx).coerceIn(0f, maxScroll)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (!dragging) {
                    val idx = pointAt(event.x, event.y)
                    tooltipIndex = if (tooltipIndex == idx) -1 else idx
                    invalidate()
                } else {
                    val velocity = scroller.currVelocity
                    scroller.fling(scrollX.toInt(), 0, (-velocity).toInt().coerceIn(-8000, 8000), 0,
                        0, maxScroll.toInt(), 0, 0)
                    postInvalidateOnAnimation()
                }
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                dragging = false
            }
        }
        return true
    }

    // ------------------------------------------------------------ gambar

    private fun xFor(i: Int): Float = paddingLeft + i * step() + step() / 2 - scrollX

    private fun yFor(i: Int): Float {
        val top = paddingTop + 46f * resources.displayMetrics.density
        val bottom = height - paddingBottom - 64f * resources.displayMetrics.density
        val maxV = pts.maxOfOrNull { it.value } ?: 1
        val minV = min(0, pts.minOfOrNull { it.value } ?: 0)
        val range = (maxV - minV).coerceAtLeast(1)
        val h = bottom - top
        return bottom - ((pts[i].value - minV).toFloat() / range) * h
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pts.isEmpty() || width == 0) return
        computeBounds()
        if (!scroller.isFinished && scroller.computeScrollOffset()) {
            scrollX = scroller.currX.toFloat().coerceIn(0f, maxScroll)
            postInvalidateOnAnimation()
        }

        val top = paddingTop + 46f * resources.displayMetrics.density
        val bottom = height - paddingBottom - 64f * resources.displayMetrics.density

        // --- garis bantu + label sumbu Y (3 tingkat) ---
        val maxV = pts.maxOfOrNull { it.value } ?: 1
        for (k in 0..2) {
            val y = bottom - (bottom - top) * k / 2f
            canvas.drawLine(paddingLeft.toFloat(), y, (width - paddingRight).toFloat(), y, gridPaint)
            if (k > 0) canvas.drawText(shortNum(maxV * k / 2), paddingLeft + dp(4).toFloat(), y - dp(4), labelPaint)
        }

        if (pts.size >= 2) {
            // --- kurva bezier halus ---
            linePath.reset()
            var prevX = xFor(0); var prevY = yFor(0)
            linePath.moveTo(prevX, prevY)
            for (i in 1 until pts.size) {
                val x = xFor(i); val y = yFor(i)
                val cx = (prevX + x) / 2
                linePath.cubicTo(cx, prevY, cx, y, x, y)
                prevX = x; prevY = y
            }
            measure.setPath(linePath, false)
            val fullLen = measure.length
            if (fullLen > 0 && progress < 1f) {
                dstPath.reset()
                measure.getSegment(0f, fullLen * progress.coerceIn(0f, 1f), dstPath, true)
            } else {
                dstPath.set(linePath)
            }

            // --- gradasi emas di bawah kurva ---
            fillPaint.shader = LinearGradient(
                0f, top, 0f, bottom,
                blend(gold, 0.42f), blend(gold, 0.02f), Shader.TileMode.CLAMP
            )
            measure.getPosTan(fullLen * progress.coerceIn(0f, 1f), posTan, null)
            fillPath.set(dstPath)
            fillPath.lineTo(posTan[0], bottom)
            fillPath.lineTo(xFor(0), bottom)
            fillPath.close()
            canvas.save()
            canvas.clipRect(paddingLeft.toFloat(), 0f, width - paddingRight.toFloat(), height.toFloat())
            canvas.drawPath(fillPath, fillPaint)
            canvas.drawPath(dstPath, linePaint)

            // --- titik data ---
            for (i in pts.indices) {
                val x = xFor(i)
                if (x < paddingLeft - dp(8) || x > width + dp(8)) continue
                dotPaint.color = gold
                canvas.drawCircle(x, yFor(i), dp(if (i == tooltipIndex) 5f else 2.8f), dotPaint)
                if (i == tooltipIndex) {
                    dotRingPaint.color = blend(gold, 0.5f)
                    canvas.drawCircle(x, yFor(i), dp(9f), dotRingPaint)
                }
            }
            canvas.restore()
        } else if (pts.size == 1) {
            dotPaint.color = gold
            canvas.drawCircle(xFor(0), yFor(0), dp(4f), dotPaint)
        }

        // --- label tanggal di sumbu X ---
        val every = ceil(pts.size / visibleCount().toFloat()).toInt().coerceAtLeast(1)
        for (i in pts.indices step every) {
            val x = xFor(i)
            if (x < paddingLeft || x > width - paddingRight - dp(28)) continue
            canvas.drawText(pts[i].label, x - dp(16), (height - paddingBottom - dp(12)).toFloat(), labelPaint)
        }

        // --- tooltip ---
        if (tooltipIndex in pts.indices) drawTooltip(canvas, tooltipIndex)
    }

    private fun drawTooltip(canvas: Canvas, i: Int) {
        val p = pts[i]
        val x = xFor(i).coerceIn(paddingLeft + dp(80), width - paddingRight - dp(80))
        val y = (yFor(i) - dp(18)).coerceAtLeast(paddingTop + dp(66))
        val deltaTxt = if (p.delta != 0) (if (p.delta > 0) "  +" else "  −") + Ext.fmt(abs(p.delta)) else ""
        val text1 = p.date
        val text2 = formatValue(p.value) + deltaTxt
        val w = max(tooltipTextPaint.measureText(text1), tooltipTextPaint.measureText(text2)) + dp(24)
        val h = dp(60)
        val px = x.coerceIn(paddingLeft + w / 2, width - paddingRight - w / 2)
        bubbleRect.set(px - w / 2, y - h, px + w / 2, y - dp(4))
        tooltipPaint.color = bubbleBg
        canvas.drawRoundRect(bubbleRect, dp(10), dp(10), tooltipPaint)
        val tri = Path().apply {
            moveTo(xFor(i).coerceIn(bubbleRect.left + dp(8), bubbleRect.right - dp(8)) - dp(6), bubbleRect.bottom)
            lineTo(xFor(i).coerceIn(bubbleRect.left + dp(8), bubbleRect.right - dp(8)) + dp(6), bubbleRect.bottom)
            lineTo(xFor(i).coerceIn(bubbleRect.left + dp(8), bubbleRect.right - dp(8)), bubbleRect.bottom + dp(7))
            close()
        }
        canvas.drawPath(tri, tooltipPaint)
        tooltipTextPaint.color = context.getColor(R.color.gold_strong)
        canvas.drawText(text1, px - tooltipTextPaint.measureText(text1) / 2, bubbleRect.top + dp(19), tooltipTextPaint)
        tooltipTextPaint.color = textPrimary
        canvas.drawText(text2, px - tooltipTextPaint.measureText(text2) / 2, bubbleRect.bottom - dp(12), tooltipTextPaint)
    }

    private fun shortNum(v: Int): String = when {
        v >= 1_000_000 -> String.format("%.1fjt", v / 1_000_000.0)
        v >= 1_000 -> String.format("%.1frb", v / 1_000.0)
        else -> v.toString()
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun dp(v: Int) = v * resources.displayMetrics.density
}
