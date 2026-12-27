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
 * DonutChartView (v0.9.34) — grafik lingkaran donat murni Kotlin `Canvas`.
 *
 * - **Sweep animation**: busur tiap irisan terisi berurutan halus.
 * - Bagian tengah menampilkan total & persentase irisan yang sedang dipilih.
 * - Tap irisan (hitung sudut dari pusat) atau panggil [setSelected] dari legenda →
 *   irisan "pop" (radius meluas) + callback [onSelect].
 *
 * v0.9.34 — FIX "donut terpotong datar di empat sisi" (tab DISTRIBUSI & BAHASA):
 * radius kini dihitung ketat memperhitungkan **setengah ketebalan stroke +
 * ruang pop-out irisan terpilih + padding aman** lewat [outerRadius] (murni
 * Kotlin, diuji di `DonutChartViewTest`). Hasilnya lingkaran tetap utuh 100%
 * bulat di dalam bounds — saat tenang maupun saat irisan "pop" — pada semua
 * ukuran layar, tanpa perlu `clipChildren = false`.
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
    private val centerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val centerValuePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val arcRect = RectF()

    companion object {
        /** Rasio tebal ring terhadap radius luar. */
        const val RING_RATIO = 0.38f

        /** Rasio pop-out (meluas saat irisan dipilih) terhadap tebal ring. */
        const val POP_RATIO = 0.22f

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

        /**
         * Radius luar MAKSIMUM agar donut — termasuk setengah tebal stroke dan
         * ruang pop irisan terpilih — tetap utuh di dalam bounds.
         *
         * Syarat geometri: `r + ring/2 + pop + expandExtra <= shortest/2 - safePadding`
         * dengan `ring = r * RING_RATIO` dan `pop = ring * POP_RATIO`, sehingga
         * `r = (shortest/2 - safePadding - expandExtra) / (1 + RING_RATIO/2 + RING_RATIO*POP_RATIO)`.
         *
         * @param shortest      min(width, height) view dalam px
         * @param safePaddingPx padding aman ke tepi view (px)
         * @param expandExtraPx ekstra setengah kenaikan stroke saat irisan pop (px)
         */
        fun outerRadius(shortest: Float, safePaddingPx: Float, expandExtraPx: Float): Float {
            val denom = 1f + RING_RATIO / 2f + RING_RATIO * POP_RATIO
            val avail = shortest / 2f - safePaddingPx - expandExtraPx
            return (avail / denom).coerceAtLeast(0f)
        }

        /** Tebal ring untuk radius luar tertentu (dipakai tes & gambar). */
        fun ringWidth(outer: Float): Float = outer * RING_RATIO

        /** Luasan pop-out untuk radius luar tertentu. */
        fun popOut(outer: Float): Float = ringWidth(outer) * POP_RATIO
    }

    /** Geometri aktif: radius luar, tebal ring, dan pop-out (semua dalam px). */
    private data class Geometry(val outer: Float, val ring: Float, val pop: Float)

    private fun geometry(): Geometry {
        val shortest = min(width, height).coerceAtLeast(1).toFloat()
        val outer = outerRadius(shortest, dp(6f), dp(2f))
        return Geometry(outer, ringWidth(outer), popOut(outer))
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
        val g = geometry()
        val dx = x - cx; val dy = y - cy
        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
        val outer = g.outer
        val inner = (outer - g.ring).coerceAtLeast(0f)
        if (dist < inner || dist > outer + g.pop + dp(6f)) return -1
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
        val g = geometry()
        val outer = g.outer
        val ring = g.ring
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
            val pop = if (i == selected) g.pop else 0f
            arcRect.set(cx - outer - pop, cy - outer - pop, cx + outer + pop, cy + outer + pop)
            paint.strokeWidth = ring + if (i == selected) dp(4f) else 0f
            paint.color = slices[i].color
            val gapPad = if (slices.size > 1 && visibleSweep > gap) gap else 0f
            canvas.drawArc(arcRect, start + gapPad / 2, (visibleSweep - gapPad).coerceAtLeast(0.1f), false, paint)
            start = end
        }

        // Pusat: total + persentase irisan terpilih (ukuran teks ikut densitas layar)
        centerTitlePaint.textSize = dp(11.5f)
        centerValuePaint.textSize = dp(17f)
        val title = if (selected in slices.indices) slices[selected].label else "Total"
        val value = if (selected in slices.indices)
            valPct(slices[selected].value) else valPct(total)
        centerTitlePaint.color = context.getColor(R.color.text_tertiary)
        centerValuePaint.color = if (selected in slices.indices) slices[selected].color
        else context.getColor(R.color.gold)
        canvas.drawText(title, cx - centerTitlePaint.measureText(title) / 2, cy - dp(9f), centerTitlePaint)
        canvas.drawText(value, cx - centerValuePaint.measureText(value) / 2, cy + dp(22f), centerValuePaint)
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
