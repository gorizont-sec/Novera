package com.novera.app.ui.files

import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.novera.app.R
import com.novera.app.data.ChKind
import com.novera.app.data.Chapter
import com.novera.app.data.NovelStore
import com.novera.app.ui.editor.EditorActivity
import com.novera.app.util.Ext
import com.novera.app.util.LibraryArchive
import com.novera.app.util.LibraryFolder
import com.novera.app.util.NovelArchive
import com.novera.app.util.chapterLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * MANAJEMEN BERKAS (tahap 4 perombakan, v0.9.21).
 *
 * Satu layar untuk hierarki nyata naskah: Series → Volume → Season → Arc → Bab.
 * Baris bisa dibuka/tutup, dicari, diganti namanya, dan Bab bisa dipindahkan ke Volume lain.
 * Kartu atas memegang folder penyimpanan (SAF) yang dipakai untuk cadangan ZIP dan impor ZIP.
 */
class FileManagerActivity : AppCompatActivity() {

    private lateinit var tree: LinearLayout
    private lateinit var tvEmpty: TextView
    private lateinit var tvFolder: TextView
    private lateinit var tvFolderHint: TextView
    private lateinit var etSearch: EditText
    private lateinit var btnExport: MaterialButton
    private lateinit var btnImport: MaterialButton
    private lateinit var btnPick: MaterialButton

