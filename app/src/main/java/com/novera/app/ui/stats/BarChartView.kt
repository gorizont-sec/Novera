package com.novera.app.ui.stats

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.novera.app.R
import com.novera.app.util.Ext
import kotlin.math.abs

/**
 * BarChartView (v0.9.34) — grafik batang murni Kotlin `Canvas`.
 *
 * - **Staggered grow**: batang naik satu per satu dari bawah ke atas (decelerate).
 * - Sudut atas membulat; batang terisi tertinggi disorot Warm Gold terang.
 * - **maxBarWidth (v0.9.34)**: batang dibatasi [MAX_BAR_DP] dan tetap di tengah
 *   slotnya — memperbaiki "1 balok kuning raksasa super lebar" saat data hanya
 *   1–2 item.
 * - Tap batang → tooltip angka detail + callback [onBarTap] (membuka bab terkait).
 */
class BarChartView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    data class Bar(val id: String, val label: String, val value: Int)

    companion object {
        /** Lebar maksimum satu batang (dp) — murni angka, mudah diuji. */
        const val MAX_BAR_DP = 36f
        const val MIN_BAR_DP = 6f
        const val BAR_GAP_DP = 12f
    }

    private val bars = mutableListOf<Bar>()
    private var progress = 1f
    private var anim: ValueAnimator? = null
    private var tooltipIndex = -1

    /** Dipanggil saat pengguna men-tap satu batang (indeks + data). */
    var onBarTap: ((Int, Bar) -> Unit)? = null
    var formatValue: (Int) -> String = { Ext.fmt(it) }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f }
    private val tooltipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tooltipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 28f }
    private val barRect = RectF()
    private val cornerPath = Path()

    private var gold = 0
    private var goldDim = 0
    private var textPrimary = 0
    private var textTertiary = 0
    private var bubbleBg = 0

    init {
        gold = context.getColor(R.color.gold)
        goldDim = context.getColor(R.color.surface_3)
        textPrimary = context.getColor(R.color.text_primary)
        textTertiary = context.getColor(R.color.text_tertiary)
        bubbleBg = context.getColor(R.color.surface_3)
        labelPaint.color = textTertiary
        tooltipTextPaint.color = textPrimary
    }

    private fun blend(c: Int, alpha: Float): Int =
        (((alpha * 255).toInt().coerceIn(0, 255)) shl 24) or (c and 0x00FFFFFF)

    fun setData(items: List<Bar>, animate: Boolean = true) {
        bars.clear(); bars.addAll(items)
        tooltipIndex = -1
        anim?.cancel()
        if (animate && bars.isNotEmpty()) {
            progress = 0f
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = (700L + bars.size * 60L).coerceAtMost(1400L)
                interpolator = DecelerateInterpolator()
                addUpdateListener { progress = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            progress = 1f
        }
        invalidate()
    }

    override fun onDetachedFromWindow() { anim?.cancel(); anim = null; super.onDetachedFromWindow() }

    private fun barProgress(i: Int): Float {
        // Jendela tumbuh per batang: batang ke-i mulai sedikit setelah batang sebelumnya.
        val stagger = 0.75f / bars.size.coerceAtLeast(1)
        val start = i * stagger
        val local = ((progress - start) / (1f - start.coerceAtLeast(0.0001f))).coerceIn(0f, 1f)
        return local
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_UP -> {
                val idx = barAt(event.x)
                if (idx >= 0) {
                    tooltipIndex = if (tooltipIndex == idx) -1 else idx
                    invalidate()
                    onBarTap?.invoke(idx, bars[idx])
                } else {
                    tooltipIndex = -1; invalidate()
                }
            }
        }
        return true
    }

    private fun barAt(x: Float): Int {
        if (bars.isEmpty() || width == 0) return -1
        val gap = dp(10f)
        val slot = (width - paddingLeft - paddingRight).toFloat() / bars.size
        val i = ((x - paddingLeft) / slot).toInt()
        if (i !in bars.indices) return -1
        val cx = paddingLeft + slot * i + slot / 2
        return if (abs(x - cx) <= slot / 2 + gap) i else -1
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bars.isEmpty() || width == 0) return
        val slot = (width - paddingLeft - paddingRight).toFloat() / bars.size
        // v0.9.34 FIX: balok raksasa saat data 1–2 item — batang dibatasi lebar
        // maksimum dan tetap diposisikan di TENGAH slotnya (proporsional & rapi).
        val barW = (slot - dp(BAR_GAP_DP)).coerceAtMost(dp(MAX_BAR_DP)).coerceAtLeast(dp(MIN_BAR_DP))
        val maxV = bars.maxOf { it.value }.coerceAtLeast(1)
        val bottom = height - paddingBottom - 56f * resources.displayMetrics.density
        val topMax = paddingTop + 44f * resources.displayMetrics.density
        val maxIdx = bars.indices.maxByOrNull { bars[it].value } ?: 0

        for (i in bars.indices) {
            val p = barProgress(i)
            if (p <= 0f) continue
            val x = paddingLeft + slot * i + (slot - barW) / 2
            val h = ((bars[i].value.toFloat() / maxV) * (bottom - topMax)) * p
            if (h < dp(2f)) continue
            barRect.set(x, bottom - h, x + barW, bottom)
            barPaint.color = if (i == maxIdx) gold else blend(goldDim, 0.55f)
            drawRoundedTopBar(canvas, barRect, dp(7f))
        }

        // label di bawah batang (sesekali agar tidak bertabrakan)
        val every = ceilFloat(bars.size.toFloat() / ((width - paddingLeft - paddingRight) / (58f * resources.displayMetrics.density)).coerceAtLeast(2f))
        var k = 0
        for (i in bars.indices) {
            if (k % every.toInt().coerceAtLeast(1) != 0) { k++; continue }
            k++
            val cx = paddingLeft + slot * i + slot / 2
            if (cx < paddingLeft || cx > width - paddingRight) continue
            val label = bars[i].label
            canvas.drawText(label, cx - labelPaint.measureText(label) / 2,
                (height - paddingBottom - dp(14)).toFloat(), labelPaint)
        }

        if (tooltipIndex in bars.indices) drawTooltip(canvas, tooltipIndex, slot)
    }

    private fun ceilFloat(v: Float): Float = kotlin.math.ceil(v)

    private fun drawRoundedTopBar(canvas: Canvas, r: RectF, radius: Float) {
        cornerPath.reset()
        val rad = radius.coerceAtMost(r.width() / 2).coerceAtMost(r.height())
        cornerPath.moveTo(r.left, r.bottom)
        cornerPath.lineTo(r.left, r.top + rad)
        cornerPath.quadTo(r.left, r.top, r.left + rad, r.top)
        cornerPath.lineTo(r.right - rad, r.top)
        cornerPath.quadTo(r.right, r.top, r.right, r.top + rad)
        cornerPath.lineTo(r.right, r.bottom)
        cornerPath.close()
        canvas.drawPath(cornerPath, barPaint)
    }

    private fun drawTooltip(canvas: Canvas, i: Int, slot: Float) {
        val b = bars[i]
        val cx = paddingLeft + slot * i + slot / 2
        val text = formatValue(b.value)
        val w = tooltipTextPaint.measureText(text) + dp(20)
        val h = dp(38)
        val px = cx.coerceIn(paddingLeft + w / 2, width - paddingRight - w / 2)
        val y = paddingTop + dp(6)
        tooltipPaint.color = bubbleBg
        canvas.drawRoundRect(RectF(px - w / 2, y, px + w / 2, y + h), dp(9), dp(9), tooltipPaint)
        tooltipTextPaint.color = textPrimary
        canvas.drawText(text, px - tooltipTextPaint.measureText(text) / 2, y + h / 2 + dp(9), tooltipTextPaint)
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun dp(v: Int) = v * resources.displayMetrics.density
}
