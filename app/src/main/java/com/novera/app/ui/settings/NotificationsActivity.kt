package com.novera.app.ui.settings

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.ui.adapters.ActivityAdapter
import com.novera.app.util.Ext
import com.novera.app.util.States

/** NOTIFICATION / ACTIVITY CENTER — aktivitas backup (simulasi), pengingat draft, sistem; baca/belum baca. */
class NotificationsActivity : SimpleSettingsActivity() {
    override val titleText get() = getString(R.string.title_notifications)

    private lateinit var listBox: LinearLayout

    override fun build(content: android.widget.LinearLayout) {
        val world = NovelStore
        label(content, "AKTIVITAS TERBARU")
        content.addView(TextView(this).apply {
            text = "Tandai semua dibaca"; textSize = 12.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.gold_text)); minHeight = dp(40); gravity = android.view.Gravity.CENTER_VERTICAL
            setOnClickListener {
                world.activity.forEach { it.unread = false }
                Ext.demoToast(this@NotificationsActivity, "Semua dibaca")
                renderList()
            }
        }, android.widget.LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        listBox = LinearLayout(this)
        content.addView(listBox, android.widget.LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        renderList()
        noteBox(content, "Notifikasi promosi tidak ada. Pengingat draft hanya muncul bila kamu mengaktifkannya di Notifikasi.")
    }

    private fun renderList() {
        val world = NovelStore
        listBox.removeAllViews()
        if (world.activity.isEmpty()) {
            listBox.addView(States.empty(this, R.drawable.ic_bell, "Tidak ada aktivitas",
                "Aktivitas backup dan pembaruan naskah akan tampil di sini."))
            return
        }
        val rv = androidx.recyclerview.widget.RecyclerView(this)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = ActivityAdapter(world.activity.toList()) {
            Ext.go(this, com.novera.app.ui.main.MainActivity::class.java)
        }
        listBox.addView(rv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(280)))
    }
}
