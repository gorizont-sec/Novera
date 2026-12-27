package com.novera.app.ui.stats

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.util.Ext
import com.novera.app.util.RecapManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * RecapActivity (v0.9.33) — layar story Recap Otomatis ala Wrapped, 6 slide:
 *
 * 1. Pembuka ("Kilas Balik <Periode>-mu di Novera") + partikel glow Warm Gold.
 * 2. Total waktu bersama Novera (count-up, dari UsageTracker — jam menulis NYATA).
 * 3. Total kata + hari paling produktif (count-up, dari StatsHistoryStore).
 * 4. Series andalan (reveal card scale+glow) + top 3.
 * 5. Bahasa & gaya menulis (mini donut beranimasi + rasio Dialog/Narasi/Monolog).
 * 6. Kartu ringkasan bergaya poster + Bagikan Gambar (PNG → Android Share Sheet asli).
 *
 * Progres segmen: tap kanan = lanjut, tap kiri = kembali, tahan = jeda, × = tutup.
 * Semua angka dari data nyata perangkat — tidak ada demo.
 */
class RecapActivity : AppCompatActivity() {

    private lateinit var container: FrameLayout
    private lateinit var segBar: SegmentsBar
    private var index = 0
    private val slides = mutableListOf<View>()
    private var slideAnim: ValueAnimator? = null

    private var period: RecapManager.RecapPeriod? = null
    private var data: RecapManager.RecapData? = null
    private lateinit var posterCard: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v0.9.34: pastikan prefs recap siap sebelum dipakai (idempoten — BUG 4).
        RecapManager.bind(this)
        setContentView(R.layout.activity_recap)
        container = findViewById(R.id.slideContainer)
        segBar = findViewById(R.id.segBar)
        findViewById<ImageButton>(R.id.btnClose).setOnClickListener { finish() }

        val key = intent.getStringExtra("key")
        period = RecapManager.archive().firstOrNull { it.key == key }
            ?: RecapManager.readyRecap()

