package com.novera.app.ui.stats

import android.animation.ValueAnimator
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.tabs.TabLayout
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.data.StatsHistoryStore
import com.novera.app.util.AppOptions
import com.novera.app.util.Ext
import com.novera.app.util.LanguageEngine
import com.novera.app.util.RecapManager
import com.novera.app.util.StatsReport
import com.novera.app.util.UsageTracker
import com.novera.app.util.WordCountEngine
import com.novera.app.util.chapterLabel
import com.novera.app.ui.editor.EditorActivity
import com.novera.app.ui.series.SeriesActivity
import com.novera.app.ui.series.VolumeActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

/**
 * STATISTIK & KATA (v0.9.33 — dasbor analitik beranimasi).
 *
 * Tiga sub-tab:
 * - **TREN**: grafik garis beranimasi (geser hari sebelumnya + tooltip delta) dan
 *   grafik batang staggered (per hari / per bab) dengan filter rentang waktu.
 * - **DISTRIBUSI**: donut beranimasi + legenda klik-untuk-buka (Series/Volume/Bab).
 * - **BAHASA**: donut bahasa (Two-Pass LanguageEngine), kartu konteks, dan
 *   "Fokus Bahasa" (prior constraint nyata, tersimpan).
 *
 * Semua angka dari data nyata: `NovelStore` (Room), `StatsHistoryStore` (snapshot
 * harian), `UsageTracker` (jam menulis). Hitungan berat berjalan di
 * `Dispatchers.Default`.
 */
class StatsActivity : AppCompatActivity() {

    private var mode = WordCountEngine.Mode.WORDS
    private var tab = 0
    private var groupBy = StatsReport.GroupBy.SERIES
    private var rangeIdx = 0
    private var barMode = 0

