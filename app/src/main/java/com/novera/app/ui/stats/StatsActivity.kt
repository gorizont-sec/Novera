package com.novera.app.ui.stats

import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.tabs.TabLayout
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.util.AppOptions
import com.novera.app.util.Ext
import com.novera.app.util.LanguageEngine
import com.novera.app.util.StatsReport
import com.novera.app.util.WordCountEngine
import com.novera.app.util.chapterLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * STATISTIK & KATA (tahap 3 perombakan).
 *
 * Tiga sub-tab: Tren (kata per bab terbaru), Distribusi (porsi per Series/Volume),
 * Bahasa (Language Analytics Engine offline). Semua hitungan berat berjalan di
 * `Dispatchers.Default` lewat `WordCountEngine` dan `LanguageEngine`; angka mode
 * di kartu atas langsung berubah saat mode dipilih.
 */
class StatsActivity : AppCompatActivity() {

    private var mode = WordCountEngine.Mode.WORDS
    private var tab = 0
    private var groupBy = StatsReport.GroupBy.SERIES

    private var docs: List<StatsReport.Doc> = emptyList()
    private var docStats: List<WordCountEngine.Stats> = emptyList()
    private var summary = StatsReport.Summary(0, 0, 0, 0, 0)
    private var trend: List<StatsReport.Slice> = emptyList()
    private var analysis: LanguageEngine.Analysis? = null
    private var loaded = false

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_stats)
        content = findViewById(R.id.statsContent)
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvTitle).text = getString(R.string.title_stats)

        val tabs = findViewById<TabLayout>(R.id.tabStats)
        tabs.addTab(tabs.newTab().setText(R.string.stats_sub_trend))
        tabs.addTab(tabs.newTab().setText(R.string.stats_sub_dist))
        tabs.addTab(tabs.newTab().setText(R.string.stats_sub_lang))
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(t: TabLayout.Tab) { tab = t.position; renderTab() }
            override fun onTabUnselected(t: TabLayout.Tab) {}
            override fun onTabReselected(t: TabLayout.Tab) {}
        })

        val modeGroup = findViewById<MaterialButtonToggleGroup>(R.id.modeGroup)
        modeGroup.isSingleSelection = true
        modeGroup.isSelectionRequired = true
        val ids = mapOf(
            R.id.btnModeLiteral to WordCountEngine.Mode.LITERAL,
            R.id.btnModeCjk to WordCountEngine.Mode.CJK,
            R.id.btnModeWords to WordCountEngine.Mode.WORDS,
            R.id.btnModeAll to WordCountEngine.Mode.ALL
        )
        modeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            ids[checkedId]?.let { mode = it; renderTotal() }
        }
        // v0.9.22: mode awal mengikuti pilihan Pengaturan → Opsi.
        mode = AppOptions.defaultMode(this)
        modeGroup.check(ids.entries.firstOrNull { it.value == mode }?.key ?: R.id.btnModeWords)

        renderTotal()
        renderTab()
        load()
    }

    /** Ambil snapshot data di main thread, lalu hitung semua angka di background. */
    private fun load() {
        val chapters = NovelStore.chapters.toList()
        val seriesTitle = NovelStore.series.associate { it.id to it.title }
        val volumeTitle = NovelStore.volumes.associate { it.id to it.title }
        val volumeSeries = NovelStore.volumes.associate { it.id to it.seriesId }

        lifecycleScope.launch {
            val result = withContext(Dispatchers.Default) {
                val outDocs = mutableListOf<StatsReport.Doc>()
                val outStats = mutableListOf<WordCountEngine.Stats>()
                val corpus = StringBuilder()
                for (ch in chapters) {
                    val st = WordCountEngine.stats(ch.content)
                    val sTitle = seriesTitle[volumeSeries[ch.volId]] ?: getString(R.string.stats_unknown)
                    val vTitle = volumeTitle[ch.volId] ?: getString(R.string.stats_unknown)
                    val title = ch.title.ifBlank { chapterLabel(ch.no, ch.kind) }
                    outDocs.add(StatsReport.Doc(sTitle, vTitle, title, st.wordTokens))
                    outStats.add(st)
                    if (ch.content.isNotBlank()) corpus.append(ch.content).append('\n')
                }
                val analyzed = LanguageEngine.analyze(corpus.toString())
                Triple(outDocs, outStats, analyzed)
            }
            docs = result.first
            docStats = result.second
            analysis = result.third
            summary = StatsReport.summarize(docs)
            trend = StatsReport.trend(docs)
            loaded = true
            renderTotal()
            renderTab()
        }
    }

    // ------------------------------------------------------------ kartu total

    private fun renderTotal() {
        val total = StatsReport.modeTotal(docStats, mode)
        findViewById<TextView>(R.id.tvTotal).text = Ext.fmt(total)
        val unit = when (mode) {
            WordCountEngine.Mode.LITERAL -> getString(R.string.stats_unit_chars)
            WordCountEngine.Mode.CJK -> getString(R.string.stats_unit_cjk)
            WordCountEngine.Mode.WORDS -> getString(R.string.stats_unit_words)
            WordCountEngine.Mode.ALL -> getString(R.string.stats_unit_all)
        }
        findViewById<TextView>(R.id.tvTotalSub).text =
            getString(R.string.stats_total_fmt, WordCountEngine.label(mode), unit)
        val sum = if (loaded) summary else StatsReport.summarize(docs)
        findViewById<TextView>(R.id.tvSummary).text =
            getString(R.string.stats_summary_fmt, sum.docs, sum.series, sum.avg)
    }

    // --------------------------------------------------------------- sub-tab

    private fun renderTab() {
        content.removeAllViews()
        when (tab) {
            0 -> renderTrend()
            1 -> renderDistribution()
            else -> renderLanguages()
        }
    }

    private fun renderTrend() {
        val card = card(R.string.stats_trend_title)
        if (trend.isEmpty()) {
            card.addView(hint(getString(R.string.stats_trend_empty)))
        } else {
            trend.forEach { slice ->
                barRow(card, slice.label, Ext.fmt(slice.words), slice.percent, null)
            }
        }
        content.addView(card)
    }

    private fun renderDistribution() {
        val card = card(R.string.stats_dist_title)

        val seg = MaterialButtonToggleGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        val bSeries = segButton(getString(R.string.stats_dist_series))
        val bVolume = segButton(getString(R.string.stats_dist_volume))
        seg.addView(bSeries)
        seg.addView(bVolume)
        seg.check(if (groupBy == StatsReport.GroupBy.SERIES) bSeries.id else bVolume.id)
        seg.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            groupBy = if (checkedId == bSeries.id) StatsReport.GroupBy.SERIES else StatsReport.GroupBy.VOLUME
            renderTab()
        }
        card.addView(seg, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(4) })

        val rows = if (!loaded) emptyList() else StatsReport.byGroup(docs, groupBy)
        if (rows.isEmpty()) {
            card.addView(hint(getString(if (loaded) R.string.stats_dist_empty else R.string.stats_loading)))
        } else {
            rows.forEach { slice ->
                barRow(card, slice.label, "${Ext.fmt(slice.words)} · ${pct(slice.percent)}", slice.percent, null)
            }
        }
        content.addView(card)
    }

    private fun renderLanguages() {
        val card = card(R.string.stats_lang_title)
        if (!loaded) {
            card.addView(hint(getString(R.string.stats_lang_analyzing)))
            content.addView(card)
            return
        }
        val a = analysis
        if (a == null || a.isEmpty) {
            card.addView(hint(getString(R.string.stats_lang_empty)))
            content.addView(card)
            return
        }

        card.addView(labelText(getString(R.string.stats_lang_dominant)))
        card.addView(TextView(this).apply {
            text = "${a.dominantLabel ?: LanguageEngine.label("und")} · ${pct(a.languages.first().percent)}"
            textSize = 20f
            setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD))
            setTextColor(getColor(R.color.gold_text))
            setPadding(0, dp(2), 0, 0)
        })
        card.addView(TextView(this).apply {
            text = getString(
                R.string.stats_lang_summary,
                Ext.fmt(a.totalUnits),
                Ext.fmt(a.totalChars),
                Ext.fmt(a.neutralChars)
            )
            textSize = 11.5f
            setTextColor(getColor(R.color.text_tertiary))
            setPadding(0, dp(4), 0, dp(6))
        })

        a.languages.forEach { share ->
            val ctx = share.contexts.entries
                .sortedByDescending { it.value }
                .joinToString(" · ") { "${LanguageEngine.contextLabel(it.key)} ${Ext.fmt(it.value)}" }
            barRow(
                card,
                share.label,
                "${Ext.fmt(share.units)} · ${pct(share.percent)}",
                share.percent,
                ctx.ifBlank { null }
            )
        }
        content.addView(card)
    }

    // --------------------------------------------------------------- komponen

    private fun card(titleRes: Int): LinearLayout {
        val d = dp(16)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.bg_card)
            setPadding(d, d, d, dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
            addView(TextView(this@StatsActivity).apply {
                text = getString(titleRes)
                textSize = 14.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(getColor(R.color.text_primary))
            })
        }
    }

    private fun labelText(text: String) = TextView(this).apply {
        this.text = text
        textSize = 11f
        setTypeface(typeface, Typeface.BOLD)
        letterSpacing = 0.08f
        setTextColor(getColor(R.color.text_tertiary))
        setPadding(0, dp(8), 0, 0)
    }

    private fun hint(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(getColor(R.color.text_tertiary))
        setPadding(0, dp(10), 0, dp(6))
    }

    private fun segButton(label: String): MaterialButton = MaterialButton(
        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
    ).apply {
        id = View.generateViewId()
        text = label
        textSize = 12f
        minWidth = 0
        minHeight = dp(38)
        insetTop = 0
        insetBottom = 0
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }

    /** Satu baris grafik: label kiri, nilai kanan, batang emas berproporsi (tanpa animasi layout). */
    private fun barRow(parent: LinearLayout, label: String, value: String, percent: Double, sub: String?) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(this).apply {
            text = label
            textSize = 13.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        top.addView(TextView(this).apply {
            text = value
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.gold_text))
        })
        row.addView(top)

        val p = percent.toFloat().coerceIn(0f, 100f)
        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 100f
            background = getDrawable(R.drawable.bg_pbar_track)
        }
        if (p > 0f) {
            track.addView(
                View(this).apply { background = getDrawable(R.drawable.bg_pbar_progress) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, p)
            )
        }
        if (p < 100f) {
            track.addView(View(this), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 100f - p))
        }
        row.addView(track, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)).apply {
            topMargin = dp(6)
        })

        if (sub != null) {
            row.addView(TextView(this).apply {
                text = sub
                textSize = 11.5f
                setTextColor(getColor(R.color.text_tertiary))
                setPadding(0, dp(4), 0, 0)
            })
        }
        parent.addView(row)
    }

    private fun pct(v: Double): String = String.format(Locale("in", "ID"), "%.1f%%", v)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
