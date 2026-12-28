package com.novera.app.util

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import com.novera.app.R

/**
 * CoverArt — komponen cover art rasio 2:3 (placeholder elegan brand Novera):
 * gradien navy, garis lengkung emas, judul serif di bawah.
 * Catatan: setelah pengguna mengunggah gambar (tahap implementasi), tampilkan bitmap.
 */
class CoverArt @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var variant: Int = 0   // 0..3
    var title: String = ""

    /**
     * v0.9.35: jalur gambar sampul nyata (hasil pemulihan cadangan). Bila diisi,
     * bitmap digambar menggantikan gradien — visual asli kembali persis.
     */
    var imagePath: String? = null
        set(value) {
            field = value
            decodedImage = null
            invalidate()
        }

    private var decodedImage: android.graphics.Bitmap? = null

    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private var gradient: GradientDrawable? = null

    private val gradStarts = intArrayOf(
        R.color.cover_a_start, R.color.cover_b_start, R.color.cover_c_start, R.color.cover_d_start)
    private val gradEnds = intArrayOf(
        R.color.cover_a_end, R.color.cover_b_end, R.color.cover_c_end, R.color.cover_d_end)

    /** Dekode gambar sekali (downsample ke ukuran view) — hindari jank & OOM. */
    private fun ensureImage(): android.graphics.Bitmap? {
        val path = imagePath ?: return null
        decodedImage?.let { return it }
        if (width <= 0 || height <= 0) return null
        val bmp = runCatching {
            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(path, opts)
            var sample = 1
            while (opts.outWidth / sample > width * 2 && opts.outHeight / sample > height * 2) sample *= 2
            val real = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            android.graphics.BitmapFactory.decodeFile(path, real)
        }.getOrNull()
        decodedImage = bmp
        return bmp
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w > 0 && h > 0) {
            val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
                ContextCompat.getColor(context, gradStarts[variant % 4]),
                ContextCompat.getColor(context, gradEnds[variant % 4])))
            g.cornerRadius = 10f * resources.displayMetrics.density
            gradient = g
        }
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        val d = resources.displayMetrics.density
        // v0.9.35: gambar sampul asli (jpg/png) diprioritaskan di atas gradien.
        val img = ensureImage()
        if (img != null) {
            val round = 10f * d
            val outline = android.graphics.Path().apply {
                addRoundRect(android.graphics.RectF(0f, 0f, w, h), round, round, android.graphics.Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(outline)
            val src = android.graphics.RectF(0f, 0f, img.width.toFloat(), img.height.toFloat())
            val dst = android.graphics.RectF(0f, 0f, w, h)
            canvas.drawBitmap(img, src, dst, null)
            canvas.restore()
            return
        }
        gradient?.setBounds(0, 0, width, height)
        gradient?.draw(canvas)
        // garis lengkung dekoratif
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = 1.2f * d
        paint.color = ContextCompat.getColor(context, R.color.gold)
        paint.alpha = 90
        val path1 = android.graphics.Path()
        path1.moveTo(0.12f * w, 0.24f * h)
        path1.quadTo(0.5f * w, 0.12f * h, 0.88f * w, 0.24f * h)
        canvas.drawPath(path1, paint)
        val path2 = android.graphics.Path()
        path2.moveTo(0.12f * w, 0.80f * h)
        path2.quadTo(0.5f * w, 0.92f * h, 0.88f * w, 0.80f * h)
        canvas.drawPath(path2, paint)
        // titik cahaya kecil
        paint.style = android.graphics.Paint.Style.FILL
        paint.alpha = 200
        canvas.drawCircle(0.78f * w, 0.16f * h, 1.6f * d, paint)
        canvas.drawCircle(0.2f * w, 0.88f * h, 1.3f * d, paint)
        // judul serif di bawah
        if (title.isNotBlank() && w > 60 * d) {
            paint.alpha = 255
            paint.color = Color.parseColor("#F2E8CF")
            paint.style = android.graphics.Paint.Style.FILL
            paint.textSize = if (w > 120 * d) 16f * d else 10f * d
            paint.isFakeBoldText = true
            paint.typeface = android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD)
            val tp = android.text.StaticLayout.Builder
                .obtain(title, 0, title.length, android.text.TextPaint(paint), (w - 16 * d).toInt())
                .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f * d, 1f).build()
            canvas.save()
            canvas.translate(8 * d, h - tp.height - 10 * d)
            tp.draw(canvas)
            canvas.restore()
        }
    }
}
