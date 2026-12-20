package com.novera.app.ui.history

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.HistoryItem
import com.novera.app.data.NovelStore
import com.novera.app.ui.editor.EditorActivity
import com.novera.app.ui.notes.NoteEditActivity
import com.novera.app.ui.series.SeriesActivity
import com.novera.app.util.Ext
import com.novera.app.util.HistoryTimeline
import com.novera.app.util.States
import kotlin.math.roundToInt

/**
 * RIWAYAT (v0.9.23) — perubahan nyata dari Room.
 *
 * Sumbernya `NovelStore.history`: 60 baris terakhir dari `updatedAt` bab, catatan, dan
 * Series. Tidak ada data contoh; daftar kosong berarti memang belum ada perubahan.
 * Baris dikelompokkan per hari oleh [HistoryTimeline] (murni Kotlin, diuji di JVM).
 */
class HistoryActivity : AppCompatActivity() {

    private val world get() = NovelStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun dip(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun render() {
        val content = findViewById<LinearLayout>(R.id.historyContent)
        val state = findViewById<LinearLayout>(R.id.historyState)
        val scroll = findViewById<View>(R.id.historyScroll)
        content.removeAllViews()
        val now = System.currentTimeMillis()
        val groups = HistoryTimeline.group(world.history, now)
        if (groups.isEmpty()) {
            scroll.visibility = View.GONE
            state.visibility = View.VISIBLE
            States.show(
                state,
                States.empty(
                    this, R.drawable.ic_clock,
                    getString(R.string.history_empty),
                    getString(R.string.history_empty_desc)
                )
            )
            return
        }
        scroll.visibility = View.VISIBLE
        state.visibility = View.GONE
        for ((bucket, items) in groups) {
            content.addView(sectionLabel(bucket.label))
            for (item in items) content.addView(row(item, now))
        }
    }

    private fun sectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 11f
        letterSpacing = 0.08f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(getColor(R.color.text_tertiary))
        setPadding(dip(2), dip(14), dip(2), dip(6))
    }

    private fun row(item: HistoryItem, now: Long): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_card)
            setPadding(dip(14), dip(12), dip(14), dip(12))
            isClickable = true
            isFocusable = true
        }
        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_tile_neutral)
            addView(ImageView(this@HistoryActivity).apply {
                setImageResource(iconOf(item.kind))
                setColorFilter(getColor(R.color.text_secondary))
                contentDescription = null
            }, LinearLayout.LayoutParams(dip(18), dip(18)))
        }, LinearLayout.LayoutParams(dip(36), dip(36)))

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = item.title
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        col.addView(TextView(this).apply {
            text = item.subtitle
            textSize = 11.5f
            setTextColor(getColor(R.color.text_secondary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dip(12)
        })
        card.addView(TextView(this).apply {
            text = HistoryTimeline.timeLabel(item.updatedAt, now)
            textSize = 11f
            setTextColor(getColor(R.color.text_tertiary))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dip(8)
        })

        card.setOnClickListener { open(item) }
        return card
    }

    private fun iconOf(kind: String): Int = when (kind) {
        NovelStore.KIND_NOTE -> R.drawable.ic_note
        NovelStore.KIND_SERIES -> R.drawable.ic_book
        else -> R.drawable.ic_file_text
    }

    /** Buka item; bila sudah dihapus, beri tahu jujur (tidak membuka layar kosong). */
    private fun open(item: HistoryItem) {
        when (item.kind) {
            NovelStore.KIND_CHAPTER -> {
                if (world.chapter(item.id) == null) return missing()
                Ext.go(this, EditorActivity::class.java, "cid" to item.id)
            }
            NovelStore.KIND_NOTE -> {
                if (world.notes.none { it.id == item.id }) return missing()
                Ext.go(this, NoteEditActivity::class.java, "nid" to item.id)
            }
            NovelStore.KIND_SERIES -> {
                if (world.seriesById(item.id) == null) return missing()
                Ext.go(this, SeriesActivity::class.java, "sid" to item.id, "tab" to "overview")
            }
        }
    }

    private fun missing() {
        android.widget.Toast.makeText(this, getString(R.string.history_missing), android.widget.Toast.LENGTH_SHORT).show()
    }
}
