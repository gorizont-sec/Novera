package com.novera.app.ui.series

import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.data.Season
import com.novera.app.util.Ext
import com.novera.app.util.safeId

/** CREATE SEASON — Season opsional di dalam Volume. */
class CreateSeasonActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var vid = "v1"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_season)
        vid = intent.safeId("vid", "v1")
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        val etNo = findViewById<EditText>(R.id.etNo)
        val etTitle = findViewById<EditText>(R.id.etTitle)
        etNo.setText((world.seasonsOf(vid).size + 1).toString())
        findViewById<View>(R.id.btnSubmit).setOnClickListener {
            val title = etTitle.text.toString().trim()
            if (title.isEmpty()) {
                findViewById<View>(R.id.errTitle).visibility = View.VISIBLE
                return@setOnClickListener
            }
            world.createSeason(vid, etNo.text.toString().toIntOrNull() ?: 1, title,
                findViewById<EditText>(R.id.etSummary).text.toString().trim(), "draft")
            Ext.toast(this, "Season dibuat")
            finish()
        }
    }
}
