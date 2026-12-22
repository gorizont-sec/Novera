package com.novera.app.ui.timeline

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.data.TimelineEvent
import com.novera.app.ui.adapters.TimelineAdapter
import com.novera.app.util.DetailSheet
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.States

/** TIMELINE — daftar kronologis; filter (Volume/Arc/Karakter/Lokasi sebagai demo); form event. */
class TimelineActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var filter = "Semua"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_timeline)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnFilter).setOnClickListener { filterSheet() }
        buildChips()
        findViewById<View>(R.id.btnAddEvent).setOnClickListener { addEvent() }
        render()
    }

    private fun dip(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildChips() {
        val box = findViewById<LinearLayout>(R.id.tlChips)
        box.removeAllViews()
        listOf("Semua", "Tahun 098", "Tahun 102", "Direncanakan").forEach { c ->
            val t = TextView(this)
            t.text = c
            t.setPadding(dip(13), dip(6), dip(13), dip(6))
            t.minWidth = dip(34); t.gravity = Gravity.CENTER
            t.textSize = 13f; t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
            t.setBackgroundResource(R.drawable.bg_chip)
            t.setTextColor(getColor(if (c == filter) R.color.gold_text else R.color.text_secondary))
            t.setOnClickListener { filter = c; buildChips(); render() }
            box.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dip(34)).apply { rightMargin = dip(8) })
        }
    }

    private fun filterSheet() {
        Dialogs.info(this, "Filter Timeline",
            "Filter berdasarkan Volume, Season, Arc, karakter, dan lokasi akan aktif pada tahap implementasi. Prototype menyediakan filter periode di baris atas.")
    }

    private fun render() {
        val rv = findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvTimeline)
        val state = findViewById<LinearLayout>(R.id.tlState)
        val events = when (filter) {
            "Semua" -> world.timeline
            "Direncanakan" -> world.timeline.filter { it.desc.contains("Direncanakan") }
            else -> world.timeline.filter { it.period.contains(filter) }
        }
        if (events.isEmpty()) {
            rv.visibility = View.GONE; state.visibility = View.VISIBLE
            States.show(state, States.empty(this, R.drawable.ic_clock, "Timeline masih kosong",
                "Catat urutan kejadian cerita di sini — setiap event bisa terhubung ke Bab, Arc, karakter, dan lokasi.",
                "+ Tambah Event") { addEvent() })
        } else {
            rv.visibility = View.VISIBLE; state.visibility = View.GONE
            rv.layoutManager = LinearLayoutManager(this)
            rv.adapter = TimelineAdapter(events) { id -> events.firstOrNull { it.id == id }?.let { detail(it) } }
        }
    }

    private fun detail(e: TimelineEvent) {
        DetailSheet.show(this, e.period, e.name, e.desc, e.rel, "",
            showIllustration = false,
            footnote = "Tautan ke Bab, Arc, karakter, dan lokasi belum aktif di versi ini.")
    }

    private fun addEvent() {
        Dialogs.formSheet(this, "Tambah Event", listOf(
            Triple("Nama event", "", false),
            Triple("Periode (cth. Tahun 102)", "", false),
            Triple("Deskripsi", "", true)
        )) { values ->
            val name = values[0].ifBlank { "Event baru" }
            world.addTimelineEvent(values[1].ifBlank { "Periode belum diatur" }, name, values[2])
            Ext.demoToast(this, "Event ditambahkan")
            filter = "Semua"; buildChips(); render()
        }
    }
}
