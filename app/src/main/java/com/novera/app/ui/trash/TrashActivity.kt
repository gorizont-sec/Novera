package com.novera.app.ui.trash

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.data.TrashItem
import com.novera.app.util.Dialogs
import com.novera.app.util.HistoryTimeline
import com.novera.app.util.States
import kotlin.math.roundToInt

/**
 * TEMPAT SAMPAH (v0.9.23, +Catatan v0.9.24) — Bab dan Catatan yang dihapus,
 * tersimpan di tabel Room `trash_entry`.
 *
 * Menghapus Bab atau Catatan TIDAK menghapus data langsung: salinan lengkapnya masuk
 * ke sini. Pemulihan membuat Bab baru di Volume asal (atau Catatan baru); bila Volume
 * sudah hilang, pemulihan Bab ditolak dan pengguna diberi tahu.
 */
class TrashActivity : AppCompatActivity() {

    private val world get() = NovelStore

    private fun isNote(item: TrashItem) = item.kind.equals(NovelStore.KIND_NOTE, ignoreCase = true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_trash)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnEmptyAll).setOnClickListener { confirmEmptyAll() }
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun dip(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun render() {
        val content = findViewById<LinearLayout>(R.id.trashContent)
        val state = findViewById<LinearLayout>(R.id.trashState)
        val scroll = findViewById<View>(R.id.trashScroll)
        val emptyAll = findViewById<View>(R.id.btnEmptyAll)
        content.removeAllViews()
        val items = world.trash
        emptyAll.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        if (items.isEmpty()) {
            scroll.visibility = View.GONE
            state.visibility = View.VISIBLE
            States.show(
                state,
                States.empty(
                    this, R.drawable.ic_trash,
                    getString(R.string.trash_empty),
                    getString(R.string.trash_empty_desc)
                )
            )
            return
        }
        scroll.visibility = View.VISIBLE
        state.visibility = View.GONE
        val now = System.currentTimeMillis()
        for (item in items) content.addView(row(item, now))
    }

    private fun row(item: TrashItem, now: Long): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card)
            setPadding(dip(14), dip(12), dip(14), dip(12))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_tile_neutral)
            addView(ImageView(this@TrashActivity).apply {
                setImageResource(if (isNote(item)) R.drawable.ic_note else R.drawable.ic_file_text)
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
        col.addView(TextView(this).apply {
            text = getString(R.string.trash_deleted_at, HistoryTimeline.timeLabel(item.deletedAt, now))
            textSize = 11f
            setTextColor(getColor(R.color.text_tertiary))
        })
        head.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dip(12)
        })
        card.addView(head)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        actions.addView(actionButton(getString(R.string.trash_delete), R.drawable.bg_btn_soft, R.color.text_primary) {
            confirmPurge(item)
        })
        actions.addView(actionButton(getString(R.string.trash_restore), R.drawable.bg_btn_primary, R.color.gold_ink) {
            restore(item)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dip(38)).apply {
            leftMargin = dip(8)
        })
        card.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dip(10)
        })
        return card
    }

    private fun actionButton(text: String, bg: Int, color: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 12.5f
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(color))
            setBackgroundResource(bg)
            setPadding(dip(14), 0, dip(14), 0)
            minWidth = dip(92)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun restore(item: TrashItem) {
        val note = isNote(item)
        world.restoreTrash(item.id) { ok ->
            val msg = when {
                ok && note -> R.string.trash_restored_note
                ok -> R.string.trash_restored
                note -> R.string.trash_restore_failed_note
                else -> R.string.trash_restore_failed
            }
            Toast.makeText(this, getString(msg), Toast.LENGTH_SHORT).show()
            render()
        }
    }

    private fun confirmPurge(item: TrashItem) {
        Dialogs.confirm(
            this,
            getString(R.string.trash_confirm_title),
            getString(R.string.trash_confirm_body)
        ) {
            world.purgeTrash(item.id) { render() }
        }
    }

    private fun confirmEmptyAll() {
        Dialogs.confirm(
            this,
            getString(R.string.trash_confirm_all_title),
            getString(R.string.trash_confirm_all_body)
        ) {
            world.emptyTrash { render() }
        }
    }
}