        // v0.9.34 FIX force close (layar gelap lalu FC saat buka banner/item Recap):
        // RecapManager.build() menjalankan analisis bahasa Two-Pass atas SELURUH
        // naskah periode — berat — dan sebelumnya dipanggil langsung di MAIN thread
        // onCreate → UI beku (gelap kosong) lalu ANR/force close. Kini dihitung di
        // Dispatchers.Default; slide baru dibangun setelah data siap.
        showLoadingState()
        lifecycleScope.launch {
            val p = period
            val d = withContext(Dispatchers.Default) {
                runCatching { p?.let { RecapManager.build(it) } }.getOrNull()
            }
            if (isDestroyed || isFinishing) return@launch   // lifecycle guard: view tak boleh disentuh setelah destroy
            if (p == null || d == null) {
                // Fallback AMAN tanpa crash: periode tidak ada/tidak berisi data
                // (mis. diarsipkan lalu jadwal berubah) → tampilkan keadaan kosong
                // yang ramah, BUKAN layar gelap atau force close.
                showEmptyState()
                return@launch
            }
            data = d
            buildSlides(d)
            segBar.count = slides.size
            wireSegments()
            show(0, animated = false)
        }
    }

    /** Keadaan memuat ringkas selama recap dihitung di background (bukan layar kosong). */
    private fun showLoadingState() {
        container.removeAllViews()
        val box = slideBox()
        box.addView(titleText(getString(R.string.recap_loading)))
        val bar = View(this).apply {
            background = getDrawable(R.drawable.bg_pbar_progress)
            alpha = 0.35f
        }
        box.addView(bar, LinearLayout.LayoutParams(dp(120), dp(4)).apply { topMargin = dp(12) })
        ValueAnimator.ofFloat(0.35f, 1f).apply {
            duration = 700L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            addUpdateListener { if (!isDestroyed) bar.alpha = it.animatedValue as Float }
            start()
            slideAnim?.cancel(); slideAnim = this
        }
        container.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** Fallback kosong yang ramah: tanpa kotak kosong, tanpa crash, bisa ditutup. */
    private fun showEmptyState() {
        container.removeAllViews()
        val box = slideBox()
        box.addView(bigText("🕐", 40f))
        box.addView(titleText(getString(R.string.recap_empty_title)))
        box.addView(caption(getString(R.string.recap_empty_sub)))
        val close = TextView(this).apply {
            text = getString(R.string.recap_done); textSize = 13.5f; gravity = Gravity.CENTER
            minHeight = dp(44); gravity = Gravity.CENTER
            setTextColor(getColor(R.color.text_secondary))
            setOnClickListener { finish() }
        }
        box.addView(close, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44)).apply { topMargin = dp(16) })
        container.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        segBar.count = 1
        segBar.current = 1
        segBar.fraction = 1f
        segBar.invalidate()
    }

    // ------------------------------------------------- progres segmen & auto

    private var autoAnim: ValueAnimator? = null

    private fun wireSegments() {
        segBar.onNext = { next() }
        segBar.onPrev = { prev() }
        segBar.onHold = { holding ->
            // v0.9.34: resume hanya bila benar-benar pause — hindari no-op/not-run
            // pada animator yang belum jalan atau sudah berakhir.
            if (holding) autoAnim?.pause()
            else if (autoAnim?.isPaused == true) autoAnim?.resume()
        }
    }

    /** Auto-maju tiap slide (tahan untuk jeda — ValueAnimator.pause/resume). */
    private fun startAuto() {
        autoAnim?.cancel()
        autoAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 6500L
            interpolator = null
            addUpdateListener {
                segBar.fraction = it.animatedValue as Float
                segBar.invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationRepeat(animation: android.animation.Animator) {}
                override fun onAnimationCancel(animation: android.animation.Animator) { cancelled = true }
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (!cancelled && index < slides.size - 1) next()
                    else segBar.fraction = if (index >= slides.size - 1) 1f else 0f
                }
            })
            start()
        }
    }

    // ---------------------------------------------------------------- slides

    private fun buildSlides(d: RecapManager.RecapData) {
        val subject = period?.title?.removePrefix("Recap ") ?: ""
        slides.clear()
        container.removeAllViews()
        slides.add(slideIntro(subject))
        slides.add(slideTime(d))
        slides.add(slideWords(d))
        slides.add(slideTopSeries(d))
        slides.add(slideLanguages(d))
        slides.add(slidePoster(d))
        slides.forEach { s ->
            s.visibility = View.GONE
            container.addView(s, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    private fun slideBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(28), dp(28), dp(28), dp(28))
        setBackgroundColor(getColor(R.color.bg))
    }

    private fun bigText(text: String, size: Float = 40f): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(getColor(R.color.gold))
        gravity = Gravity.CENTER
        includeFontPadding = false
    }

    private fun titleText(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTextColor(getColor(R.color.text_secondary))
        gravity = Gravity.CENTER
        letterSpacing = 0.06f
        setPadding(0, dp(10), 0, dp(4))
    }

    private fun caption(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(getColor(R.color.text_primary))
        gravity = Gravity.CENTER
        setPadding(0, dp(14), 0, 0)
    }

    private fun cardBox(vararg children: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = getDrawable(R.drawable.bg_card)
        setPadding(dp(20), dp(20), dp(20), dp(20))
        children.forEach { addView(it) }
    }

    /** Slide 1 — pembuka dengan partikel glow Warm Gold. */
    private fun slideIntro(subject: String): View {
        val root = FrameLayout(this)
        root.addView(ParticlesView(this), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        box.addView(bigText("✨", 44f))
        box.addView(bigText("Kilas Balik", 32f))
        box.addView(bigText("${subject}-mu di Novera", 26f))
        box.addView(caption(getString(R.string.recap_intro_hint)))
        root.addView(box, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        return root
    }

    /** Slide 2 — total waktu bersama Novera (count-up jam:menit, data UsageTracker). */
    private fun slideTime(d: RecapManager.RecapData): View {
        val box = slideBox()
        box.addView(titleText(getString(R.string.recap_time_title)))
        val tv = bigText("0 menit", 38f)
        box.addView(tv)
        box.addView(caption(getString(R.string.recap_time_sub)))
        // v0.9.34 FIX: tag HARUS seragam `() -> ValueAnimator` — sebelumnya bertipe
        // (Long) -> ValueAnimator sehingga cast di show() gagal diam-diam dan
        // count-up tidak pernah jalan (slide selalu tampak "0 menit").
        box.tag = {
            ValueAnimator.ofFloat(0f, d.totalSeconds.toFloat()).apply {
                duration = 1400L
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    val sec = (it.animatedValue as Float).toLong()
                    val h = sec / 3600; val m = (sec % 3600) / 60
                    tv.text = if (h > 0) "$h jam $m menit" else "$m menit"
                }
            }
        }
        return box
    }

    /** Slide 3 — total kata, bab tersentuh, hari paling produktif. */
    private fun slideWords(d: RecapManager.RecapData): View {
        val box = slideBox()
        box.addView(titleText(getString(R.string.recap_words_title)))
        val tv = bigText("0", 44f)
        box.addView(tv)
        box.addView(caption(getString(R.string.recap_words_unit, Ext.fmt(d.chaptersTouched))))
        val best = if (d.bestDayDate != null)
            getString(R.string.recap_best_day, prettyDate(d.bestDayDate!!), Ext.fmt(d.bestDayWords))
        else getString(R.string.recap_best_day_none)
        box.addView(TextView(this).apply {
            text = best; textSize = 12.5f; gravity = Gravity.CENTER
            setTextColor(getColor(R.color.text_secondary)); setPadding(0, dp(8), 0, 0)
        })
        box.tag = {
            ValueAnimator.ofInt(0, d.totalWords).apply {
                duration = 1500L
                interpolator = DecelerateInterpolator()
                addUpdateListener { tv.text = Ext.fmt(it.animatedValue as Int) }
            }
        }
        return box
    }

    /** Slide 4 — Series andalan (reveal scale + glow) + top 3. */
    private fun slideTopSeries(d: RecapManager.RecapData): View {
        val box = slideBox()
        box.addView(titleText(getString(R.string.recap_series_title)))
        val top = d.topSeries.firstOrNull()
        if (top == null) {
            box.addView(caption(getString(R.string.recap_series_none)))
            return box
        }
        val card = cardBox(
            TextView(this).apply {
                text = top.title; textSize = 21f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.text_primary))
            },
            TextView(this).apply {
                text = getString(R.string.recap_series_stat, Ext.fmt(top.chapters),
                    Ext.fmt(top.words), String.format(Locale("in", "ID"), "%.1f%%", top.percent))
                textSize = 13f; setTextColor(getColor(R.color.gold))
                setPadding(0, dp(6), 0, 0)
            }
        )
        box.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12)
        })
        if (d.topSeries.size > 1) {
            d.topSeries.drop(1).forEachIndexed { i, s ->
                box.addView(TextView(this).apply {
                    text = getString(R.string.recap_series_row, i + 2, s.title,
                        Ext.fmt(s.words), String.format(Locale("in", "ID"), "%.1f%%", s.percent))
                    textSize = 12.5f; setTextColor(getColor(R.color.text_secondary))
                    setPadding(0, dp(10), 0, 0)
                })
            }
        }
        card.scaleX = 0.86f; card.scaleY = 0.86f; card.alpha = 0f
        box.tag = {
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 900L; interpolator = OvershootInterpolator(1.25f)
                addUpdateListener {
                    card.scaleX = 0.86f + 0.14f * (it.animatedValue as Float)
                    card.scaleY = card.scaleX
                    card.alpha = (it.animatedValue as Float).coerceAtMost(1f)
                }
            }
        }
        return box
    }

    /** Slide 5 — bahasa & gaya menulis: mini donut + rasio Dialog/Narasi/Monolog. */
    private fun slideLanguages(d: RecapManager.RecapData): View {
        val box = slideBox()
        box.addView(titleText(getString(R.string.recap_lang_title)))
        val langs = d.languages
        if (langs == null || langs.isEmpty) {
            box.addView(caption(getString(R.string.recap_lang_none)))
            return box
        }
        val donut = DonutChartView(this)
        val palette = DonutChartView.palette(this)
        donut.setData(langs.languages.take(6).mapIndexed { i, s ->
            DonutChartView.Slice(s.code, s.label, s.units, palette[i % palette.size])
        }, animate = false)
        box.addView(donut, LinearLayout.LayoutParams(dp(180), dp(180)).apply { gravity = Gravity.CENTER; topMargin = dp(10) })

        // Mini stacked bar rasio Dialog / Narasi / Monolog
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; weightSum = 1f }
        val segs = listOf(
            Triple(getString(R.string.ctx_dialog), d.dialogRatio, getColor(R.color.gold)),
            Triple(getString(R.string.ctx_narrative), d.narrativeRatio, getColor(R.color.text_tertiary)),
            Triple(getString(R.string.ctx_monolog), d.monologRatio, 0xFFA99BD9.toInt())
        )
        segs.forEach { (label, ratio, color) ->
            if (ratio > 0f) {
                val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                cell.addView(View(this).apply { setBackgroundColor(color) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)))
                cell.addView(TextView(this).apply {
                    text = "$label ${String.format(Locale("in", "ID"), "%.0f%%", ratio * 100)}"
                    textSize = 10.5f; setTextColor(getColor(R.color.text_secondary))
                    setPadding(0, dp(3), 0, 0)
                })
                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, ratio))
            }
        }
        box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
        box.addView(caption(getString(R.string.recap_lang_sub)))
        return box
    }

    /** Slide 6 — kartu ringkasan bergaya poster + Bagikan Gambar + Selesai. */
    private fun slidePoster(d: RecapManager.RecapData): View {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val box = slideBox()
        val subject = period?.title?.removePrefix("Recap ") ?: ""

        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun line(label: String, value: String) {
            info.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(5), 0, 0)
                addView(TextView(this@RecapActivity).apply {
                    text = label; textSize = 12.5f; setTextColor(getColor(R.color.text_tertiary))
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(this@RecapActivity).apply {
                    text = value; textSize = 12.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(getColor(R.color.text_primary))
                })
            })
        }
        line(getString(R.string.recap_poster_words), Ext.fmt(d.totalWords))
        line(getString(R.string.recap_poster_time), d.hoursLabel)
        line(getString(R.string.recap_poster_chapters), Ext.fmt(d.chaptersTouched))
        line(getString(R.string.recap_poster_days), Ext.fmt(d.daysActive))
        if (d.bestDayDate != null)
            line(getString(R.string.recap_poster_best), "${prettyDate(d.bestDayDate!!)} · ${Ext.fmt(d.bestDayWords)}")
        d.topSeries.firstOrNull()?.let {
            line(getString(R.string.recap_poster_top), "${it.title} · ${Ext.fmt(it.words)}")
        }
        d.languages?.dominantLabel?.let {
            line(getString(R.string.recap_poster_lang), it)
        }

        posterCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.bg_btn_primary)
            setPadding(dp(22), dp(22), dp(22), dp(26))
            addView(TextView(this@RecapActivity).apply {
                text = "Novera"; textSize = 13f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.gold_ink)); letterSpacing = 0.12f
            })
            addView(TextView(this@RecapActivity).apply {
                text = getString(R.string.recap_poster_title, subject); textSize = 20f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.gold_ink)); setPadding(0, dp(6), 0, dp(10))
            })
            addView(info)
            addView(TextView(this@RecapActivity).apply {
                text = getString(R.string.recap_poster_foot); textSize = 10.5f
                setTextColor(getColor(R.color.gold_ink)); setPadding(0, dp(14), 0, 0)
            })
        }

        box.addView(posterCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        val share = TextView(this).apply {
            text = getString(R.string.recap_share); textSize = 14f; gravity = Gravity.CENTER
            minHeight = dp(48); gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_btn_primary)
            setTextColor(getColor(R.color.gold_ink)); setTypeface(typeface, android.graphics.Typeface.BOLD)
            setOnClickListener { sharePoster() }
        }
        box.addView(share, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(18) })

        val done = TextView(this).apply {
            text = getString(R.string.recap_done); textSize = 13.5f; gravity = Gravity.CENTER
            minHeight = dp(44); gravity = Gravity.CENTER
            setTextColor(getColor(R.color.text_secondary))
            setOnClickListener { finishRecap() }
        }
        box.addView(done, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
        scroll.addView(box)
        return scroll
    }

    // ------------------------------------------------------------- navigasi

    private fun show(i: Int, animated: Boolean = true) {
        if (i < 0 || i >= slides.size) return
        val old = if (index in slides.indices) slides[index] else null
        index = i
        val target = slides[i]
        old?.visibility = View.GONE
        target.visibility = View.VISIBLE
        if (animated) {
            val inAnim = if (i > slides.indexOf(old)) R.anim.recap_slide_in else R.anim.recap_slide_back
            target.startAnimation(AnimationUtils.loadAnimation(this, inAnim))
        }
        segBar.current = i
        segBar.fraction = 0f
        segBar.invalidate()
        // Mulai animasi count-up/reveal slide (tag = pabrik ValueAnimator).
        (target.tag as? () -> ValueAnimator)?.invoke()?.let {
            slideAnim?.cancel(); slideAnim = it; it.start()
        }
        startAuto()
    }

    private fun next() = show((index + 1).coerceAtMost(slides.size - 1))
    private fun prev() = show((index - 1).coerceAtLeast(0))

    private fun finishRecap() {
        period?.let { RecapManager.markSeen(it) }
        finish()
    }

    /** Render kartu poster ke PNG → Android Share Sheet asli (bukan tombol dummy). */
    private fun sharePoster() {
        val card = posterCard
        if (card.width <= 0 || card.height <= 0) return
        runCatching {
            val bmp = Bitmap.createBitmap(card.width, card.height, Bitmap.Config.ARGB_8888)
            card.draw(Canvas(bmp))
            val dir = File(cacheDir, "shared").apply { mkdirs() }
            val f = File(dir, "novera_recap_${period?.key?.replace(':', '_') ?: "slide"}.png")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, getString(R.string.recap_share)))
        }.onFailure {
            Ext.toast(this, getString(R.string.recap_share_failed))
        }
    }

    override fun onDestroy() {
        slideAnim?.cancel()
        autoAnim?.cancel()
        slideAnim = null
        autoAnim = null
        super.onDestroy()
    }

    private fun prettyDate(dateKey: String): String = runCatching {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        val out = java.text.SimpleDateFormat("d MMM yyyy", Locale("in", "ID"))
        out.format(sdf.parse(dateKey)!!)
    }.getOrDefault(dateKey)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}

