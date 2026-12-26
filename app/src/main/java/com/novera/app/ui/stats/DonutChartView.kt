package com.novera.app.ui.stats

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.novera.app.R
import com.novera.app.util.Ext
import kotlin.math.atan2
import kotlin.math.min

/**
 * DonutChartView (v0.9.33) — grafik lingkaran donat murni Kotlin `Canvas`.
 *
 * - **Sweep animation**: busur tiap irisan terisi berurutan halus.
 * - Bagian tengah menampilkan total & persentase irisan yang sedang dipilih.
 * - Tap irisan (hitung sudut dari pusat) atau panggil [setSelected] dari legenda →
 *   irisan "pop" (radius meluas) + callback [onSelect].
 */
class DonutChartView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    data class Slice(val id: String, val label: String, val value: Int, val color: Int)

    private val slices = mutableListOf<Slice>()
    private var progress = 1f
    private var anim: ValueAnimator? = null
    private var selected = -1

    /** Dipanggil saat irisan di-tap (indeks; -1 bila batal). */
    var onSelect: ((Int) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }
    private val centerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f }
    private val centerValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f }

    private val arcRect = RectF()

    companion object {
        /**
         * Palet irisan tema Dark Navy + Warm Gold: emas utama, biru es (khas Rusia/
         * Sirilik), lalu aksen pastel elegan untuk bahasa lain.
         */
        fun palette(context: Context): IntArray = intArrayOf(
            context.getColor(R.color.gold),          // bahasa utama
            0xFF7FB4D9.toInt(),                      // biru es
            0xFFA99BD9.toInt(),                      // lavender
            0xFF8FC7A5.toInt(),                      // sage
            0xFFD98FA5.toInt(),                      // rose
            0xFFE4C47D.toInt(),                      // emas terang
            0xFF8B93A5.toInt(),                      // slate
            0xFFB48FD9.toInt()                       // ungu lembut
        )
    }

    fun setData(items: List<Slice>, animate: Boolean = true) {
        slices.clear(); slices.addAll(items)
        selected = -1
        anim?.cancel()
        if (animate && slices.isNotEmpty()) {
            progress = 0f
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 900L
                interpolator = DecelerateInterpolator()
                addUpdateListener { progress = it.animatedValue as Float; invalidate() }
                start()
            }
        } else progress = 1f
        invalidate()
    }

    /** Sorot irisan (dari legenda). -1 = tidak ada. */
    fun setSelected(index: Int) { selected = index; invalidate() }
    fun selected(): Int = selected

    override fun onDetachedFromWindow() { anim?.cancel(); anim = null; super.onDetachedFromWindow() }

    private val total: Int get() = slices.sumOf { it.value }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val idx = sliceAt(event.x, event.y)
            selected = if (idx == selected) -1 else idx
            invalidate()
            onSelect?.invoke(selected)
        }
        return true
    }

    private fun sliceAt(x: Float, y: Float): Int {
        val cx = width / 2f; val cy = height / 2f
        val dx = x - cx; val dy = y - cy
        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
        val outer = min(width, height) / 2f - dp(8)
        val inner = outer * 0.62f
        if (dist < inner || dist > outer + dp(6)) return -1
        // Sudut canvas: 0° di jam 3, berlawanan arah jarum jam negatif. Gambar mulai jam 12 (-90°).
        var angle = Math.toDegrees(atan2(dy, dx).toDouble()) + 90f
        if (angle < 0) angle += 360.0
        var acc = 0f
        for (i in slices.indices) {
            val share = slices[i].value.toFloat() / total.coerceAtLeast(1)
            val sweep = share * 360f
            if (angle >= acc && angle < acc + sweep) return i
            acc += sweep
        }
        return slices.size - 1
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (slices.isEmpty() || width == 0 || total <= 0) return
        val cx = width / 2f; val cy = height / 2f
        val outer = min(width, height) / 2f - dp(8)
        val ring = outer * 0.38f
        val gap = 2f

        var start = -90f
        val fullSweep = 360f * progress.coerceIn(0f, 1f)
        val drawnEnd = -90f + fullSweep

        for (i in slices.indices) {
            val share = slices[i].value.toFloat() / total
            val sweep = share * 360f
            val end = start + sweep
            if (start >= drawnEnd) break
            val visibleSweep = (end.coerceAtMost(drawnEnd) - start).coerceAtLeast(0f)
            val pop = if (i == selected) ring * 0.22f else 0f
            arcRect.set(cx - outer - pop, cy - outer - pop, cx + outer + pop, cy + outer + pop)
            paint.strokeWidth = ring + if (i == selected) dp(4) else 0f
            paint.color = slices[i].color
            val gapPad = if (slices.size > 1 && visibleSweep > gap) gap else 0f
            canvas.drawArc(arcRect, start + gapPad / 2, (visibleSweep - gapPad).coerceAtLeast(0.1f), false, paint)
            start = end
        }

        // Pusat: total + persentase irisan terpilih
        val title = if (selected in slices.indices) slices[selected].label else "Total"
        val value = if (selected in slices.indices)
            valPct(slices[selected].value) else valPct(total)
        centerTitlePaint.color = context.getColor(R.color.text_tertiary)
        centerValuePaint.color = if (selected in slices.indices) slices[selected].color
        else context.getColor(R.color.gold)
        canvas.drawText(title, cx - centerTitlePaint.measureText(title) / 2, cy - dp(10), centerTitlePaint)
        canvas.drawText(value, cx - centerValuePaint.measureText(value) / 2, cy + dp(30), centerValuePaint)
    }

    private fun valPct(v: Int): String {
        val pct = v * 100.0 / total.coerceAtLeast(1)
        return if (selected in slices.indices) {
            "${Ext.fmt(v)} · ${String.format("%.1f%%", pct)}"
        } else Ext.fmt(v)
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun dp(v: Int) = v * resources.displayMetrics.density
}
