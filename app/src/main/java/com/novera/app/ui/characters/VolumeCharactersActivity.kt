package com.novera.app.ui.characters

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.ui.adapters.RosterAdapter
import com.novera.app.util.Ext
import com.novera.app.util.States
import com.novera.app.util.safeId

/** CHARACTERS IN THIS VOLUME — pilih karakter dari Library global; hapus dari roster ≠ hapus profil. */
class VolumeCharactersActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var vid = "v1"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_volume_characters)
        vid = intent.safeId("vid", "v1")
        val v = world.volume(vid) ?: run { finish(); return }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnAddFromLibrary).setOnClickListener { pickFromLibrary() }
        findViewById<TextView>(R.id.tvSub).text = "Volume ${v.no.toString().padStart(2, '0')} — ${v.title}"
        render()
    }

    private fun render() {
        val roster = world.volChars.filter { it.volId == vid }
        val rv = findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvRoster)
        val empty = findViewById<LinearLayout>(R.id.rosterEmpty)
        if (roster.isEmpty()) {
            rv.visibility = View.GONE; empty.visibility = View.VISIBLE
            States.show(empty, States.empty(this, R.drawable.ic_users, "Belum ada karakter di Volume ini",
                "Tambahkan dari Character Library global, atau buat karakter baru.",
                "+ Tambah dari Library") { pickFromLibrary() })
        } else {
            rv.visibility = View.VISIBLE; empty.visibility = View.GONE
            rv.layoutManager = LinearLayoutManager(this)
            rv.adapter = RosterAdapter(world, roster) { chId ->
                val c = world.character(chId)!!
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Hapus dari Volume?")
                    .setMessage("\u201c${c.name}\u201d akan dihapus dari roster Volume ini, tetapi profil utamanya tetap ada di Character Library.")
                    .setNegativeButton(R.string.btn_batal, null)
                    .setPositiveButton("Hapus dari Volume") { _, _ ->
                        world.removeFromRoster(vid, chId)
                        Ext.toast(this, "Dihapus dari Volume — profil utama tetap aman")
                        render()
                    }
                    .show()
            }
        }
    }

    private fun pickFromLibrary() {
        val inRoster = world.volChars.filter { it.volId == vid }.map { it.chId }.toSet()
        val candidates = world.characters.filter { it.seriesId == (world.volume(vid)?.seriesId ?: "s1") && it.id !in inRoster }
        if (candidates.isEmpty()) {
            Ext.toast(this, "Semua karakter Library sudah ada di roster ini")
            return
        }
        val names = candidates.map { "${it.name} · ${it.role}" }.toTypedArray()
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Pilih karakter dari Library")
            .setItems(names) { _, which ->
                val c = candidates[which]
                world.addToRoster(vid, c.id)
                Ext.toast(this, "${c.name} ditambahkan ke Volume")
                render()
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }
}
