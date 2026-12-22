package com.novera.app.ui.music

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.util.Ext
import com.novera.app.util.MusicRepo

/**
 * RepoActivity (v0.9.11) — layar "Repo Sumber": katalog ekstensi metadata/unduhan
 * Music Novera (referensi Proposal 3 & 4).
 * - Chip filter Semua/Metadata/Unduhan + hitungan "N ekstensi".
 * - Setiap kartu: ikon, nama + chip versi, deskripsi, pil status:
 *   "Terinstal" (ketuk untuk melepas) / "Pasang" (ketuk untuk memasang) /
 *   "Segera" (belum ada backend — jujur, tidak bisa dipasang).
 * - Efek nyata: sumber yang dilepas hilang dari pemilih sumber pencarian
 *   (MusicNetActivity) & sheet "Download Dari"; dipasang lagi → kembali.
 * - Tombol tautan kanan-atas: dialog URL repo kustom (jejak sumber, tersimpan).
 */
class MusicRepoActivity : AppCompatActivity() {

    private var chip = 0  // 0 Semua, 1 Metadata, 2 Unduhan
    private var adapter: RepoAdapter? = null
    private var countLabel: TextView? = null
    private var chipAll: TextView? = null
    private var chipMeta: TextView? = null
    private var chipDl: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music_repo)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        countLabel = findViewById(R.id.repoCount)
        chipAll = findViewById(R.id.repoChipAll)
        chipMeta = findViewById(R.id.repoChipMeta)
        chipDl = findViewById(R.id.repoChipDl)
        chipAll?.setOnClickListener { setChip(0) }
        chipMeta?.setOnClickListener { setChip(1) }
        chipDl?.setOnClickListener { setChip(2) }
        val rv = findViewById<RecyclerView>(R.id.repoRv)
        rv.layoutManager = LinearLayoutManager(this)
        adapter = RepoAdapter()
        rv.adapter = adapter
        findViewById<View>(R.id.btnRepoLink).setOnClickListener { repoLinkDialog() }
        refresh()
    }

    private fun setChip(c: Int) {
        chip = c
        refresh()
    }

    private fun refresh() {
        val catalog = MusicRepo.catalog()
        val shown = MusicRepo.filterByChip(catalog, chip)
        adapter?.list = shown
        adapter?.notifyDataSetChanged()
        countLabel?.text = getString(R.string.music_repo_count, shown.size)
        val sel = getColor(R.color.text_primary)
        val dim = getColor(R.color.text_secondary)
        chipAll?.setTextColor(if (chip == 0) sel else dim)
        chipMeta?.setTextColor(if (chip == 1) sel else dim)
        chipDl?.setTextColor(if (chip == 2) sel else dim)
    }

    private fun repoLinkDialog() {
        val box = EditText(this)
        box.hint = getString(R.string.music_repo_link_hint)
        box.setText(MusicRepo.repoUrl(this))
        box.textSize = 13f
        box.setPadding(48, 32, 48, 24)
        AlertDialog.Builder(this)
            .setTitle(R.string.music_repo_link_cd)
            .setMessage(R.string.music_repo_link_body)
            .setView(box)
            .setPositiveButton(R.string.music_act_save) { _, _ ->
                MusicRepo.setRepoUrl(this, box.text.toString())
                Ext.toast(this, getString(R.string.music_repo_link_saved))
            }
            .setNegativeButton(R.string.music_act_cancel, null)
            .show()
    }

    inner class RepoAdapter : RecyclerView.Adapter<RepoVH>() {
        var list: List<MusicRepo.Ext> = emptyList()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RepoVH =
            RepoVH(LayoutInflater.from(parent.context).inflate(R.layout.item_music_repo, parent, false))

        override fun getItemCount(): Int = list.size

        override fun onBindViewHolder(h: RepoVH, position: Int) {
            val ext = list[position]
            h.icon.setImageResource(ext.icon)
            h.icon.setColorFilter(getColor(R.color.gold_text))
            h.name.text = ext.name
            h.version.text = ext.version
            h.desc.text = ext.desc
            val installed = !ext.soon && MusicRepo.isInstalled(this@MusicRepoActivity, ext.id)
            when {
                installed -> {
                    h.action.text = getString(R.string.music_repo_installed)
                    h.action.setTextColor(getColor(R.color.success_text))
                    h.action.setBackgroundResource(R.drawable.bg_pill_soft)
                    h.action.alpha = 1f
                    h.action.setOnClickListener {
                        MusicRepo.setInstalled(this@MusicRepoActivity, ext.id, false)
                        Ext.toast(this@MusicRepoActivity,
                            getString(R.string.music_repo_toast_off, ext.name))
                        refresh()
                    }
                }
                ext.soon -> {
                    h.action.text = getString(R.string.music_repo_soon)
                    h.action.setTextColor(getColor(R.color.text_tertiary))
                    h.action.setBackgroundResource(R.drawable.bg_pill_soft)
                    h.action.alpha = 0.5f
                    h.action.setOnClickListener {
                        Ext.toast(this@MusicRepoActivity,
                            getString(R.string.music_repo_soon_toast, ext.name))
                    }
                }
                else -> {
                    h.action.text = getString(R.string.music_repo_install)
                    h.action.setTextColor(getColor(R.color.gold_ink))
                    h.action.setBackgroundResource(R.drawable.bg_btn_primary)
                    h.action.alpha = 1f
                    h.action.setOnClickListener {
                        MusicRepo.setInstalled(this@MusicRepoActivity, ext.id, true)
                        Ext.toast(this@MusicRepoActivity,
                            getString(R.string.music_repo_toast_on, ext.name))
                        refresh()
                    }
                }
            }
        }
    }

    class RepoVH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.repoIcon)
        val name: TextView = v.findViewById(R.id.repoName)
        val version: TextView = v.findViewById(R.id.repoVersion)
        val desc: TextView = v.findViewById(R.id.repoDesc)
        val action: TextView = v.findViewById(R.id.repoAction)
    }
}