/**
 * SegmentsBar — bar progres segmen ala story (dipakai RecapActivity).
 * Tap kanan = lanjut, tap kiri = kembali, tahan = jeda (via callback hold).
 */
class SegmentsBar(context: android.content.Context, attrs: android.util.AttributeSet? = null) :
    View(context, attrs) {

    var count = 6
    var current = 0
    var fraction = 0f
    var onNext: (() -> Unit)? = null
    var onPrev: (() -> Unit)? = null
    var onHold: ((holding: Boolean) -> Unit)? = null

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val tertiary = context.getColor(R.color.text_tertiary)
        val gold = context.getColor(R.color.gold)
        track.color = (0x3F shl 24) or (tertiary and 0x00FFFFFF)
        fill.color = gold
        val gap = 8f * resources.displayMetrics.density
        val w = (width - paddingLeft - paddingRight).toFloat()
        val segW = (w - gap * (count - 1)) / count.coerceAtLeast(1)
        val h = 6f * resources.displayMetrics.density
        val y = (height - h) / 2f
        for (i in 0 until count) {
            rect.set(paddingLeft + i * (segW + gap), y, paddingLeft + i * (segW + gap) + segW, y + h)
            canvas.drawRoundRect(rect, h / 2, h / 2, track)
            when {
                i < current -> canvas.drawRoundRect(rect, h / 2, h / 2, fill)
                i == current && fraction > 0f -> {
                    rect.set(paddingLeft + i * (segW + gap), y,
                        paddingLeft + i * (segW + gap) + segW * fraction, y + h)
                    canvas.drawRoundRect(rect, h / 2, h / 2, fill)
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onHold?.invoke(true)
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_UP -> {
                onHold?.invoke(false)
                if (event.x > width / 2f) onNext?.invoke() else onPrev?.invoke()
            }
            MotionEvent.ACTION_CANCEL -> onHold?.invoke(false)
        }
        return true
    }
}
