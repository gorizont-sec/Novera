package com.novera.app.ui.music

import android.os.Bundle
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.novera.app.R
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.MusicRepo

/**
 * M3RepoFragment (v0.9.28) — REPO Material 3 Expressive: katalog 15 ekstensi sumber
 * (7 berfungsi penuh + 8 diumumkan jujur "Segera") dengan:
 *  - chip filter Semua/Metadata/Unduhan + hitungan nyata (MusicRepo.filterByChip).
 *  - pil pencarian ekstensi (nama/deskripsi).
 *  - pil status nyata: Terinstal (ketuk = lepas, dengan konfirmasi), Pasang (ketuk =
 *    pasang — langsung memengaruhi pemilih sumber pencarian & sheet unduhan), Segera.
 *  - URL repo kustom (MusicRepo.setRepoUrl) yang tersimpan persisten.
 *  - catatan transparansi: lagu penuh legal vs metadata+preview 30 detik.
 */
class M3RepoFragment : Fragment() {

    private var chipIdx = 0 // 0 Semua, 1 Metadata, 2 Unduhan
    private var q = ""

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?,
                              savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_m3_repo, container, false)
    }

    override fun onViewCreated(v: View, savedInstanceState: Bundle?) {
        super.onViewCreated(v, savedInstanceState)
        findViewById<RecyclerView>(R.id.rvRepo).layoutManager = LinearLayoutManager(requireContext())
        v.findViewById<ImageButton>(R.id.btnAddRepo).setOnClickListener { showRepoUrlDialog() }
        v.findViewById<View>(R.id.tvRepoUrl).setOnClickListener { showRepoUrlDialog() }
        val et = v.findViewById<EditText>(R.id.etM3RepoSearch)
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                q = s?.toString()?.trim() ?: ""
                v.findViewById<ImageButton>(R.id.btnClearRepo).visibility =
                    if (q.isEmpty()) View.GONE else View.VISIBLE
                render()
            }
        })
        v.findViewById<ImageButton>(R.id.btnClearRepo).setOnClickListener { et.setText("") }
        M3Motion.collapseHeader(v.findViewById(R.id.m3Title), v.findViewById(R.id.rvRepo))
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : View> findViewById(id: Int): T = requireView().findViewById(id) as T

    private fun chip(text: String, selected: Boolean, onClick: () -> Unit): TextView {
        val d = resources.displayMetrics.density
        val tv = TextView(requireContext())
        tv.text = text
        tv.textSize = 12f
        tv.typeface = android.graphics.Typeface.create(tv.typeface, android.graphics.Typeface.BOLD)
        tv.setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
        tv.setBackgroundResource(if (selected) R.drawable.bg_m3_chip_on else R.drawable.bg_m3_chip)
        tv.setTextColor(requireContext().getColor(if (selected) R.color.gold_text else R.color.text_secondary))
        tv.isClickable = true
        tv.isFocusable = true
        tv.setOnClickListener { onClick() }
        tv.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { marginEnd = (8 * d).toInt() }
        return tv
    }

    private fun render() {
        if (!isAdded) return
        val catalog = MusicRepo.catalog()
        val chips = listOf(
            getString(R.string.m3_filter_all) to catalog.size,
            getString(R.string.m3_res_group_metadata) to MusicRepo.filterByChip(catalog, 1).size,
            getString(R.string.m3_res_group_download) to MusicRepo.filterByChip(catalog, 2).size)
        val chipRow = findViewById<LinearLayout>(R.id.repoChips)
        chipRow.removeAllViews()
        chips.forEachIndexed { i, (label, n) ->
            chipRow.addView(chip("$label ($n)", i == chipIdx) {
                chipIdx = i
                render()
            })
        }

        val installed = MusicRepo.installedIds(requireContext())
        val list = MusicRepo.filterByChip(catalog, chipIdx).filter {
            q.isBlank() || it.name.contains(q, true) || it.desc.contains(q, true)
        }
        findViewById<TextView>(R.id.tvRepoCount).text =
            getString(R.string.m3_repo_count_fmt, list.size)

        val url = MusicRepo.repoUrl(requireContext())
        findViewById<TextView>(R.id.tvRepoUrl).text =
            if (url.isBlank()) getString(R.string.m3_repo_default_url) else url

        val rv = findViewById<RecyclerView>(R.id.rvRepo)
        val empty = findViewById<TextView>(R.id.tvRepoEmpty)
        if (list.isEmpty()) {
            rv.adapter = null
            empty.text = getString(R.string.m3_search_empty_title)
            empty.visibility = View.VISIBLE
        } else {
            empty.visibility = View.GONE
            rv.adapter = M3RepoAdapter(list, installed) { e -> toggle(e, installed) }
        }
    }

    private fun toggle(e: MusicRepo.Ext, installedAtRender: Set<String>) {
        val act = requireActivity()
        val ctx = requireContext()
        if (installedAtRender.contains(e.id)) {
            Dialogs.confirm(ctx, getString(R.string.m3_repo_uninstall_title),
                e.name + "\n\n" + getString(R.string.m3_repo_uninstall_body),
                getString(R.string.m3_repo_uninstall_pos)) {
                MusicRepo.setInstalled(ctx, e.id, false)
                Ext.demoToast(act, e.name + " · " + getString(R.string.m3_repo_install))
                render()
            }
        } else {
            MusicRepo.setInstalled(ctx, e.id, true)
            Ext.demoToast(act, e.name + " · " + getString(R.string.m3_repo_installed))
            render()
        }
    }

    private fun showRepoUrlDialog() {
        val ctx = requireContext()
        Dialogs.formSheet(ctx, getString(R.string.m3_repo_add),
            listOf(Triple(getString(R.string.m3_repo_url_hint),
                MusicRepo.repoUrl(ctx), false))) { values ->
            MusicRepo.setRepoUrl(ctx, values.getOrNull(0) ?: "")
            Ext.demoToast(ctx, getString(R.string.m3_repo_url_saved))
            render()
        }
    }
}
