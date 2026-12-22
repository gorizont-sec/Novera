package com.novera.app.ui.settings

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.NoveraApp
import com.novera.app.R
import com.novera.app.data.Flags
import com.novera.app.util.Ext

/** APPEARANCE — dark/light/system demo; bahasa: struktur siap lokalisasi (EN menyusul). */
class AppearanceActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_appearance)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        fun fill(rowId: Int, title: String, sub: String, dotOn: Boolean, onClick: () -> Unit) {
            val row = findViewById<LinearLayout>(rowId)
            row.removeAllViews()
            val tv = TextView(this).apply {
                text = title; textSize = 14.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.text_primary))
            }
            val tv2 = TextView(this).apply {
                text = sub; textSize = 11.5f; setTextColor(getColor(R.color.text_tertiary))
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(tv); col.addView(tv2)
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(View(this).apply {
                setBackgroundResource(if (dotOn) R.drawable.bg_dot_gold else R.drawable.bg_dot_neutral)
            }, LinearLayout.LayoutParams(dp(10), dp(10)))
            row.setOnClickListener { onClick() }
        }

        fun render() {
            fill(R.id.optDark, "Gelap", "Midnight navy + emas — identitas utama", Flags.theme == "dark") {
                (application as NoveraApp).saveTheme("dark"); render()
            }
            fill(R.id.optLight, "Terang", "Warm off-white — elegan, bukan sekadar dibalik", Flags.theme == "light") {
                (application as NoveraApp).saveTheme("light"); render()
            }
            fill(R.id.optSystem, "Ikuti Sistem", "Mengikuti pengaturan perangkat", Flags.theme == "system") {
                (application as NoveraApp).saveTheme("system"); render()
            }
            fill(R.id.rowLang, "Bahasa UI", "Indonesia aktif · struktur siap lokalisasi (EN menyusul)", false) {
                Ext.toast(this, "Lokalisasi Inggris disiapkan pada tahap implementasi")
            }
        }
        render()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
