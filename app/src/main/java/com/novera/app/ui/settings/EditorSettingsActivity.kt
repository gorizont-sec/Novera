package com.novera.app.ui.settings

import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R

/** EDITOR SETTINGS — font, ukuran, line-height, fokus mode. Pilihan tersimpan saat integrasi. */
class EditorSettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor_settings)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        val tvPreview = findViewById<TextView>(R.id.tvPreview)
        // v0.9.16: slider memakai WavySeekBar — gelombang berjalan saat digeser,
        // diam saat dilepas (hemat baterai) dan selalu diam bila reduced motion aktif.
        val sbSize = findViewById<com.novera.app.util.WavySeekBar>(R.id.sbSize)
        val sbLine = findViewById<com.novera.app.util.WavySeekBar>(R.id.sbLine)
        val tvSize = findViewById<TextView>(R.id.tvSizeVal)
        val tvLine = findViewById<TextView>(R.id.tvLineVal)
        sbSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                val size = p + 14   // rentang 14..22sp; offset di kode karena android:min baru berlaku API 26 (minSdk 24)
                tvSize.text = "${size}sp"; tvPreview.textSize = size.toFloat()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { sbSize.setWaveRunning(true) }
            override fun onStopTrackingTouch(sb: SeekBar?) { sbSize.setWaveRunning(false) }
        })
        sbLine.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                val step = p + 6    // rentang 6..16 (offset di kode; lihat catatan di atas)
                val lh = String.format(java.util.Locale.ROOT, "%.2f", 1.2f + step * 0.05f)
                tvLine.text = "${lh}x"
                tvPreview.setLineSpacing(0f, 1.2f + step * 0.05f)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { sbLine.setWaveRunning(true) }
            override fun onStopTrackingTouch(sb: SeekBar?) { sbLine.setWaveRunning(false) }
        })
        findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swFocusDefault)
            .setOnCheckedChangeListener { _, c ->
                com.novera.app.util.Ext.demoToast(this, if (c) "Mode fokus default aktif (Demo)" else "Mode fokus default nonaktif")
            }
    }
}
