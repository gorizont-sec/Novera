package com.novera.app.ui.auth

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.novera.app.R
import com.novera.app.data.Flags
import com.novera.app.ui.files.FolderSetupActivity
import com.novera.app.ui.main.MainActivity
import com.novera.app.util.LibraryFolder

/** ONBOARDING — 3 slide singkat ( nilai utama ), tombol Mulai / Lewati. */
class OnboardingActivity : AppCompatActivity() {

    private val titles by lazy { resources.getStringArray(R.array.onboarding_titles) }
    private val descs by lazy { resources.getStringArray(R.array.onboarding_descs) }
    private val icons = intArrayOf(R.drawable.ic_layers, R.drawable.ic_users, R.drawable.ic_cloud)
    private var idx = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)
        render()
        findViewById<Button>(R.id.btnNext).setOnClickListener {
            if (idx < titles.size - 1) { idx++; render() } else finishFlow()
        }
        findViewById<Button>(R.id.btnSkip).setOnClickListener { finishFlow() }
    }

    private fun render() {
        val art = findViewById<android.widget.ImageView>(R.id.obArt)
        art.setImageResource(icons[idx])
        art.setColorFilter(ContextCompat.getColor(this, R.color.gold))
        findViewById<TextView>(R.id.obTitle).text = titles[idx]
        findViewById<TextView>(R.id.obDesc).text = descs[idx]
        findViewById<Button>(R.id.btnNext).text = if (idx < titles.size - 1) getString(R.string.btn_lanjut) else getString(R.string.btn_mulai)
        val dots = findViewById<LinearLayout>(R.id.obDots)
        dots.removeAllViews()
        titles.indices.forEach { i ->
            val d = androidx.appcompat.widget.AppCompatTextView(this)
            val w = if (i == idx) 40 else 14
            d.layoutParams = android.widget.LinearLayout.LayoutParams(dip(w), dip(7)).apply { rightMargin = dip(7) }
            d.setBackgroundResource(R.drawable.bg_nav_pill)
            d.alpha = if (i == idx) 1f else 0.35f
            dots.addView(d)
        }
    }

    private fun dip(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun finishFlow() {
        Flags.loggedIn = true
        // v0.9.21: undangan pertama memilih folder penyimpanan (cadangan/impor ZIP).
        val next = if (LibraryFolder.isSet) MainActivity::class.java else FolderSetupActivity::class.java
        startActivity(Intent(this, next))
        finish()
    }
}
