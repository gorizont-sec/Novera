package com.novera.app.ui.files

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.novera.app.R
import com.novera.app.data.ChKind
import com.novera.app.data.Chapter
import com.novera.app.data.NovelStore
import com.novera.app.data.Series
import com.novera.app.ui.editor.EditorActivity
import com.novera.app.util.BackupPrefs
import com.novera.app.util.BackupRunner
import com.novera.app.util.Ext
import com.novera.app.util.LibraryArchive
import com.novera.app.util.LibraryFolder
import com.novera.app.util.NovelArchive
import com.novera.app.util.NoveraBackup
import com.novera.app.util.StoreBus
import com.novera.app.util.chapterLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import java.util.Locale

/**
 * MANAJEMEN BERKAS (v0.9.40 — perombakan penuh + perbaikan reaktivitas).
 *
 * Layar satu atap untuk:
 * - Kartu status: folder SAF + izin (peringatan bila dicabut), cadangan terakhir,
 *   jadwal auto-backup berikutnya, jumlah/ukuran ZIP — aksi nyata satu ketukan
 *   (Backup Now / Restore-Import / Ganti folder / Pengaturan cadangan).
 * - Tab NASKAH: hierarki Series → Volume → Season → Arc → Bab berikon + metadata
 *   (jumlah, kata, tanggal), breadcrumb hidup, pencarian, dan menu sortir.
 * - Tab CADANGAN (ZIP): seluruh ZIP nyata di folder SAF dengan badge AUTO/MANUAL
 *   dan menu Pulihkan / Lihat Isi Arsip / Bagikan / Hapus.
 *
 * v0.9.40:
 * 1. Tab aktif memakai emas hangat di atas pil navy (sebelumnya `gold_ink`
 *    hampir hitam di atas latar navy gelap — teks "Naskah" nyaris tak terbaca).
 * 2. Kartu status + daftar naskah ikut menyegar setiap kali data berubah
 *    (restore/backup), jadi "Backup terakhir: belum ada" dan "Belum ada naskah"
 *    tidak lagi menggantung padahal data & ZIP sudah ada.
 * 3. Bila belum pernah backup di perangkat ini tetapi folder sudah berisi ZIP
 *    (mis. setelah clear data), cadangan terbaru di folder ditampilkan.
 */
class FileManagerActivity : AppCompatActivity() {

    private enum class Tab { FILES, BACKUPS }
    private enum class SortMode(val label: String) {
        NAME_ASC("Nama A–Z"), NAME_DESC("Nama Z–A"),
        NEWEST("Terbaru"), OLDEST("Terlama"), LARGEST("Terbesar / Terbanyak kata")
    }

    private lateinit var contentList: LinearLayout
    private lateinit var llBreadcrumb: LinearLayout
    private lateinit var tvEmpty: TextView
    private lateinit var tvFolderName: TextView
    private lateinit var badgeFolder: TextView
    private lateinit var icFolderState: ImageView
    private lateinit var tvBackupInfo: TextView
    private lateinit var tabFiles: TextView
    private lateinit var tabBackups: TextView
    private lateinit var etSearch: EditText
    private lateinit var btnBackupNow: com.google.android.material.button.MaterialButton
    private lateinit var btnRestoreZip: com.google.android.material.button.MaterialButton
    private lateinit var btnPick: ImageButton