    private val expanded = mutableSetOf<String>()
    private var expandedOnce = false
    private var query = ""
    private var busy = false

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        LibraryFolder.set(this, uri)
        renderFolder()
        toast(getString(R.string.files_folder_ok, LibraryFolder.name))
    }

    private val pickZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        importZip(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_file_manager)
        tree = findViewById(R.id.treeContent)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvFolder = findViewById(R.id.tvFolder)
        tvFolderHint = findViewById(R.id.tvFolderHint)
        etSearch = findViewById(R.id.etSearch)
        btnExport = findViewById(R.id.btnExportZip)
        btnImport = findViewById(R.id.btnImportZip)
        btnPick = findViewById(R.id.btnPickFolder)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvTitle).text = getString(R.string.title_files)

        btnPick.setOnClickListener { pickFolder.launch(null) }
        btnExport.setOnClickListener { exportZip() }
        btnImport.setOnClickListener { pickZip.launch(arrayOf("*/*")) }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim() ?: ""
                renderTree()
            }
        })

        renderFolder()
        renderTree()
    }

    override fun onResume() {
        super.onResume()
        if (::tree.isInitialized) renderTree()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    // ----------------------------------------------------------- kartu folder

    private fun renderFolder() {
        tvFolder.text = if (LibraryFolder.isSet) LibraryFolder.name else getString(R.string.files_folder_unset)
        tvFolderHint.text = getString(
            if (LibraryFolder.isSet) R.string.files_folder_hint else R.string.files_folder_hint_unset
        )
    }

    private fun setBusy(value: Boolean) {
        busy = value
        btnExport.isEnabled = !value
        btnImport.isEnabled = !value
        btnPick.isEnabled = !value
        if (value) toast(getString(R.string.files_busy))
    }

    // --------------------------------------------------------------- hierarki

    private fun renderTree() {
        tree.removeAllViews()
        tvEmpty.visibility = View.GONE
        val q = query.lowercase(Locale.ROOT)

        if (q.isNotEmpty()) {
            renderSearch(q)
            return
        }

        val series = NovelStore.series
        if (series.isEmpty()) {
            showEmpty(getString(R.string.files_empty_body))
            return
        }
        if (!expandedOnce) {
            series.forEach { expanded += "s:${it.id}" }
            expandedOnce = true
        }
        series.forEach { s ->
            val volumes = NovelStore.volOf(s.id)
            val chapters = NovelStore.docsOf(s.id)
            row(
                depth = 0,
                title = s.title,
                sub = getString(R.string.files_series_sub, volumes.size, chapters.size),
                open = "s:${s.id}" in expanded,
                onToggle = { toggle("s:${s.id}") },
                onLongClick = {
                    rename(s.title, R.string.files_rename) { name ->
                        s.title = name
                        NovelStore.update(s)
                        toast(getString(R.string.files_rename_done))
                    }
                }
            )
            if ("s:${s.id}" in expanded) {
                volumes.forEach { v ->
                    val vChapters = NovelStore.orderedDocs(v.id)
                    row(
                        depth = 1,
                        title = getString(R.string.files_volume_row, v.no, v.title),
                        sub = getString(R.string.files_count_sub, vChapters.size),
                        open = "v:${v.id}" in expanded,
                        onToggle = { toggle("v:${v.id}") },
                        onLongClick = {
                            rename(v.title, R.string.files_rename) { name ->
                                v.title = name
                                NovelStore.update(v)
                                toast(getString(R.string.files_rename_done))
                            }
                        }
                    )
                    if ("v:${v.id}" in expanded) renderVolume(v.id, 2)
                }
            }
        }
    }

    private fun renderVolume(volumeId: String, depth: Int) {
        val chapters = NovelStore.chaptersOfVol(volumeId)
        val loose = order(chapters.filter { it.seasonId == null && it.arcId == null })
        val arcs = NovelStore.arcsOfVolume(volumeId).filter { it.seasonId == null }
        val seasons = NovelStore.seasonsOf(volumeId)

        loose.forEach { chapterRow(it, depth) }
        arcs.forEach { a ->
            val arcChapters = order(chapters.filter { it.arcId == a.id })
            row(
                depth = depth,
                title = getString(R.string.files_arc_row, a.no, a.title),
                sub = getString(R.string.files_count_sub, arcChapters.size),
                open = "a:${a.id}" in expanded,
                onToggle = { toggle("a:${a.id}") },
                onLongClick = {
                    rename(a.title, R.string.files_rename) { name ->
                        a.title = name
                        NovelStore.update(a)
                        toast(getString(R.string.files_rename_done))
                    }
                }
            )
            if ("a:${a.id}" in expanded) arcChapters.forEach { chapterRow(it, depth + 1) }
        }
        seasons.forEach { se ->
            val seasonChapters = order(chapters.filter { it.seasonId == se.id && it.arcId == null })
            row(
                depth = depth,
                title = getString(R.string.files_season_row, se.no, se.title),
                sub = getString(R.string.files_count_sub, seasonChapters.size),
                open = "sn:${se.id}" in expanded,
                onToggle = { toggle("sn:${se.id}") },
                onLongClick = {
                    rename(se.title, R.string.files_rename) { name ->
                        se.title = name
                        NovelStore.update(se)
                        toast(getString(R.string.files_rename_done))
                    }
                }
            )
            if ("sn:${se.id}" in expanded) {
                seasonChapters.forEach { chapterRow(it, depth + 1) }
                NovelStore.arcsOf(se.id).forEach { a ->
                    val arcChapters = order(chapters.filter { it.arcId == a.id })
                    row(
                        depth = depth + 1,
                        title = getString(R.string.files_arc_row, a.no, a.title),
                        sub = getString(R.string.files_count_sub, arcChapters.size),
                        open = "a:${a.id}" in expanded,
                        onToggle = { toggle("a:${a.id}") },
                        onLongClick = {
                            rename(a.title, R.string.files_rename) { name ->
                                a.title = name
                                NovelStore.update(a)
                                toast(getString(R.string.files_rename_done))
                            }
                        }
                    )
                    if ("a:${a.id}" in expanded) arcChapters.forEach { chapterRow(it, depth + 2) }
                }
            }
        }
    }

    /** Hasil pencarian: daftar datar dengan judul dan jalur lengkap. */
    private fun renderSearch(q: String) {
        var hits = 0
        NovelStore.series.forEach { s ->
            if (s.title.lowercase(Locale.ROOT).contains(q)) {
                hits++
                searchRow(s.title, getString(R.string.files_kind_series), null)
            }
        }
        NovelStore.volumes.forEach { v ->
            val series = NovelStore.seriesById(v.seriesId)
            if (v.title.lowercase(Locale.ROOT).contains(q) || series?.title?.lowercase(Locale.ROOT)?.contains(q) == true) {
                if (v.title.lowercase(Locale.ROOT).contains(q)) {
                    hits++
                    searchRow(getString(R.string.files_volume_row, v.no, v.title), getString(R.string.files_kind_volume), series?.title)
                }
            }
        }
        NovelStore.seasons.forEach { se ->
            if (se.title.lowercase(Locale.ROOT).contains(q)) {
                hits++
                searchRow(getString(R.string.files_season_row, se.no, se.title), getString(R.string.files_kind_season), NovelStore.volume(se.volId)?.title)
            }
        }
        NovelStore.arcs.forEach { a ->
            if (a.title.lowercase(Locale.ROOT).contains(q)) {
                hits++
                searchRow(getString(R.string.files_arc_row, a.no, a.title), getString(R.string.files_kind_arc), null)
            }
        }
        NovelStore.chapters.forEach { c ->
            if (c.title.lowercase(Locale.ROOT).contains(q)) {
                hits++
                val vol = NovelStore.volume(c.volId)
                val path = listOfNotNull(NovelStore.seriesById(vol?.seriesId ?: "")?.title, vol?.title).joinToString(" / ")
                searchRow(
                    chapterTitle(c),
                    getString(R.string.files_kind_chapter),
                    path.takeIf { it.isNotBlank() }
                ) { openChapter(c) }
            }
        }
        if (hits == 0) showEmpty(getString(R.string.files_search_empty))
    }

    private fun toggle(key: String) {
        if (!expanded.remove(key)) expanded += key
        renderTree()
    }

    private fun order(list: List<Chapter>): List<Chapter> = list.sortedBy {
        when (it.kind) {
            ChKind.PROLOG -> -1
            ChKind.EPILOG -> 9_999_999
            ChKind.BAB -> it.no ?: 0
        }
    }

    private fun chapterTitle(c: Chapter): String =
        c.title.ifBlank { chapterLabel(c.no, c.kind) }

    // ---------------------------------------------------------------- baris UI

    private fun showEmpty(text: String) {
        tvEmpty.text = text
        tvEmpty.visibility = View.VISIBLE
    }

    private fun row(
        depth: Int,
        title: String,
        sub: String?,
        open: Boolean,
        onToggle: () -> Unit,
        onLongClick: (() -> Unit)? = null
    ) {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12) + depth * dp(16), dp(11), dp(10), dp(11))
            isClickable = true
            isFocusable = true
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                foreground = ContextCompat.getDrawable(this@FileManagerActivity, tv.resourceId)
            }
        }
        line.addView(labelColumn(title, sub, depth == 0), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        line.addView(TextView(this).apply {
            text = if (open) "▾" else "▸"
            textSize = 12f
            setTextColor(getColor(R.color.text_tertiary))
            setPadding(dp(8), 0, 0, 0)
        })
        line.setOnClickListener { onToggle() }
        if (onLongClick != null) line.setOnLongClickListener { onLongClick?.invoke(); true }
        tree.addView(line)
    }

    private fun chapterRow(c: Chapter, depth: Int) {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12) + depth * dp(16), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                foreground = ContextCompat.getDrawable(this@FileManagerActivity, tv.resourceId)
            }
        }
        line.addView(
            labelColumn(chapterTitle(c), getString(R.string.files_chapter_sub, c.words), false),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        line.setOnClickListener { openChapter(c) }
        line.setOnLongClickListener { chapterActions(c); true }
        tree.addView(line)
    }

    private fun searchRow(title: String, kind: String, parent: String?, onOpen: (() -> Unit)? = null) {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(10), dp(10))
            if (onOpen != null) {
                isClickable = true
                isFocusable = true
            }
        }
        val sub = if (parent.isNullOrBlank()) kind else "$kind · $parent"
        line.addView(labelColumn(title, sub, false), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        onOpen?.let { line.setOnClickListener { it() } }
        tree.addView(line)
    }

    private fun labelColumn(title: String, sub: String?, bold: Boolean): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = title
            textSize = if (bold) 15f else 13.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (!sub.isNullOrBlank()) {
            col.addView(TextView(this).apply {
                text = sub
                textSize = 11.5f
                setTextColor(getColor(R.color.text_tertiary))
                setPadding(0, dp(2), 0, 0)
            })
        }
        return col
    }

    // ----------------------------------------------------------------- aksi bab

    private fun openChapter(c: Chapter) {
        Ext.go(this, EditorActivity::class.java, "cid" to c.id)
    }

    private fun chapterActions(c: Chapter) {
        val items = arrayOf(getString(R.string.files_rename), getString(R.string.files_move))
        MaterialAlertDialogBuilder(this)
            .setTitle(chapterTitle(c))
            .setItems(items) { _, which ->
                if (which == 0) rename(c.title, R.string.files_rename) { name ->
                    c.title = name
                    NovelStore.update(c)
                    toast(getString(R.string.files_rename_done))
                } else move(c)
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    private fun move(c: Chapter) {
        val seriesId = NovelStore.volume(c.volId)?.seriesId
        val targets = NovelStore.volumes.filter { it.seriesId == seriesId && it.id != c.volId }
        if (targets.isEmpty()) {
            toast(getString(R.string.files_move_empty))
            return
        }
        val labels = targets.map { "Vol ${it.no} — ${it.title}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.files_move_title)
            .setMessage(R.string.files_move_body)
            .setItems(labels) { _, which ->
                NovelStore.moveChapter(c.id, targets[which].id, null, null)
                toast(getString(R.string.files_move_done))
                renderTree()
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    /** Input satu baris untuk mengganti nama dokumen apa pun. */
    private fun rename(current: String, titleRes: Int, apply: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(current)
            setSelection(current.length)
            hint = getString(R.string.files_rename_hint)
            setSingleLine(true)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(titleRes)
            .setView(input)
            .setPositiveButton(R.string.btn_simpan) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty() && name != current) {
                    apply(name)
                    renderTree()
                }
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    // ---------------------------------------------------------- cadangan & impor

    private fun exportZip() {
        val folder = LibraryFolder.uri
        if (folder == null) {
            toast(getString(R.string.files_need_folder))
            pickFolder.launch(null)
            return
        }
        if (busy) return
        val entries = NovelArchive.plan(
            NovelStore.series.toList(),
            NovelStore.volumes.toList(),
            NovelStore.seasons.toList(),
            NovelStore.arcs.toList(),
            NovelStore.chapters.toList()
        )
        if (entries.isEmpty()) {
            toast(getString(R.string.files_export_empty))
            return
        }
        val name = NovelArchive.backupName(System.currentTimeMillis())
        setBusy(true)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { LibraryArchive.export(this@FileManagerActivity, folder, name, entries) }
            }
            setBusy(false)
            result
                .onSuccess { toast(getString(R.string.files_export_ok, it, entries.size)) }
                .onFailure { toast(getString(R.string.files_export_fail)) }
        }
    }

    private fun importZip(uri: Uri) {
        if (busy) return
        setBusy(true)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { LibraryArchive.importFrom(this@FileManagerActivity, uri) }
            }
            setBusy(false)
            result
                .onSuccess { count ->
                    if (count <= 0) {
                        toast(getString(R.string.files_import_empty))
                    } else {
                        expanded.clear()
                        NovelStore.series.forEach { expanded += "s:${it.id}" }
                        expandedOnce = true
                        renderTree()
                        toast(getString(R.string.files_import_ok, count))
                    }
                }
                .onFailure { toast(getString(R.string.files_import_fail)) }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
