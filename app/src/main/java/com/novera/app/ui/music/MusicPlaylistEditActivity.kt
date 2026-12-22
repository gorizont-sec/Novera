package com.novera.app.ui.music

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.data.MusicPlaylist
import com.novera.app.util.Ext
import com.novera.app.util.safeIdOrNull

/** J. CREATE / EDIT PLAYLIST — nama wajib, deskripsi opsional, cover gaya (unggah nyata menyusul). */
class MusicPlaylistEditActivity : AppCompatActivity() {

    private var pid: String? = null
    private var coverVariant = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_playlist_edit)
        pid = intent.safeIdOrNull("pid")
        val etName = findViewById<EditText>(R.id.etName)
        val etDesc = findViewById<EditText>(R.id.etDesc)
        val tvTitle = findViewById<TextView>(R.id.tvTitle)
        val preview = findViewById<com.novera.app.util.MusicArt>(R.id.coverPreview)
        preview.variant = coverVariant

        pid?.let { id ->
            MusicMockData.playlist(id)?.let { pl ->
                tvTitle.setText(R.string.music_title_playlist_edit)
                etName.setText(pl.name); etDesc.setText(pl.desc)
                coverVariant = pl.id.hashCode() % 4; preview.variant = coverVariant
            }
        }
        preview.setOnClickListener {
            coverVariant = (coverVariant + 1) % 4
            preview.variant = coverVariant; preview.invalidate()
        }
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSubmit).setOnClickListener {
            val name = etName.text.toString().trim()
            if (name.isEmpty()) {
                findViewById<View>(R.id.errName).visibility = View.VISIBLE
                etName.setBackgroundResource(R.drawable.bg_input_error)
                return@setOnClickListener
            }
            findViewById<View>(R.id.errName).visibility = View.GONE
            etName.setBackgroundResource(R.drawable.bg_input)
            val desc = etDesc.text.toString().trim()
            if (pid != null) {
                MusicMockData.playlist(pid!!)?.let { pl ->
                    pl.name = name; pl.desc = desc
                    // M5: perubahan nama/deskripsi ditulis ke Room.
                    com.novera.app.util.MusicUserStore.updatePlaylist(pl)
                }
                Ext.toast(this, getString(R.string.music_pl_saved))
            } else {
                com.novera.app.util.MusicUserStore.createPlaylist(
                    name, desc, getString(R.string.music_pl_updated_today))
                Ext.toast(this, getString(R.string.music_pl_created))
            }
            finish()
        }
    }
}