    private val expanded = mutableSetOf<String>()
    private var expandedOnce = false
    private var query = ""
    private var busy = false
    private var tab = Tab.FILES
    private var sort = SortMode.NAME_ASC
    private var backupJob: Job? = null
    /** Jejak breadcrumb dari simpul terakhir yang dibuka: (kunci, label). */
    private var trail: List<Pair<String, String>> = emptyList()
    /** v0.9.40: teks dasar kartu cadangan (statistik ZIP dilampirkan async). */
    private var backupInfoBase: String = ""

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        LibraryFolder.set(this, uri)
        renderFolderCard()
        toast(getString(R.string.files_folder_ok, LibraryFolder.name))
        // v0.9.35: folder baru dipilih → langsung tawarkan pemulihan bila ada cadangan.
        RestoreOffer.offerIfFound(this)
    }

    val pickZipLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        RestoreOffer.restoreZip(this, uri)
    }

    fun openZipPicker() {
        pickZipLauncher.launch(arrayOf("application/zip", "*/*"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_file_manager)
        contentList = findViewById(R.id.contentList)
        llBreadcrumb = findViewById(R.id.llBreadcrumb)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvFolderName = findViewById(R.id.tvFolderName)
        badgeFolder = findViewById(R.id.badgeFolder)
        icFolderState = findViewById(R.id.icFolderState)
        tvBackupInfo = findViewById(R.id.tvBackupInfo)
        tabFiles = findViewById(R.id.tabFiles)
        tabBackups = findViewById(R.id.tabBackups)
        etSearch = findViewById(R.id.etSearch)
        btnBackupNow = findViewById(R.id.btnBackupNow)
        btnRestoreZip = findViewById(R.id.btnRestoreZip)
        btnPick = findViewById(R.id.btnPickFolder)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnBackupSettings).setOnClickListener {
            Ext.go(this, com.novera.app.ui.tools.BackupActivity::class.java)
        }

        btnPick.setOnClickListener { pickFolder.launch(null) }
        btnBackupNow.setOnClickListener { backupNow() }
        btnRestoreZip.setOnClickListener { openZipPicker() }
        tabFiles.setOnClickListener { switchTab(Tab.FILES) }
        tabBackups.setOnClickListener { switchTab(Tab.BACKUPS) }
        findViewById<ImageButton>(R.id.btnSort).setOnClickListener { showSortMenu() }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim() ?: ""
                renderAll()
            }
        })

        applyTabStyle()
        renderFolderCard()
        renderAll()
        // v0.9.40: layar ini reaktif — hasil restore/backup langsung terlihat,
        // termasuk kartu status ("Backup terakhir") dan daftar naskah.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                StoreBus.changes.collect {
                    // Activity (bukan Fragment): jangan menggambar setelah layar ditutup.
                    if (!isFinishing && !isDestroyed) {
                        renderFolderCard()
                        renderAll()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::contentList.isInitialized) {
            renderFolderCard()
            renderAll()
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun switchTab(next: Tab) {
        tab = next
        applyTabStyle()
        renderAll()
    }

    /**
     * v0.9.40: tab aktif = `gold_text` (emas hangat) di atas `bg_pill_soft`
     * (pil navy). Sebelumnya memakai `gold_ink` (#201A0B, hampir hitam) di atas
     * navy gelap sehingga teks "Naskah" nyaris tak terbaca.
     */
    private fun applyTabStyle() {
        val filesActive = tab == Tab.FILES
        tabFiles.setBackgroundResource(if (filesActive) R.drawable.bg_pill_soft else R.drawable.bg_chip)
        tabFiles.setTextColor(getColor(if (filesActive) R.color.gold_text else R.color.text_secondary))
        tabBackups.setBackgroundResource(if (!filesActive) R.drawable.bg_pill_soft else R.drawable.bg_chip)
        tabBackups.setTextColor(getColor(if (!filesActive) R.color.gold_text else R.color.text_secondary))
    }

    private fun showSortMenu() {
        val pm = PopupMenu(this, findViewById(R.id.btnSort))
        SortMode.entries.forEachIndexed { i, m -> pm.menu.add(0, i, i, m.label) }
        pm.setOnMenuItemClickListener { item ->
            sort = SortMode.entries[item.itemId]
            renderAll()
            true
        }
        pm.show()
    }

    // ------------------------------------------------------ kartu status atas

    private fun renderFolderCard() {
        val set = LibraryFolder.isSet
        tvFolderName.text = if (set) LibraryFolder.name else getString(R.string.files_folder_unset)
        val valid = set && BackupRunner.folderValid(this)
        when {
            !set -> {
                badgeFolder.text = getString(R.string.bk_folder_unset)
                badgeFolder.setTextColor(getColor(R.color.warning))
                badgeFolder.setBackgroundResource(R.drawable.bg_badge_revisi)
                icFolderState.setImageResource(R.drawable.ic_folder)
                icFolderState.setColorFilter(getColor(R.color.warning))
            }
            !valid -> {
                badgeFolder.text = getString(R.string.bk_folder_revoke)
                badgeFolder.setTextColor(getColor(R.color.error))
                badgeFolder.setBackgroundResource(R.drawable.bg_badge_draft)
                icFolderState.setImageResource(R.drawable.ic_alert)
                icFolderState.setColorFilter(getColor(R.color.error))
            }
            else -> {
                badgeFolder.text = getString(R.string.bk_folder_ok)
                badgeFolder.setTextColor(getColor(R.color.gold_ink))
                badgeFolder.setBackgroundResource(R.drawable.bg_badge_selesai)
                icFolderState.setImageResource(R.drawable.ic_folder)
                icFolderState.setColorFilter(getColor(R.color.gold))
            }
        }
        // Status cadangan terakhir + jadwal — dari BackupPrefs (nyata).
        val prefs = BackupPrefs.get(this)
        val last = if (prefs.lastBackupEpochMs > 0) {
            getString(
                R.string.bk_last_line,
                DateFormat.format("d MMM yyyy · HH:mm", Date(prefs.lastBackupEpochMs)).toString(),
                LibraryArchive.sizeLabel(prefs.lastBackupSizeBytes),
                if (BackupPrefs.lastBackupMode(this) == BackupPrefs.BackupMode.AUTO) "AUTO" else "MANUAL"
            )
        } else getString(R.string.bk_last_none)
        val next = if (prefs.autoEnabled && prefs.freq != BackupPrefs.Freq.MANUAL) {
            getString(R.string.bk_next_line, prefs.freq.label)
        } else getString(R.string.bk_next_manual)
        backupInfoBase = "$last\n$next"
        tvBackupInfo.text = backupInfoBase
        fetchZipStats()
    }

    /** Hitung jumlah + ukuran ZIP nyata di folder (async, tanpa blokir kartu). */
    private fun fetchZipStats() {
        backupJob?.cancel()
        backupJob = lifecycleScope.launch(Dispatchers.IO) {
            val files = runCatching { BackupRunner.listBackups(this@FileManagerActivity) }.getOrDefault(emptyList())
            val total = files.sumOf { it.sizeBytes }
            val newest = files.maxByOrNull { it.epochMs }
            withContext(Dispatchers.Main) {
                if (!isFinishing && !isDestroyed) {
                    // v0.9.40: setelah clear data, BackupPrefs kosong padahal folder sudah
                    // berisi ZIP. Tampilkan cadangan terbaru di folder agar status tidak
                    // jujur menggantung di "Backup terakhir: belum ada".
                    val newestLine = if (
                        BackupPrefs.get(this@FileManagerActivity).lastBackupEpochMs <= 0 &&
                        newest != null && newest.epochMs > 0
                    ) {
                        "\n" + getString(
                            R.string.bk_folder_newest,
                            DateFormat.format("d MMM yyyy · HH:mm", Date(newest.epochMs)).toString(),
                            LibraryArchive.sizeLabel(newest.sizeBytes)
                        )
                    } else ""
                    tvBackupInfo.text = backupInfoBase + newestLine + "\n" +
                        getString(R.string.bk_zip_stats, files.size, LibraryArchive.sizeLabel(total))
                }
            }
        }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        btnBackupNow.isEnabled = !value
        btnRestoreZip.isEnabled = !value
        btnPick.isEnabled = !value
        if (value) toast(getString(R.string.files_busy))
    }

    // ------------------------------------------------------------ Backup Now

    private fun backupNow() {
        if (busy) return
        if (!LibraryFolder.isSet) {
            toast(getString(R.string.files_need_folder))
            pickFolder.launch(null)
            return
        }
        if (!BackupRunner.folderValid(this)) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.bk_folder_revoke_title)
                .setMessage(R.string.bk_folder_revoke_body)
                .setPositiveButton(R.string.bk_change_folder) { _, _ -> pickFolder.launch(null) }
                .setNegativeButton(R.string.btn_batal, null)
                .show()
            return
        }
        setBusy(true)
        lifecycleScope.launch(Dispatchers.IO) {
            val result = BackupRunner.runBackup(this@FileManagerActivity, BackupPrefs.BackupMode.MANUAL)
            withContext(Dispatchers.Main) {
                setBusy(false)
                result
                    .onSuccess { (name, size) ->
                        toast(getString(R.string.bk_backup_ok, name, LibraryArchive.sizeLabel(size)))
                        renderFolderCard()
                        renderAll()
                    }
                    .onFailure { toast(getString(R.string.files_export_fail)) }
            }
        }
    }

    // ---------------------------------------------------------------- render

    private fun renderAll() {
        tvEmpty.visibility = View.GONE
        if (tab == Tab.BACKUPS) {
            llBreadcrumb.removeAllViews()
            renderZipTab()
        } else if (query.isNotEmpty()) {
            llBreadcrumb.removeAllViews()
            renderSearch(query.lowercase(Locale.ROOT))
        } else {
            renderTree()
        }
    }

    private fun showEmpty(text: String) {
        tvEmpty.text = text
        tvEmpty.visibility = View.VISIBLE
        contentList.removeAllViews()
    }

    // --------------------------------------------------- tab CADANGAN (ZIP)

    private fun renderZipTab() {
        contentList.removeAllViews()
        val files = runCatching { BackupRunner.listBackups(this) }.getOrDefault(emptyList())
        if (files.isEmpty()) {
            showEmpty(getString(R.string.bk_zip_empty))
            return
        }
        val sorted = when (sort) {
            SortMode.NAME_ASC -> files.sortedBy { it.name.lowercase(Locale.ROOT) }
            SortMode.NAME_DESC -> files.sortedByDescending { it.name.lowercase(Locale.ROOT) }
            SortMode.NEWEST, SortMode.OLDEST, SortMode.LARGEST -> files.sortedByDescending { it.epochMs }
        }
        sorted.forEach { f ->
            val row = fileListRow(
                title = f.name,
                sub = buildString {
                    if (f.epochMs > 0) append(DateFormat.format("d MMM yyyy · HH:mm", Date(f.epochMs)))
                    else append("—")
                    append(" · ").append(LibraryArchive.sizeLabel(f.sizeBytes))
                },
                iconRes = R.drawable.ic_archive,
                iconTint = R.color.gold_text,
                badge = if (f.mode == BackupPrefs.BackupMode.AUTO) "AUTO" else "MANUAL"
            )
            val moreButton = row.getChildAt(row.childCount - 1)
            moreButton.setOnClickListener { v -> zipMenu(v, f.name) }
            row.setOnClickListener { zipMenu(moreButton, f.name) }
            contentList.addView(row)
        }
    }

    private fun zipMenu(anchor: View, name: String) {
        val pm = PopupMenu(this, anchor)
        pm.menu.add(R.string.bk_zip_restore).setOnMenuItemClickListener {
            confirmRestore(name); true
        }
        pm.menu.add(R.string.bk_zip_inspect).setOnMenuItemClickListener { inspectZip(name); true }
        pm.menu.add(R.string.bk_zip_share).setOnMenuItemClickListener {
            lifecycleScope.launch(Dispatchers.IO) {
                val ok = runCatching { BackupRunner.listBackups(this@FileManagerActivity) }
                    .getOrDefault(emptyList()).any { it.name == name } &&
                    BackupRunner.shareBackup(this@FileManagerActivity, name)
                withContext(Dispatchers.Main) { if (!ok) toast(getString(R.string.bk_share_fail)) }
            }
            true
        }
        pm.menu.add(R.string.bk_zip_delete).setOnMenuItemClickListener {
            Dialogs.confirm(this, getString(R.string.bk_zip_delete),
                getString(R.string.bk_zip_delete_body, name)) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val ok = BackupRunner.deleteBackup(this@FileManagerActivity, name)
                    withContext(Dispatchers.Main) {
                        toast(if (ok) getString(R.string.bk_zip_deleted) else getString(R.string.bk_zip_delete_fail))
                        renderFolderCard()
                        renderAll()
                    }
                }
            }
            true
        }
        pm.show()
    }

    private fun confirmRestore(name: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.bk_zip_restore)
            .setMessage(getString(R.string.bk_restore_confirm_body, name))
            .setPositiveButton(R.string.bk_restore_latest) { _, _ ->
                RestoreOffer.restoreZip(this, BackupRunner.documentUriOf(name))
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    private fun inspectZip(name: String) {
        val uri = BackupRunner.documentUriOf(name) ?: return
        setBusy(true)
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val entries = BackupRunner.readZipEntries(this@FileManagerActivity, uri)
                val manifest = entries.keys.firstOrNull { it.endsWith(NoveraBackup.MANIFEST_NAME) }
                val counts = if (manifest != null) {
                    runCatching {
                        val c = org.json.JSONObject(String(entries[manifest]!!, Charsets.UTF_8)).optJSONObject("counts")
                        c?.let { obj -> buildMap { obj.keys().forEach { k -> put(k, obj.optInt(k)) } } }
                    }.getOrNull()
                } else null
                (counts?.let { NoveraBackup.summaryLine(it) } ?: getString(R.string.bk_legacy_zip)) to
                    entries.keys.take(40).toList()
            }
            withContext(Dispatchers.Main) {
                setBusy(false)
                result
                    .onSuccess { (summary, sample) ->
                        MaterialAlertDialogBuilder(this@FileManagerActivity)
                            .setTitle(name)
                            .setMessage("$summary\n\n${getString(R.string.bk_zip_entries, sample.size)}\n${sample.joinToString("\n")}")
                            .setPositiveButton(R.string.btn_batal, null)
                            .show()
                    }
                    .onFailure { toast(getString(R.string.bk_zip_corrupt)) }
            }
        }
    }

    // --------------------------------------------------------- tab NASKAH

    private fun renderTree() {
        contentList.removeAllViews()
        val series = NovelStore.series
        if (series.isEmpty()) {
            showEmpty(getString(R.string.files_empty_body))
            llBreadcrumb.removeAllViews()
            return
        }
        if (!expandedOnce) {
            series.forEach { expanded += "s:${it.id}" }
            expandedOnce = true
        }
        renderBreadcrumb()
        val ordered = when (sort) {
            SortMode.NAME_ASC -> series.sortedBy { it.title.lowercase(Locale.ROOT) }
            SortMode.NAME_DESC -> series.sortedByDescending { it.title.lowercase(Locale.ROOT) }
            SortMode.NEWEST, SortMode.OLDEST, SortMode.LARGEST -> series.sortedByDescending { it.updated }
        }
        ordered.forEach { s ->
            val volumes = NovelStore.volOf(s.id)
            val chapters = NovelStore.docsOf(s.id)
            seriesRow(s, volumes.size, chapters.size)
            if ("s:${s.id}" in expanded) {
                volumes.sortedBy { it.no }.forEach { v ->
                    val vChapters = NovelStore.orderedDocs(v.id)
                    folderRow(
                        key = "v:${v.id}", depth = 1, icon = R.drawable.ic_layers,
                        title = getString(R.string.files_volume_row, v.no, v.title),
                        sub = getString(R.string.files_volume_meta, vChapters.size, Ext.fmt(vChapters.sumOf { it.words })),
                        trailLabel = getString(R.string.files_volume_row, v.no, v.title)
                    )
                    if ("v:${v.id}" in expanded) renderVolume(v.id, 2)
                }
            }
        }
    }

    private fun renderVolume(volumeId: String, depth: Int) {
        val chapters = NovelStore.chaptersOfVol(volumeId)
        val loose = sortChapters(chapters.filter { it.seasonId == null && it.arcId == null })
        val arcs = NovelStore.arcsOfVolume(volumeId).filter { it.seasonId == null }
        val seasons = NovelStore.seasonsOf(volumeId)

        loose.forEach { chapterRow(it, depth) }
        arcs.sortedBy { it.no }.forEach { a ->
            val arcChapters = sortChapters(chapters.filter { it.arcId == a.id })
            folderRow(
                key = "a:${a.id}", depth = depth, icon = R.drawable.ic_arc,
                title = getString(R.string.files_arc_row, a.no, a.title),
                sub = getString(R.string.files_count_sub, arcChapters.size),
                trailLabel = getString(R.string.files_arc_row, a.no, a.title)
            )
            if ("a:${a.id}" in expanded) arcChapters.forEach { chapterRow(it, depth + 1) }
        }
        seasons.sortedBy { it.no }.forEach { se ->
            val seasonChapters = sortChapters(chapters.filter { it.seasonId == se.id && it.arcId == null })
            folderRow(
                key = "sn:${se.id}", depth = depth, icon = R.drawable.ic_calendar,
                title = getString(R.string.files_season_row, se.no, se.title),
                sub = getString(R.string.files_count_sub, seasonChapters.size),
                trailLabel = getString(R.string.files_season_row, se.no, se.title)
            )
            if ("sn:${se.id}" in expanded) {
                seasonChapters.forEach { chapterRow(it, depth + 1) }
                NovelStore.arcsOf(se.id).sortedBy { it.no }.forEach { a ->
                    val arcChapters = sortChapters(chapters.filter { it.arcId == a.id })
                    folderRow(
                        key = "a:${a.id}", depth = depth + 1, icon = R.drawable.ic_arc,
                        title = getString(R.string.files_arc_row, a.no, a.title),
                        sub = getString(R.string.files_count_sub, arcChapters.size),
                        trailLabel = getString(R.string.files_arc_row, a.no, a.title)
                    )
                    if ("a:${a.id}" in expanded) arcChapters.forEach { chapterRow(it, depth + 2) }
                }
            }
        }
    }

    private fun sortChapters(list: List<Chapter>): List<Chapter> = when (sort) {
        SortMode.NAME_ASC -> list.sortedBy { it.title.lowercase(Locale.ROOT) }
        SortMode.NAME_DESC -> list.sortedByDescending { it.title.lowercase(Locale.ROOT) }
        SortMode.NEWEST, SortMode.OLDEST -> list.sortedByDescending { it.updated }
        SortMode.LARGEST -> list.sortedByDescending { it.words }
    }

    /** Pencarian datar: series/volume/season/arc/bab + ZIP yang cocok. */
    private fun renderSearch(q: String) {
        contentList.removeAllViews()
        var hits = 0
        NovelStore.series.forEach { s ->
            if (s.title.lowercase(Locale.ROOT).contains(q)) {
                hits++
                searchRow(s.title, getString(R.string.files_kind_series), null, R.drawable.ic_book) {
                    Ext.go(this, com.novera.app.ui.series.SeriesActivity::class.java, "sid" to s.id)
                }
            }
        }
        NovelStore.volumes.forEach { v ->
            if (v.title.lowercase(Locale.ROOT).contains(q)) {
                hits++
                searchRow(
                    getString(R.string.files_volume_row, v.no, v.title),
                    getString(R.string.files_kind_volume),
                    NovelStore.seriesById(v.seriesId)?.title, R.drawable.ic_layers
                ) {
                    Ext.go(this, com.novera.app.ui.series.VolumeActivity::class.java, "vid" to v.id)
                }
            }
        }
        NovelStore.seasons.forEach { se ->
            if (se.title.lowercase(Locale.ROOT).contains(q)) {
                hits++
                searchRow(
                    getString(R.string.files_season_row, se.no, se.title),
                    getString(R.string.files_kind_season),
                    NovelStore.volume(se.volId)?.title, R.drawable.ic_calendar, null
                )
            }
        }
        NovelStore.arcs.forEach { a ->
            if (a.title.lowercase(Locale.ROOT).contains(q)) {
                hits++
                searchRow(
                    getString(R.string.files_arc_row, a.no, a.title),
                    getString(R.string.files_kind_arc),
                    null, R.drawable.ic_arc
                ) {
                    Ext.go(this, com.novera.app.ui.series.ArcActivity::class.java, "aid" to a.id)
                }
            }
        }
        NovelStore.chapters.forEach { c ->
            if (c.title.lowercase(Locale.ROOT).contains(q)) {
                hits++
                val vol = NovelStore.volume(c.volId)
                val path = listOfNotNull(NovelStore.seriesById(vol?.seriesId ?: "")?.title, vol?.title)
                    .joinToString(" / ")
                searchRow(
                    chapterTitle(c), getString(R.string.files_kind_chapter),
                    path.takeIf { it.isNotBlank() }, R.drawable.ic_file_text
                ) { openChapter(c) }
            }
        }
        runCatching { BackupRunner.listBackups(this) }.getOrDefault(emptyList()).forEach { f ->
            if (f.name.lowercase(Locale.ROOT).contains(q)) {
                hits++
                searchRow(
                    f.name, "ZIP", LibraryArchive.sizeLabel(f.sizeBytes),
                    R.drawable.ic_archive
                ) { confirmRestore(f.name) }
            }
        }
        if (hits == 0) showEmpty(getString(R.string.files_search_empty))
    }

    private fun toggle(key: String, label: String?) {
        if (!expanded.remove(key)) {
            expanded += key
            label?.let { rebuildTrail(key, it) }
        } else {
            trail = emptyList()
        }
        renderAll()
    }

    private fun rebuildTrail(key: String, label: String) {
        // Bangun rantai dari kunci: sn: → v: → s:
        val list = mutableListOf<Pair<String, String>>("root" to getString(R.string.bk_crumb_root))
        val seasonId = key.removePrefix("sn:")
        val arcId = key.removePrefix("a:")
        val volumeId = key.removePrefix("v:")
        val seriesId = key.removePrefix("s:")
        when {
            key.startsWith("sn:") -> {
                val season = NovelStore.season(seasonId) ?: return
                val vol = NovelStore.volume(season.volId) ?: return
                NovelStore.seriesById(vol.seriesId)?.let { s -> list += "s:${s.id}" to s.title }
                list += "v:${vol.id}" to getString(R.string.files_volume_row, vol.no, vol.title)
                list += key to label
            }
            key.startsWith("a:") -> {
                val arc = NovelStore.arc(arcId) ?: return
                val vol = arc.volumeId?.let { NovelStore.volume(it) } ?: return
                NovelStore.seriesById(vol.seriesId)?.let { s -> list += "s:${s.id}" to s.title }
                list += "v:${vol.id}" to getString(R.string.files_volume_row, vol.no, vol.title)
                list += key to label
            }
            key.startsWith("v:") -> {
                val vol = NovelStore.volume(volumeId) ?: return
                NovelStore.seriesById(vol.seriesId)?.let { s -> list += "s:${s.id}" to s.title }
                list += key to label
            }
            key.startsWith("s:") -> {
                val s = NovelStore.seriesById(seriesId) ?: return
                list += key to s.title
            }
        }
        trail = list
    }

    private fun renderBreadcrumb() {
        llBreadcrumb.removeAllViews()
        val crumbs = if (trail.isNotEmpty()) trail else listOf("root" to getString(R.string.bk_crumb_root))
        crumbs.forEachIndexed { index, (key, label) ->
            if (index > 0) {
                llBreadcrumb.addView(TextView(this).apply {
                    text = "›"
                    textSize = 11f
                    setTextColor(getColor(R.color.text_tertiary))
                    setPadding(dp(6), 0, dp(6), 0)
                })
            }
            llBreadcrumb.addView(TextView(this).apply {
                text = label
                textSize = 11.5f
                setTypeface(typeface, Typeface.BOLD)
                // Lint ResourceAsColor: setTextColor() menerima warna ARGB, bukan ID resource.
                setTextColor(ContextCompat.getColor(this@FileManagerActivity, if (index == crumbs.lastIndex) R.color.gold_text else R.color.text_secondary))
                setOnClickListener {
                    if (key == "root") {
                        expanded.clear()
                        trail = emptyList()
                        // v0.9.35 (fix): baca langsung dari store — `series` milik renderTree()
                        NovelStore.series.forEach { expanded += "s:${it.id}" }
                    } else {
                        // Tutup simpul di bawah crumb ini
                        collapseBelow(key)
                        trail = trail.takeWhile { it.first != key } + (key to label)
                    }
                    renderAll()
                }
            })
        }
    }

    private fun collapseBelow(key: String) {
        val prefix = when {
            key == "root" -> ""
            key.startsWith("s:") -> "v:|sn:|a:"
            key.startsWith("v:") -> "sn:|a:"
            key.startsWith("sn:") -> "a:"
            else -> ""
        }
        if (prefix.isEmpty() && key != "root") return
        val prefixes = prefix.split("|").filter { it.isNotBlank() }
        expanded.removeAll { k -> prefixes.any { k.startsWith(it) } }
    }

    // ------------------------------------------------------------- baris UI

    private fun seriesRow(s: Series, volCount: Int, chapterCount: Int) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(8), dp(8))
            setBackgroundResource(R.drawable.bg_card)
            isClickable = true; isFocusable = true
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                foreground = ContextCompat.getDrawable(this@FileManagerActivity, tv.resourceId)
            }
        }
        // Sampul mini nyata (CoverArt mendukung gambar hasil restore)
        row.addView(com.novera.app.util.CoverArt(this).apply {
            variant = s.cover; title = ""
            imagePath = s.coverPath
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(51)).apply { rightMargin = dp(10) }
        })
        row.addView(labelColumn(s.title, getString(R.string.files_series_meta, volCount, chapterCount, Ext.fmt(NovelStore.wordsOf(s.id)), s.updated), true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = if ("s:${s.id}" in expanded) "▾" else "▸"
            textSize = 12f
            setTextColor(getColor(R.color.text_tertiary))
            setPadding(dp(8), 0, 0, 0)
        })
        row.setOnClickListener { toggle("s:${s.id}", s.title) }
        row.setOnLongClickListener { v -> seriesMenu(v, s); true }
        contentList.addView(row)
        space(6)
    }

    private fun seriesMenu(anchor: View, s: Series) {
        val pm = PopupMenu(this, anchor)
        pm.menu.add(R.string.bk_action_open).setOnMenuItemClickListener {
            Ext.go(this, com.novera.app.ui.series.SeriesActivity::class.java, "sid" to s.id); true
        }
        pm.menu.add(R.string.files_rename).setOnMenuItemClickListener {
            rename(s.title) { name -> s.title = name; NovelStore.update(s); toast(getString(R.string.files_rename_done)); renderAll() }; true
        }
        pm.menu.add(R.string.bk_action_info).setOnMenuItemClickListener {
            infoDialog(s.title, getString(
                R.string.bk_info_series,
                NovelStore.volOf(s.id).size, NovelStore.docsOf(s.id).size, Ext.fmt(NovelStore.wordsOf(s.id)), s.status, s.lang
            )); true
        }
        pm.menu.add(R.string.bk_action_export).setOnMenuItemClickListener {
            exportSeriesZip(s); true
        }
        pm.menu.add(R.string.bk_action_trash).setOnMenuItemClickListener {
            Dialogs.confirm(this, getString(R.string.bk_action_trash),
                getString(R.string.bk_trash_series_body, s.title)) {
                NovelStore.deleteSeries(s.id)
                toast(getString(R.string.bk_trash_done))
                renderAll()
            }; true
        }
        pm.show()
    }

    private fun exportSeriesZip(s: Series) {
        val folder = LibraryFolder.uri
        if (folder == null) { toast(getString(R.string.files_need_folder)); pickFolder.launch(null); return }
        val entries = NovelArchive.plan(
            listOf(s), NovelStore.volOf(s.id),
            NovelStore.seasons.filter { se -> NovelStore.volOf(s.id).any { it.id == se.volId } },
            NovelStore.arcs.filter { a -> NovelStore.volOf(s.id).any { it.id == a.volumeId } },
            NovelStore.docsOf(s.id)
        )
        if (entries.isEmpty()) { toast(getString(R.string.files_export_empty)); return }
        val name = NovelArchive.backupName(System.currentTimeMillis())
            .replace("Novera-backup-", "Novera-${NovelArchive.clean(s.title).take(20)}-")
        setBusy(true)
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching { LibraryArchive.export(this@FileManagerActivity, folder, name, entries) }
            withContext(Dispatchers.Main) {
                setBusy(false)
                result.onSuccess { toast(getString(R.string.files_export_ok, it, entries.size)) }
                    .onFailure { toast(getString(R.string.files_export_fail)) }
            }
        }
    }

    private fun folderRow(key: String, depth: Int, icon: Int, title: String, sub: String, trailLabel: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12) + depth * dp(14), dp(9), dp(10), dp(9))
            isClickable = true; isFocusable = true
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                foreground = ContextCompat.getDrawable(this@FileManagerActivity, tv.resourceId)
            }
        }
        row.addView(iconView(icon, R.color.gold_text))
        row.addView(labelColumn(title, sub, false), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = if (key in expanded) "▾" else "▸"
            textSize = 12f
            setTextColor(getColor(R.color.text_tertiary))
            setPadding(dp(8), 0, 0, 0)
        })
        row.setOnClickListener { toggle(key, trailLabel) }
        contentList.addView(row)
        space(3)
    }

    private fun chapterRow(c: Chapter, depth: Int) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12) + depth * dp(14), dp(9), dp(10), dp(9))
            isClickable = true; isFocusable = true
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                foreground = ContextCompat.getDrawable(this@FileManagerActivity, tv.resourceId)
            }
        }
        row.addView(iconView(R.drawable.ic_file_text, R.color.text_secondary))
        row.addView(
            labelColumn(
                chapterTitle(c),
                getString(R.string.files_chapter_meta, Ext.fmt(c.words), chapterLabel(c.no, c.kind)),
                false
            ),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(TextView(this).apply {
            text = ".txt"
            textSize = 9.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.gold_text))
            setPadding(dp(6), dp(2), dp(6), dp(2))
            setBackgroundResource(R.drawable.bg_chip)
        })
        row.addView(iconView(R.drawable.ic_more, R.color.text_tertiary, clickable = true).apply {
            setOnClickListener { v -> chapterMenu(v, c) }
        })
        row.setOnClickListener { openChapter(c) }
        row.setOnLongClickListener { v -> chapterMenu(v, c); true }
        contentList.addView(row)
        space(3)
    }

    private fun chapterMenu(anchor: View, c: Chapter) {
        val pm = PopupMenu(this, anchor)
        pm.menu.add(R.string.bk_action_open).setOnMenuItemClickListener { openChapter(c); true }
        pm.menu.add(R.string.files_rename).setOnMenuItemClickListener {
            rename(c.title) { name -> c.title = name; NovelStore.update(c); toast(getString(R.string.files_rename_done)); renderAll() }; true
        }
        pm.menu.add(R.string.files_move).setOnMenuItemClickListener { move(c); true }
        pm.menu.add(R.string.bk_action_export_txt).setOnMenuItemClickListener { shareChapterTxt(c); true }
        pm.menu.add(R.string.bk_action_info).setOnMenuItemClickListener {
            infoDialog(chapterTitle(c), getString(
                R.string.bk_info_chapter, Ext.fmt(c.words), Ext.statusLabel(c.status), c.updated
            )); true
        }
        pm.menu.add(R.string.bk_action_trash).setOnMenuItemClickListener {
            Dialogs.confirm(this, getString(R.string.bk_action_trash),
                getString(R.string.bk_trash_chapter_body, chapterTitle(c))) {
                NovelStore.deleteChapter(c.id)
                toast(getString(R.string.bk_trash_done))
                renderAll()
            }; true
        }
        pm.show()
    }

    private fun shareChapterTxt(c: Chapter) {
        runCatching {
            val dir = File(cacheDir, "shared").apply { mkdirs() }
            val safe = NovelArchive.clean(chapterTitle(c)).replace(" ", "_")
            val f = File(dir, "$safe.txt")
            f.writeText(c.content)
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(this@FileManagerActivity, "$packageName.fileprovider", f))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(share, "Bagikan ${chapterTitle(c)}"))
        }.onFailure { toast(getString(R.string.bk_share_fail)) }
    }

    private fun move(c: Chapter) {
        val seriesId = NovelStore.volume(c.volId)?.seriesId
        val targets = NovelStore.volumes.filter { it.seriesId == seriesId && it.id != c.volId }
        if (targets.isEmpty()) { toast(getString(R.string.files_move_empty)); return }
        val labels = targets.map { "Vol ${it.no} — ${it.title}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.files_move_title)
            .setMessage(R.string.files_move_body)
            .setItems(labels) { _, which ->
                NovelStore.moveChapter(c.id, targets[which].id, null, null)
                toast(getString(R.string.files_move_done))
                renderAll()
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    private fun openChapter(c: Chapter) {
        Ext.go(this, EditorActivity::class.java, "cid" to c.id)
    }

    private fun searchRow(title: String, kind: String, parent: String?, icon: Int, onOpen: (() -> Unit)? = null) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(9), dp(10), dp(9))
            if (onOpen != null) {
                isClickable = true; isFocusable = true
                val tv = TypedValue()
                if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                    foreground = ContextCompat.getDrawable(this@FileManagerActivity, tv.resourceId)
                }
            }
        }
        row.addView(iconView(icon, R.color.text_secondary))
        val sub = if (parent.isNullOrBlank()) kind else "$kind · $parent"
        row.addView(labelColumn(title, sub, false), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        onOpen?.let { row.setOnClickListener { it() } }
        contentList.addView(row)
        space(3)
    }

    private fun iconView(icon: Int, tint: Int, clickable: Boolean = false): View =
        ImageButton(this).apply {
            setImageResource(icon)
            setColorFilter(getColor(tint))
            background = null
            layoutParams = LinearLayout.LayoutParams(dp(if (clickable) 30 else 20), dp(if (clickable) 30 else 20)).apply {
                rightMargin = dp(10)
            }
            if (clickable) {
                val tv = TypedValue()
                if (theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true) && tv.resourceId != 0) {
                    setBackgroundResource(tv.resourceId)
                }
                contentDescription = getString(R.string.cd_more)
            }
        }

    private fun fileListRow(title: String, sub: String, iconRes: Int, iconTint: Int, badge: String?): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(8), dp(10))
            setBackgroundResource(R.drawable.bg_card)
            isClickable = true; isFocusable = true
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                foreground = ContextCompat.getDrawable(this@FileManagerActivity, tv.resourceId)
            }
        }
        row.addView(iconView(iconRes, iconTint))
        row.addView(labelColumn(title, sub, false), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (badge != null) {
            row.addView(TextView(this).apply {
                text = badge
                textSize = 9.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(getColor(R.color.gold_ink))
                setBackgroundResource(R.drawable.bg_badge_selesai)
                setPadding(dp(8), dp(2), dp(8), dp(2))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(8)
            })
        }
        row.addView(iconView(R.drawable.ic_more, R.color.text_secondary, clickable = true))
        return row
    }

    private fun labelColumn(title: String, sub: String?, bold: Boolean): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = title
            textSize = if (bold) 14.5f else 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (!sub.isNullOrBlank()) {
            col.addView(TextView(this).apply {
                text = sub
                textSize = 11f
                setTextColor(getColor(R.color.text_tertiary))
                setPadding(0, dp(2), 0, 0)
            })
        }
        return col
    }

    private fun space(h: Int) {
        contentList.addView(View(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(h)))
    }

    /** Input satu baris untuk mengganti nama dokumen apa pun. */
    private fun rename(current: String, apply: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(current)
            setSelection(current.length)
            hint = getString(R.string.files_rename_hint)
            setSingleLine(true)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.files_rename)
            .setView(input)
            .setPositiveButton(R.string.btn_simpan) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty() && name != current) apply(name)
            }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }

    private fun infoDialog(title: String, body: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton(R.string.btn_batal, null)
            .show()
    }

    private fun chapterTitle(c: Chapter): String =
        c.title.ifBlank { chapterLabel(c.no, c.kind) }

    private companion object {
        const val TAG = "FileManager"
    }
}

private object Dialogs {
    fun confirm(activity: Activity, title: String, body: String, onYes: () -> Unit) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton(R.string.bk_confirm_yes) { _, _ -> onYes() }
            .setNegativeButton(R.string.btn_batal, null)
            .show()
    }
}