    private var docs: List<StatsReport.Doc> = emptyList()
    private var docStats: List<WordCountEngine.Stats> = emptyList()
    private var summary = StatsReport.Summary(0, 0, 0, 0, 0)
    private var analysis: LanguageEngine.Analysis? = null
    private var loaded = false
    private var shownTotal = 0
    private var animTotal: ValueAnimator? = null

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v0.9.34: pastikan prefs recap tersambung sebelum dialog pengaturan dipakai
        // (idempoten — App sudah mengikat; ini pengaman tambahan).
        RecapManager.bind(this)
        setContentView(R.layout.activity_stats)
        content = findViewById(R.id.statsContent)
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvTitle).text = getString(R.string.title_stats)
        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener { showSettingsSheet() }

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
            ids[checkedId]?.let {
                mode = it
                renderTotal()
                if (loaded) renderTab()   // grafik ikut mode baru tanpa hitung ulang
            }
        }
        // v0.9.22: mode awal mengikuti pilihan Pengaturan → Opsi.
        mode = AppOptions.defaultMode(this)
        modeGroup.check(ids.entries.firstOrNull { it.value == mode }?.key ?: R.id.btnModeWords)

        refreshRecapBanner()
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
        val focus = RecapManager.focusLanguages()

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
                    outDocs.add(StatsReport.Doc(sTitle, vTitle, title, st.wordTokens,
                        id = ch.id, seriesId = volumeSeries[ch.volId] ?: "", volumeId = ch.volId))
                    outStats.add(st)
                    if (ch.content.isNotBlank()) corpus.append(ch.content).append('\n')
                }
                val analyzed = LanguageEngine.analyze(corpus.toString(), LanguageEngine.Options(focus))
                Triple(outDocs, outStats, analyzed)
            }
            docs = result.first
            docStats = result.second
            analysis = result.third
            summary = StatsReport.summarize(docs)
            loaded = true
            renderTotal()
            renderTab()
        }
    }

    // ------------------------------------------------------------ kartu total

    private fun modeValue(st: WordCountEngine.Stats): Int = WordCountEngine.count(st, mode)

    private fun renderTotal() {
        val target = if (loaded) StatsReport.modeTotal(docStats, mode)
        else if (docs.isNotEmpty()) StatsReport.modeTotal(docStats, mode) else 0
        animTotal?.cancel()
        animTotal = ValueAnimator.ofInt(shownTotal, target).apply {
            duration = 850L
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                shownTotal = it.animatedValue as Int
                findViewById<TextView>(R.id.tvTotal).text = Ext.fmt(shownTotal)
            }
            start()
        }
        val unit = when (mode) {
            WordCountEngine.Mode.LITERAL -> getString(R.string.stats_unit_chars)
            WordCountEngine.Mode.CJK -> getString(R.string.stats_unit_cjk)
            WordCountEngine.Mode.WORDS -> getString(R.string.stats_unit_words)
            WordCountEngine.Mode.ALL -> getString(R.string.stats_unit_all)
        }
        findViewById<TextView>(R.id.tvTotalSub).text =
            getString(R.string.stats_total_fmt, WordCountEngine.label(mode), unit)
        // v0.9.34: delta HARI INI (data nyata snapshot harian) di samping angka besar.
        val delta = todayDelta()
        val sign = if (delta >= 0) "+" else "−"
        findViewById<TextView>(R.id.tvToday).text =
            getString(R.string.stats_today_fmt, sign + Ext.fmt(kotlin.math.abs(delta)), unitShort())
    }

    /** Delta hari ini sesuai mode aktif — dari snapshot harian nyata, tanpa data palsu. */
    private fun todayDelta(): Int {
        val today = StatsHistoryStore.dateKey(System.currentTimeMillis())
        val s = StatsHistoryStore.days().firstOrNull { it.date == today }
        return when (mode) {
            WordCountEngine.Mode.LITERAL -> s?.deltaLit ?: 0
            WordCountEngine.Mode.CJK -> s?.deltaCjk ?: 0
            WordCountEngine.Mode.WORDS -> s?.deltaWords ?: 0
            WordCountEngine.Mode.ALL -> s?.deltaAll ?: 0
        }
    }

    // ------------------------------------------------- banner Recap (hanya saat siap)

    private fun refreshRecapBanner() {
        val ready = RecapManager.readyRecap()
        val banner = findViewById<View>(R.id.recapBanner)
        if (ready == null) {
            banner.visibility = View.GONE   // tanpa recap siap = tanpa kotak kosong
            return
        }
        banner.visibility = View.VISIBLE
        findViewById<TextView>(R.id.tvRecapText).text =
            getString(R.string.stats_recap_ready, ready.title)
        banner.setOnClickListener {
            Ext.go(this, RecapActivity::class.java, "key" to ready.key)
        }
    }

    // --------------------------------------------------------------- sub-tab

    private fun renderTab() {
        content.removeAllViews()
        when (tab) {
            0 -> renderTrend()
            1 -> renderDistribution()
            else -> renderLanguages()
        }
        content.startAnimation(AnimationUtils.loadAnimation(this, R.anim.recap_slide_in))
    }

    // --------------------------------------------------------------- TREN

    private fun renderTrend() {
        // v0.9.34: kartu grafik garis memuat pil rentang KOMPAK di dalam kartu —
        // tanpa kartu filter terpisah — supaya grafik langsung terlihat.
        val lineCard = card()
        val rangeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val names = listOf(
            getString(R.string.stats_range_7), getString(R.string.stats_range_14),
            getString(R.string.stats_range_30), getString(R.string.stats_range_month),
            getString(R.string.stats_range_all)
        )
        names.forEachIndexed { i, name ->
            val b = pill(name, i == rangeIdx)
            b.setOnClickListener { if (rangeIdx != i) { rangeIdx = i; renderTab() } }
            rangeRow.addView(b, LinearLayout.LayoutParams(0, dp(32), 1f).apply { rightMargin = dp(4) })
        }
        lineCard.addView(rangeRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Grafik garis: kata per hari + geser hari sebelumnya + tooltip delta
        val pts = dailyPoints()
        if (pts.isEmpty()) {
            lineCard.addView(sectionLabel(getString(R.string.stats_line_title)))
            lineCard.addView(hint(getString(R.string.stats_trend_empty)))
        } else {
            val chart = LineChartView(this)
            chart.formatValue = { "${Ext.fmt(it)} ${unitShort()}" }
            chart.setData(pts)
            lineCard.addView(chart, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(232)).apply { topMargin = dp(6) })
        }
        content.addView(lineCard)

        // v0.9.34: grid ringkasan 2 kolom — pindahan dari header (lebih lega & rapi)
        content.addView(summaryGrid())

        // Grafik batang: per hari / per bab (staggered grow)
        val barCard = card()
        val toggleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(getString(R.string.stats_bar_daily), getString(R.string.stats_bar_chapters)).forEachIndexed { i, name ->
            val b = pill(name, barMode == i)
            b.setOnClickListener { if (barMode != i) { barMode = i; renderTab() } }
            toggleRow.addView(b, LinearLayout.LayoutParams(0, dp(32), 1f).apply { rightMargin = dp(4) })
        }
        barCard.addView(toggleRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val bars = barData()
        if (bars.isEmpty()) {
            barCard.addView(hint(getString(R.string.stats_trend_empty)))
        } else {
            val chart = BarChartView(this)
            chart.formatValue = { "${Ext.fmt(it)} ${unitShort()}" }
            chart.onBarTap = { _, bar ->
                if (bar.id.isNotBlank()) {
                    Ext.go(this, EditorActivity::class.java, "cid" to bar.id)
                }
            }
            chart.setData(bars)
            barCard.addView(chart, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(210)).apply { topMargin = dp(6) })
            barCard.addView(hint(getString(R.string.stats_bar_hint)))
        }
        content.addView(barCard)
    }

    /** Grid ringkasan 2×2 kompak: Jumlah Series | Jumlah Bab / Waktu Menulis | Rata-rata / Bab. */
    private fun summaryGrid(): View {
        val sum = if (loaded) summary else StatsReport.summarize(docs)
        val secs = UsageTracker.totalSeconds()
        val h = secs / 3600; val m = (secs % 3600) / 60
        val timeLabel = if (h > 0) "$h jam $m mnt" else "$m mnt"
        val card = card()
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(gridCell(getString(R.string.stats_grid_series), Ext.fmt(sum.series)),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        row1.addView(gridCell(getString(R.string.stats_grid_bab), Ext.fmt(sum.withWords)),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(row1, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(gridCell(getString(R.string.stats_grid_time), timeLabel),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        row2.addView(gridCell(getString(R.string.stats_grid_avg), getString(R.string.stats_chip_avg, sum.avg)),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(row2, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        return card
    }

    /** Satu sel grid: judul kecil + angka tebal Warm Gold (semua dari data nyata). */
    private fun gridCell(title: String, value: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = getDrawable(R.drawable.bg_chip)
        setPadding(dp(10), dp(10), dp(10), dp(10))
        addView(TextView(this@StatsActivity).apply {
            text = title; textSize = 10.5f
            setTextColor(getColor(R.color.text_tertiary))
        })
        addView(TextView(this@StatsActivity).apply {
            text = value; textSize = 16f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.gold_text)); setPadding(0, dp(2), 0, 0)
        })
    }

    private fun unitShort() = when (mode) {
        WordCountEngine.Mode.LITERAL -> getString(R.string.stats_unit_chars)
        WordCountEngine.Mode.CJK -> getString(R.string.stats_unit_cjk)
        WordCountEngine.Mode.WORDS -> getString(R.string.stats_unit_words)
        WordCountEngine.Mode.ALL -> getString(R.string.stats_unit_all)
    }

    /** Rentang tanggal aktif menurut pilihan pengguna. */
    private fun activeDates(): List<String> {
        val today = StatsHistoryStore.dateKey(System.currentTimeMillis())
        return when (rangeIdx) {
            0 -> StatsHistoryStore.rangeDates(System.currentTimeMillis(), 7)
            1 -> StatsHistoryStore.rangeDates(System.currentTimeMillis(), 14)
            2 -> StatsHistoryStore.rangeDates(System.currentTimeMillis(), 30)
            3 -> {
                val c = Calendar.getInstance()
                StatsHistoryStore.rangeDates(System.currentTimeMillis(), c.get(Calendar.DAY_OF_MONTH))
            }
            else -> {
                val days = StatsHistoryStore.days().map { it.date }.filter { it <= today }
                val first = days.firstOrNull() ?: today
                listOf(first, today) // placeholder; diisi di bawah via expand
            }
        }
    }

    private fun dailyPoints(): List<LineChartView.Pt> {
        val snaps = StatsHistoryStore.days().associateBy { it.date }
        val dates = when (rangeIdx) {
            4 -> {
                val today = StatsHistoryStore.dateKey(System.currentTimeMillis())
                val all = snaps.keys.filter { it <= today }.sorted()
                if (all.isEmpty()) listOf(today) else {
                    // Maks 120 titik terakhir agar tetap ringan.
                    all.takeLast(120)
                }
            }
            else -> activeDates()
        }
        var prev = 0
        val out = ArrayList<LineChartView.Pt>(dates.size)
        for (d in dates) {
            val s = snaps[d]
            val v = when (mode) {
                WordCountEngine.Mode.LITERAL -> s?.deltaLit ?: 0
                WordCountEngine.Mode.CJK -> s?.deltaCjk ?: 0
                WordCountEngine.Mode.WORDS -> s?.deltaWords ?: 0
                WordCountEngine.Mode.ALL -> s?.deltaAll ?: 0
            }
            val label = dayLabel(d)
            out.add(LineChartView.Pt(d, label, v, v - prev))
            prev = v
        }
        return out
    }

    /**
     * Label sumbu X (v0.9.34): rentang 7/14 hari → nama hari Indonesia (Sen, Sel,
     * Rab…); rentang panjang → MM/DD. Semua dari tanggal snapshot nyata.
     */
    private fun dayLabel(d: String): String {
        if (rangeIdx <= 1 && d.length >= 10) {
            val cal = Calendar.getInstance()
            runCatching {
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                cal.time = sdf.parse(d)!!
            }
            val names = arrayOf("Min", "Sen", "Sel", "Rab", "Kam", "Jum", "Sab")
            return names[cal.get(Calendar.DAY_OF_WEEK) - 1]
        }
        return if (d.length >= 10) d.substring(5).replace('-', '/') else d
    }

    private fun barData(): List<BarChartView.Bar> = if (barMode == 0) {
        dailyPoints().map { BarChartView.Bar(it.date, it.label, it.value) }
    } else {
        val rows = docs.withIndex().filter { it.value.words > 0 }.takeLast(12)
        rows.map { (i, d) ->
            BarChartView.Bar(d.id, shortTitle(d.title), modeValue(docStats[i]))
        }
    }

    private fun shortTitle(t: String): String = if (t.length > 9) t.take(8) + "…" else t

    // --------------------------------------------------------------- DISTRIBUSI

    private fun renderDistribution() {
        val card = card()
        val segRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            getString(R.string.stats_dist_series) to StatsReport.GroupBy.SERIES,
            getString(R.string.stats_dist_volume) to StatsReport.GroupBy.VOLUME,
            getString(R.string.stats_dist_chapter) to StatsReport.GroupBy.CHAPTER
        ).forEach { (name, g) ->
            val b = pill(name, groupBy == g)
            b.setOnClickListener { if (groupBy != g) { groupBy = g; renderTab() } }
            segRow.addView(b, LinearLayout.LayoutParams(0, dp(34), 1f).apply { rightMargin = dp(4) })
        }
        card.addView(segRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(card)

        if (!loaded) {
            val c = card()
            c.addView(hint(getString(R.string.stats_loading)))
            content.addView(c)
            return
        }

        val groups = distributionRows()
        if (groups.isEmpty()) {
            val c = card()
            c.addView(hint(getString(R.string.stats_dist_empty)))
            content.addView(c)
            return
        }
        val total = groups.sumOf { it.words }

        // Donut beranimasi
        val donutCard = card()
        val donut = DonutChartView(this)
        val palette = DonutChartView.palette(this)
        donut.setData(groups.take(8).mapIndexed { i, g ->
            DonutChartView.Slice(g.id, g.label, g.words, palette[i % palette.size])
        })
        donutCard.addView(donut, LinearLayout.LayoutParams(dp(240), dp(240)).apply {
            gravity = Gravity.CENTER; topMargin = dp(8)
        })
        content.addView(donutCard)

        // Legenda: baris progres tipis + persentase akurat 1 desimal + klik buka
        val legend = card()
        legend.addView(sectionLabel(getString(R.string.stats_dist_legend)))
        groups.forEachIndexed { i, g ->
            legend.addView(legendRow(g.label, g.words, g.pct, palette[i % palette.size]) {
                openGroup(groupBy, g.id, g.label)
            })
        }
        content.addView(legend)
    }

    /** Baris distribusi: label + jumlah + persen + id navigasi. */
    private data class Row(val label: String, val words: Int, val pct: Double, val id: String)

    private fun distributionRows(): List<Row> {
        val agg = LinkedHashMap<String, Pair<Int, String>>()  // key -> (jumlah, id)
        for ((i, d) in docs.withIndex()) {
            if (d.words <= 0) continue
            val key = when (groupBy) {
                StatsReport.GroupBy.SERIES -> d.series
                StatsReport.GroupBy.VOLUME -> d.volume
                else -> d.title
            }
            val id = when (groupBy) {
                StatsReport.GroupBy.SERIES -> d.seriesId
                StatsReport.GroupBy.VOLUME -> d.volumeId
                else -> d.id
            }
            val cur = agg[key] ?: (0 to id)
            agg[key] = (cur.first + modeValue(docStats[i])) to (if (cur.second.isBlank()) id else cur.second)
        }
        val total = agg.values.sumOf { it.first }
        if (total <= 0) return emptyList()
        return agg.entries
            .sortedWith(compareByDescending<Map.Entry<String, Pair<Int, String>>> { it.value.first }
                .thenBy { it.key })
            .map { (key, v) -> Row(key, v.first, round1(v.first * 100.0 / total), v.second) }
    }

    private fun openGroup(by: StatsReport.GroupBy, id: String, label: String) {
        when (by) {
            StatsReport.GroupBy.SERIES ->
                if (id.isNotBlank()) Ext.go(this, SeriesActivity::class.java, "sid" to id, "tab" to "overview")
            StatsReport.GroupBy.VOLUME ->
                if (id.isNotBlank()) Ext.go(this, VolumeActivity::class.java, "vid" to id)
            else ->
                if (id.isNotBlank()) Ext.go(this, EditorActivity::class.java, "cid" to id)
        }
        if (id.isBlank()) Ext.toast(this, getString(R.string.stats_open_missing, label))
    }

    private fun legendRow(label: String, words: Int, pct: Double, color: Int, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(4))
            isClickable = true; isFocusable = true
            setOnClickListener { onClick() }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(View(this).apply { setBackgroundColor(color) },
            LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(8) })
        top.addView(TextView(this).apply {
            text = label; textSize = 13.5f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        top.addView(TextView(this).apply {
            text = "${Ext.fmt(words)} · ${pct1(pct)}"
            textSize = 12.5f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.gold_text))
        })
        row.addView(top)
        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; weightSum = 100f
            background = getDrawable(R.drawable.bg_pbar_track)
        }
        val p = pct.toFloat().coerceIn(0f, 100f)
        if (p > 0f) track.addView(View(this).apply { setBackgroundColor(color) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, p))
        if (p < 100f) track.addView(View(this),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 100f - p))
        row.addView(track, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5)).apply {
            topMargin = dp(6)
        })
        return row
    }

    // --------------------------------------------------------------- BAHASA

    private fun renderLanguages() {
        val head = card()
        head.addView(sectionLabel(getString(R.string.stats_lang_title)))
        val focusBtn = pill(
            if (RecapManager.focusLanguages().isEmpty()) getString(R.string.stats_lang_focus_auto)
            else getString(R.string.stats_lang_focus_on, focusLabel()), true
        )
        focusBtn.setOnClickListener { showFocusDialog() }
        head.addView(focusBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(38)).apply { topMargin = dp(8) })
        content.addView(head)

        if (!loaded) {
            val c = card()
            c.addView(shimmerLine())
            c.addView(hint(getString(R.string.stats_lang_analyzing)))
            content.addView(c)
            return
        }
        val a = analysis
        if (a == null || a.isEmpty) {
            val c = card()
            c.addView(hint(getString(R.string.stats_lang_empty)))
            content.addView(c)
            return
        }

        // Donut bahasa (emas = utama, biru es = Rusia/Sirilik, pastel = lainnya)
        val donutCard = card()
        val donut = DonutChartView(this)
        val palette = DonutChartView.palette(this)
        donut.setData(a.languages.take(8).mapIndexed { i, s ->
            DonutChartView.Slice(s.code, s.label, s.units, palette[i % palette.size])
        })
        donutCard.addView(donut, LinearLayout.LayoutParams(dp(250), dp(250)).apply {
            gravity = Gravity.CENTER; topMargin = dp(8)
        })
        donutCard.addView(TextView(this).apply {
            text = getString(R.string.stats_lang_summary,
                Ext.fmt(a.totalUnits), Ext.fmt(a.totalChars), Ext.fmt(a.neutralChars))
            textSize = 11f; gravity = Gravity.CENTER
            setTextColor(getColor(R.color.text_tertiary)); setPadding(0, dp(8), 0, 0)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(donutCard)

        // Kartu tiap bahasa: nama, persen, jumlah, pills konteks + mini stacked bar
        val listCard = card()
        listCard.addView(sectionLabel(getString(R.string.stats_lang_breakdown)))
        a.languages.forEachIndexed { i, s ->
            listCard.addView(langCard(s, palette[i % palette.size]))
        }
        content.addView(listCard)
    }

    private fun langCard(s: LanguageEngine.LanguageShare, color: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(6))
            isClickable = true
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(View(this).apply { setBackgroundColor(color) },
            LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(8) })
        top.addView(TextView(this).apply {
            text = s.label; textSize = 13.5f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(TextView(this).apply {
            text = "${Ext.fmt(s.units)} · ${pct1(s.percent)}"
            textSize = 12.5f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.gold_text))
        })
        row.addView(top)

        // Mini stacked bar konteks: Dialog / Narasi / Monolog / Judul
        val ctx = listOf(
            LanguageEngine.Context.DIALOG to (s.contexts[LanguageEngine.Context.DIALOG] ?: 0),
            LanguageEngine.Context.NARRATIVE to (s.contexts[LanguageEngine.Context.NARRATIVE] ?: 0),
            LanguageEngine.Context.MONOLOG to (s.contexts[LanguageEngine.Context.MONOLOG] ?: 0),
            LanguageEngine.Context.TITLE to (s.contexts[LanguageEngine.Context.TITLE] ?: 0)
        )
        val ctxTotal = ctx.sumOf { it.second }
        if (ctxTotal > 0) {
            val barColors = listOf(
                getColor(R.color.gold),
                getColor(R.color.text_tertiary),
                0xFFA99BD9.toInt(),
                0xFF7FB4D9.toInt()
            )
            val stack = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; weightSum = ctxTotal.toFloat()
            }
            ctx.forEachIndexed { i, (_, v) ->
                if (v > 0) stack.addView(View(this).apply { setBackgroundColor(barColors[i]) },
                    LinearLayout.LayoutParams(0, dp(5), v.toFloat()))
            }
            row.addView(stack, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5)).apply {
                topMargin = dp(7)
            })
            val pills = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            ctx.forEachIndexed { i, (k, v) ->
                if (v > 0) {
                    pills.addView(TextView(this).apply {
                        text = "${LanguageEngine.contextLabel(k)} ${Ext.fmt(v)}"
                        textSize = 10.5f; setTextColor(getColor(R.color.text_secondary))
                        background = getDrawable(R.drawable.bg_chip)
                        setPadding(dp(8), dp(3), dp(8), dp(3))
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        rightMargin = dp(6); topMargin = dp(6)
                    })
                }
            }
            row.addView(pills)
        }

        row.setOnClickListener {
            if (s.code == "und") showUnknownDialog() else showLangDetail(s)
        }
        return row
    }

    private fun showLangDetail(s: LanguageEngine.LanguageShare) {
        val ctx = s.contexts.entries.sortedByDescending { it.value }.joinToString("\n") {
            "${LanguageEngine.contextLabel(it.key)}: ${Ext.fmt(it.value)}"
        }
        AlertDialog.Builder(this)
            .setTitle(s.label)
            .setMessage(getString(R.string.stats_lang_detail, Ext.fmt(s.units), pct1(s.percent)) +
                (if (ctx.isNotBlank()) "\n\n$ctx" else ""))
            .setPositiveButton(R.string.btn_pahami, null)
            .show()
    }

    /** Dialog contoh potongan yang belum teridentifikasi (ketuk kartu "Tidak diketahui"). */
    private fun showUnknownDialog() {
        val samples = analysis?.unknownSamples.orEmpty()
        val msg = if (samples.isEmpty()) getString(R.string.stats_unk_none)
        else samples.joinToString("\n\n") { "• “$it”" }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.stats_unk_title))
            .setMessage(msg)
            .setPositiveButton(R.string.btn_pahami, null)
            .show()
    }

    /** Fokus Bahasa Naskah: Otomatis + pilihan bahasa (prior constraint nyata). */
    private fun showFocusDialog() {
        val latinCodes = LanguageEngine.LATIN_CODES + listOf("ru", "ja", "zh", "ko", "ar", "th", "hi")
        val codes = latinCodes.filter { it != "und" }.toTypedArray()
        val selected = RecapManager.focusLanguages().toMutableSet()
        val names = codes.map { LanguageEngine.label(it) }.toTypedArray()
        val checked = codes.map { it in selected }.toBooleanArray()

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.stats_focus_title))
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                if (isChecked) selected.add(codes[which]) else selected.remove(codes[which])
            }
            .setPositiveButton(getString(R.string.stats_focus_save)) { _, _ ->
                RecapManager.saveFocusLanguages(selected)
                loaded = false
                renderTab()
                load()   // analisis ulang dengan prior baru
            }
            .setNeutralButton(getString(R.string.stats_focus_auto)) { _, _ ->
                RecapManager.saveFocusLanguages(emptySet())   // Deteksi Otomatis
                loaded = false
                renderTab()
                load()
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    private fun focusLabel(): String =
        RecapManager.focusLanguages().take(2).joinToString(", ") { LanguageEngine.label(it) }
            .let { if (RecapManager.focusLanguages().size > 2) "$it +" else it }

    // ------------------------------------------------------------- menu ⚙️

    private fun showSettingsSheet() {
        val sheet = BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(dp(20), dp(14), dp(20), dp(24))
        }
        box.addView(sheetTitle(getString(R.string.stats_settings_title)))

        fun row(label: String, sub: String, onClick: () -> Unit) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                minimumHeight = dp(52)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
                setOnClickListener { sheet.dismiss(); onClick() }
            }
            r.addView(TextView(this).apply {
                text = label; textSize = 15f
                setTextColor(getColor(R.color.text_primary)); setTypeface(typeface, Typeface.BOLD)
            })
            r.addView(TextView(this).apply {
                text = sub; textSize = 11.5f; setTextColor(getColor(R.color.text_tertiary))
            })
            box.addView(r)
        }

        val ready = RecapManager.readyRecap()
        val archive = RecapManager.archive()
        // v0.9.34: subtitle SELALU membaca ulang nilai terbaru dari storage — bukan
        // variabel lama — sehingga dialog jadwal & label selalu sinkron.
        val freqLabel = getString(when (RecapManager.frequency()) {
            RecapManager.Freq.WEEKLY -> R.string.stats_freq_short_weekly
            RecapManager.Freq.MONTHLY -> R.string.stats_freq_short_monthly
            RecapManager.Freq.YEARLY -> R.string.stats_freq_short_yearly
            RecapManager.Freq.OFF -> R.string.stats_freq_short_off
        })
        row(getString(R.string.stats_menu_recap), getString(R.string.stats_recap_row_sub, freqLabel)) {
            showRecapScheduleDialog()
        }
        row(getString(R.string.stats_menu_archive),
            if (archive.isEmpty()) getString(R.string.stats_menu_archive_none)
            else getString(R.string.stats_menu_archive_count, archive.size)) {
            if (archive.isEmpty()) Ext.toast(this, getString(R.string.stats_menu_archive_none))
            else showRecapArchive(archive)
        }
        row(getString(R.string.stats_menu_focus), focusSummary()) { showFocusDialog() }

        sheet.setContentView(box)
        sheet.show()
    }

    private fun focusSummary(): String =
        if (RecapManager.focusLanguages().isEmpty()) getString(R.string.stats_focus_summary_auto)
        else getString(R.string.stats_focus_summary_on, focusLabel())

    private fun sheetTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 16f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(getColor(R.color.text_primary))
        setPadding(0, dp(6), 0, dp(10))
    }

    private fun showRecapScheduleDialog() {
        val names = arrayOf(
            getString(R.string.recap_freq_weekly), getString(R.string.recap_freq_monthly),
            getString(R.string.recap_freq_yearly), getString(R.string.recap_freq_off)
        )
        // v0.9.34: nilai SEKARANG selalu dibaca ulang dari storage (bukan index lama).
        val cur = RecapManager.frequency()
        val checked = intArrayOf(0, 1, 2, 3).indexOf(when (cur) {
            RecapManager.Freq.WEEKLY -> 0
            RecapManager.Freq.MONTHLY -> 1
            RecapManager.Freq.YEARLY -> 2
            else -> 3
        })
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.recap_freq_title))
            .setSingleChoiceItems(names, checked) { dialog, which ->
                val chosen = when (which) {
                    0 -> RecapManager.Freq.WEEKLY
                    1 -> RecapManager.Freq.MONTHLY
                    2 -> RecapManager.Freq.YEARLY
                    else -> RecapManager.Freq.OFF
                }
                RecapManager.saveFrequency(chosen)   // persist via apply()
                dialog.dismiss()
                refreshRecapBanner()                 // banner & arsip langsung mengikuti jadwal baru
                Ext.toast(this, getString(R.string.stats_freq_saved, freqShort(chosen)))
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    private fun freqShort(f: RecapManager.Freq): String = getString(when (f) {
        RecapManager.Freq.WEEKLY -> R.string.stats_freq_short_weekly
        RecapManager.Freq.MONTHLY -> R.string.stats_freq_short_monthly
        RecapManager.Freq.YEARLY -> R.string.stats_freq_short_yearly
        RecapManager.Freq.OFF -> R.string.stats_freq_short_off
    })

    private fun showRecapArchive(items: List<RecapManager.RecapPeriod>) {
        val names = items.map { it.title }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.stats_archive_title))
            .setItems(names) { _, which ->
                Ext.go(this, RecapActivity::class.java, "key" to items[which].key)
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    // --------------------------------------------------------------- komponen

    private fun card(): LinearLayout {
        val d = dp(16)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = getDrawable(R.drawable.bg_card)
            setPadding(d, d, d, dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text
        textSize = 11f
        setTypeface(typeface, Typeface.BOLD)
        letterSpacing = 0.08f
        setTextColor(getColor(R.color.text_tertiary))
        setPadding(0, dp(4), 0, dp(2))
    }

    private fun hint(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(getColor(R.color.text_tertiary))
        setPadding(0, dp(10), 0, dp(6))
    }

    /** Pil kecil toggle/aksi (bg chip bila aktif, garis tipis bila tidak). */
    private fun pill(label: String, active: Boolean): TextView = TextView(this).apply {
        this.text = label
        gravity = Gravity.CENTER
        textSize = 11.5f
        setTypeface(typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
        setTextColor(getColor(if (active) R.color.gold_ink else R.color.text_secondary))
        background = getDrawable(if (active) R.drawable.bg_btn_primary else R.drawable.bg_chip)
        setPadding(dp(10), 0, dp(10), 0)
    }

    /** Garis progres berkedip halus saat analisis berjalan (bukan UI kaku). */
    private fun shimmerLine(): View {
        val v = View(this).apply {
            background = getDrawable(R.drawable.bg_pbar_progress)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4))
        }
        ValueAnimator.ofFloat(0.25f, 1f).apply {
            duration = 700L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { v.alpha = it.animatedValue as Float }
            start()
        }
        return v
    }

    private fun pct1(v: Double): String = String.format(Locale("in", "ID"), "%.1f%%", v)
    private fun round1(v: Double) = (v * 10.0).toInt() / 10.0
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
