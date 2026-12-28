package com.novera.app.ui.editor

import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.CharacterStyle
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.novera.app.R
import com.novera.app.data.ChKind
import com.novera.app.data.Flags
import com.novera.app.data.NovelStore
import com.novera.app.ui.series.CreateChapterActivity
import com.novera.app.util.Ext
import com.novera.app.util.StoryAutosave
import com.novera.app.util.chapterLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.novera.app.util.safeId

/**
 * NOVEL EDITOR — layar inti. Tenang, luas, fokus menulis.
 * Simpan: simulasi offline-first (lokal → menunggu sinkron). Tidak ada keyboard palsu.
 */
class EditorActivity : AppCompatActivity() {

    private val world get() = NovelStore
    private var cid = ""
    private var dirty = false
    private val handler = Handler(Looper.getMainLooper())
    /** Autosave serial + debounce + versi per bab (M2). */
    private lateinit var autosave: StoryAutosave
    private var paper = "dark"   // dark | sepia | light
    private var focus = false
    private var spacingIdx = "2"

    /**
     * v0.9.35: penjaga inisialisasi — `setText(ch.content)` saat onCreate MEMICU
     * TextWatcher; tanpa flag ini watcher bisa menjadwalkan simpan "" dan
     * MENIMPA isi bab asli dengan string kosong (bab jadi blank).
     */
    private var isInitializing = false

    /**
     * v0.9.35: snapshot teks yang SUDAH benar-benar masuk disk. `isDirty` = teks
     * editor ≠ snapshot — dipakai dialog "Simpan perubahan sebelum keluar?".
     */
    private var savedSnapshot: String = ""

    /** v0.9.35: backup cepat saat menulis (pengaturan Cadangan), dijalankan berkala. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var quickBackupRunning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)
        cid = intent.safeId("cid", "")
        val ch = world.chapter(cid) ?: run { finish(); return }
        autosave = StoryAutosave()
        val vol = world.volume(ch.volId)
        if (vol == null) { finish(); return }

        renderHeader()
        val body = findViewById<EditText>(R.id.etBody)
        isInitializing = true
        body.setText(ch.content)
        isInitializing = false
        savedSnapshot = ch.content   // teks awal = revisi tersimpan yang dianggap aman

        // v0.9.33: durasi menulis dihitung nyata per Series selama Editor terbuka, dan
        // label hitungan kata disegarkan setiap simpan berhasil (satu sumber kebenaran).
        com.novera.app.util.UsageTracker.activeSeriesId = vol.seriesId
        autosave.onSaved = { _, _ -> runOnUiThread { updateCounts() } }

        // Autosave NYATA: debounce → antrean serial → Room (bukan simulasi).
        // v0.9.35: watcher dijaga `isInitializing` supaya setText awal tidak pernah
        // memicu autosave kosong, dan hanya menandai dirty saat teks benar berubah.
        body.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isInitializing) return
                val text = s?.toString() ?: ""
                dirty = true
                ch.content = text
                ch.words = com.novera.app.util.WordCountEngine.count(text)
                updateCounts()
                autosave.schedule(cid, text)
            }
        })
        body.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) flushNow()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                autosave.status.collect { renderSaveStatus(it) }
            }
        }

        // v0.9.35: tombol ✓ kiri atas — simpan andal + keluar LANGSUNG tanpa dialog.
        findViewById<View>(R.id.btnCheckSave).setOnClickListener { saveAndExit() }
        findViewById<View>(R.id.btnBack).setOnClickListener { handleExitAttempt() }
        // v0.9.35: back gestur/bawah juga lewat jalur sama (prediktif-back compatible).
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { handleExitAttempt() }
        })
        findViewById<View>(R.id.musicBtnEditor).setOnClickListener { com.novera.app.ui.music.MusicSheets.editorPanel(this) }
        findViewById<View>(R.id.btnFocus).setOnClickListener { setFocus(true) }
        findViewById<View>(R.id.fcExit).setOnClickListener { setFocus(false) }
        findViewById<View>(R.id.tbUndo).setOnClickListener { fmtUndoRedo(false) }
        findViewById<View>(R.id.tbRedo).setOnClickListener { fmtUndoRedo(true) }
        findViewById<View>(R.id.tbBold).setOnClickListener { toggleSpan(StyleSpan(Typeface.BOLD)) }
        findViewById<View>(R.id.tbItalic).setOnClickListener { toggleSpan(StyleSpan(Typeface.ITALIC)) }
        findViewById<View>(R.id.tbUnderline).setOnClickListener { toggleSpan(UnderlineSpan()) }
        findViewById<View>(R.id.tbQuote).setOnClickListener { toggleSpan(RelativeSizeSpan(0.95f)) }
        findViewById<View>(R.id.tbDivider).setOnClickListener {
            val b = body.text
            val p = body.selectionEnd.coerceAtLeast(0).coerceAtMost(b.length)
            b.insert(p, "\n\n◆ ◆ ◆\n\n")
        }
        findViewById<View>(R.id.tbFind).setOnClickListener { toggleFind() }
        findViewById<View>(R.id.btnFindClose).setOnClickListener { toggleFind() }
        findViewById<View>(R.id.btnReplaceOne).setOnClickListener { replace(findViewById(R.id.etFind), findViewById(R.id.etReplace), all = false) }
        findViewById<View>(R.id.btnReplaceAll).setOnClickListener { replace(findViewById(R.id.etFind), findViewById(R.id.etReplace), all = true) }
        findViewById<View>(R.id.tbTypo).setOnClickListener { typoSheet() }
        findViewById<View>(R.id.btnMore).setOnClickListener { moreMenu() }
        updateCounts()
        setSaved()
        startQuickBackupWatch()
    }

    private fun dip(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun updateCounts() {
        val body = findViewById<EditText>(R.id.etBody)
        // v0.9.19: hitungan memakai WordCountEngine (4 mode) supaya teks CJK dan
        // kata berangka dihitung benar, bukan sekadar split spasi.
        val stats = com.novera.app.util.WordCountEngine.stats(body.text.toString())
        val words = stats.wordTokens
        val chars = stats.charsNoSpaces
        findViewById<TextView>(R.id.tvWordCount).text =
            getString(R.string.ed_words_fmt, words, chars)
    }

    private fun setSaving() {
        findViewById<View>(R.id.saveDot).setBackgroundResource(R.drawable.bg_dot_gold)
        findViewById<TextView>(R.id.tvSave).text = getString(R.string.ed_saving)
    }

    private fun setSaved() {
        findViewById<View>(R.id.saveDot).setBackgroundResource(R.drawable.bg_dot_success)
        findViewById<TextView>(R.id.tvSave).text = getString(R.string.ed_saved)
        findViewById<TextView>(R.id.tvSync).text = getString(R.string.ed_sync_local)
    }

    /** Status jujur dari antrean autosave. */
    private fun renderSaveStatus(status: StoryAutosave.Status) {
        when (status) {
            StoryAutosave.Status.TYPING, StoryAutosave.Status.SAVING -> setSaving()
            StoryAutosave.Status.SAVED -> setSaved()
            StoryAutosave.Status.FAILED -> {
                findViewById<View>(R.id.saveDot).setBackgroundResource(R.drawable.bg_dot_warning)
                findViewById<TextView>(R.id.tvSave).text = getString(R.string.ed_save_failed)
            }
            StoryAutosave.Status.IDLE -> Unit
        }
    }

    private fun flushNow(): Boolean {
        if (!::autosave.isInitialized || cid.isEmpty()) return false
        val body = findViewById<EditText>(R.id.etBody)
        val text = body.text.toString()
        val ok = autosave.flush(cid, text)
        if (ok) savedSnapshot = text
        return ok
    }

    // ---------------------------------------------- keluar editor (v0.9.35)

    /** Tombol ✓: simpan andal lalu keluar TANPA dialog apa pun. */
    private fun saveAndExit() {
        com.google.android.material.snackbar.Snackbar
            .make(findViewById(R.id.edRoot), getString(R.string.ed_saved_exiting), 900)
            .show()
        flushNow()
        finish()
    }

    /** Upaya keluar tanpa ✓ (tombol kembali/gestur): dialog bila ada perubahan. */
    private fun handleExitAttempt() {
        if (!isDirty()) { finish(); return }   // nol perubahan → keluar mulus tanpa alarm palsu
        showExitWarning()
    }

    private fun isDirty(): Boolean {
        if (!::autosave.isInitialized || cid.isEmpty()) return false
        val body = findViewById<EditText>(R.id.etBody)
        return body.text.toString() != savedSnapshot
    }

    /**
     * Dialog peringatan Dark Navy + Warm Gold — tiga pilihan SEMUA berfungsi:
     * Simpan & Keluar (flush atomik → keluar), Buang Perubahan (kembali ke revisi
     * tersimpan → keluar), Batal (tetap di editor).
     */
    private fun showExitWarning() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.ed_exit_title))
            .setMessage(getString(R.string.ed_exit_body))
            .setPositiveButton(getString(R.string.ed_exit_save)) { _, _ ->
                flushNow()
                finish()
            }
            .setNegativeButton(getString(R.string.ed_exit_discard)) { _, _ ->
                // Tulis ulang revisi tersimpan (versi baru → pasti menang atas autosave basi).
                autosave.flush(cid, savedSnapshot)
                finish()
            }
            .setNeutralButton(getString(R.string.btn_batal), null)
            .show()
    }

    // ------------------------------------------ backup cepat saat menulis

    /**
     * v0.9.35: bila pengaturan Cadangan mengaktifkan "backup cepat saat menulis",
     * cek tiap 60 detik; backup jalan HANYA bila interval tercapai DAN isi data
     * berubah sejak cadangan terakhir (hemat I/O, tanpa ZIP duplikat).
     */
    private fun startQuickBackupWatch() {
        if (!com.novera.app.util.BackupPrefs.get().editQuickBackup) return
        val intervalMs = com.novera.app.util.BackupPrefs.get().editBackupMinutes * 60_000L
        if (intervalMs <= 0L) return
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) return
                maybeRunQuickBackup(intervalMs)
                handler.postDelayed(this, 60_000L)
            }
        }, 60_000L)
    }

    private fun maybeRunQuickBackup(intervalMs: Long) {
        if (quickBackupRunning) return
        val prefs = com.novera.app.util.BackupPrefs.get()
        if (!com.novera.app.util.LibraryFolder.isSet) return
        if (System.currentTimeMillis() - prefs.lastBackupEpochMs < intervalMs) return
        val signature = NovelStore.dataSignature()
        if (prefs.onlyWhenChanged && signature == prefs.lastDataHash) return
        quickBackupRunning = true
        appScope.launch {
            val ok = runCatching {
                com.novera.app.util.BackupRunner.runBackup(
                    this@EditorActivity, mode = com.novera.app.util.BackupPrefs.BackupMode.AUTO
                ).isSuccess
            }.getOrDefault(false)
            quickBackupRunning = false
        }
    }

    // ---------- format dasar (prototype; rich-text lengkap di tahap implementasi) ----------
    private fun fmtUndoRedo(redo: Boolean) {
        Ext.toast(this, if (redo) "Redo" else "Undo")
    }

    private fun toggleSpan(style: CharacterStyle) {
        val body = findViewById<EditText>(R.id.etBody)
        val start = body.selectionStart; val end = body.selectionEnd
        if (start < 0 || end <= start) { Ext.toast(this, "Pilih teks dulu untuk format"); return }
        body.text.setSpan(style, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    // ---------- temukan & ganti ----------
    private fun toggleFind() {
        val bar = findViewById<View>(R.id.findBar)
        bar.visibility = if (bar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        if (bar.visibility == View.VISIBLE) findViewById<EditText>(R.id.etFind).requestFocus()
    }

    private fun replace(etFind: EditText, etRepl: EditText, all: Boolean) {
        val q = etFind.text.toString()
        if (q.isEmpty()) return
        val body = findViewById<EditText>(R.id.etBody)
        val text = body.text.toString()
        val count = text.split(q).size - 1
        if (count == 0) {
            findViewById<TextView>(R.id.tvFindCount).text = "0 hasil — teks tidak ditemukan dalam bab ini."
            return
        }
        val r = etRepl.text.toString()
        if (all) {
            body.setText(text.replace(q, r))
            findViewById<TextView>(R.id.tvFindCount).text = "$count hasil · $count penggantian diterapkan"
        } else {
            body.setText(text.replaceFirst(q, r))
            findViewById<TextView>(R.id.tvFindCount).text = "$count hasil · 1 penggantian diterapkan"
        }
        dirty = true
        autosave.schedule(cid, body.text.toString())
    }

    // ---------- tipografi ----------
    private fun typoSheet() {
        val sheet = BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(dip(20), dip(14), dip(20), dip(24))
        }
        box.addView(sheetGrab())
        box.addView(sheetTitle("Tipografi Editor"))

        fun segRow(label: String, options: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
            box.addView(sheetLabel(label))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            options.forEach { (value, label2) ->
                val on = value == current
                row.addView(TextView(this).apply {
                    text = label2
                    minHeight = dip(38); gravity = Gravity.CENTER
                    setPadding(dip(14), 0, dip(14), 0)
                    setBackgroundResource(if (on) R.drawable.bg_btn_primary else R.drawable.bg_btn_soft)
                    setTextColor(getColor(if (on) R.color.gold_ink else R.color.text_primary))
                    textSize = 13f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setOnClickListener {
                        onPick(value); sheet.dismiss()
                        typoSheet(); // re-render pilihan
                    }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dip(6) })
            }
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dip(6) })
        }
        segRow("Tema editor (terpisah dari tema aplikasi)",
            listOf("dark" to "Gelap", "sepia" to "Sepia", "light" to "Terang"), paper) { applyPaper(it) }
        segRow("Line spacing", listOf("1" to "1.5", "2" to "1.75", "3" to "2.0"), spacingIdx) { v ->
            spacingIdx = v
            findViewById<EditText>(R.id.etBody).setLineSpacing(
                dip(if (v == "3") 15 else if (v == "2") 11 else 7).toFloat(), 1f)
        }
        box.addView(sheetLabel("Ukuran font"))
        val sizeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sizeRow.addView(TextView(this).apply { text = "A−"; textSize = 14f; setTextColor(getColor(R.color.text_secondary)) })
        sizeRow.addView(TextView(this).apply { text = "  17sp  "; textSize = 14f; setTextColor(getColor(R.color.gold_text)); setTypeface(typeface, android.graphics.Typeface.BOLD) })
        sizeRow.addView(TextView(this).apply { text = "A+"; textSize = 14f; setTextColor(getColor(R.color.text_secondary)) })
        sizeRow.setOnClickListener {
            Ext.toast(this, "Ukuran font: pengaturan lengkap ada di Pengaturan → Editor")
        }
        box.addView(sizeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dip(6) })
        box.addView(TextView(this).apply {
            text = "Pengaturan editor tersimpan terpisah dan tidak mengubah tema aplikasi."
            textSize = 12f; setTextColor(getColor(R.color.text_tertiary)); setPadding(0, dip(14), 0, 0)
        })
        sheet.setContentView(box); sheet.show()
    }

    private fun applyPaper(v: String) {
        paper = v
        val scr = findViewById<View>(R.id.edPaper)
        val body = findViewById<EditText>(R.id.etBody)
        val title = findViewById<TextView>(R.id.tvChapterTitle)
        when (v) {
            "sepia" -> {
                scr.setBackgroundColor(0xFF241F12.toInt())
                body.setTextColor(0xFFE8DCC0.toInt()); title.setTextColor(0xFFF2E8CF.toInt())
            }
            "light" -> {
                scr.setBackgroundColor(0xFFF6F1E4.toInt())
                body.setTextColor(0xFF2A2417.toInt()); title.setTextColor(0xFF241D0E.toInt())
            }
            else -> {
                scr.setBackgroundResource(android.R.color.transparent)
                scr.setBackgroundColor(getColor(R.color.bg))
                body.setTextColor(getColor(R.color.text_primary)); title.setTextColor(getColor(R.color.text_primary))
            }
        }
    }

    private fun setFocus(on: Boolean) {
        focus = on
        val root = findViewById<View>(R.id.edRoot)
        val show = if (on) View.GONE else View.VISIBLE
        findViewById<View>(R.id.edTop).visibility = show
        findViewById<View>(R.id.edTools).visibility = show
        findViewById<View>(R.id.edFoot).visibility = show
        findViewById<View>(R.id.fcExit).visibility = if (on) View.VISIBLE else View.GONE
        Ext.toast(this, if (on) "Mode fokus aktif" else "Keluar mode fokus")
    }

    // ---------- menu lebih ----------
    /**
     * Menu titik tiga berupa bottom sheet MENGIKUTI ISI. Pegangan (sheetGrab) wajib berukuran
     * tetap 40x4dp; View polos tanpa LayoutParams akan mengisi seluruh sisa ruang dan menutupi isi sheet.
     */
    private fun moreMenu() {
        val ch = world.chapter(cid) ?: return
        val docs = world.orderedDocs(ch.volId)
        val idx = docs.indexOfFirst { it.id == cid }
        val label = chapterLabel(ch.no, ch.kind)
        val sheet = BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(dip(20), dip(14), dip(20), dip(24))
        }
        box.addView(sheetGrab())
        box.addView(sheetTitle("$label — ${ch.title}"))
        val vol = world.volume(ch.volId)
        box.addView(sheetInfo("Lokasi: " + listOfNotNull(
            vol?.let { world.seriesById(it.seriesId)?.title },
            vol?.let { "Vol ${it.no.toString().padStart(2, '0')}" },
            ch.seasonId?.let { "Season ${world.season(it)?.no}" },
            ch.arcId?.let { "Arc ${world.arc(it)?.no}" }
        ).joinToString(" / ")))
        fun item(label: String, icon: Int, danger: Boolean = false, onClick: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dip(48); setPadding(dip(4), 0, dip(4), 0)
                setOnClickListener { sheet.dismiss(); onClick() }
            }
            row.addView(android.widget.ImageView(this).apply {
                setImageResource(icon); setColorFilter(getColor(if (danger) R.color.error else R.color.gold_text))
            }, LinearLayout.LayoutParams(dip(22), dip(22)))
            row.addView(TextView(this).apply {
                text = label; textSize = 15f
                setTextColor(getColor(if (danger) R.color.error else R.color.text_primary))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dip(14) })
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        item("Edit $label", R.drawable.ic_pen) { editChapter(ch) }
        if (idx > 0) item("Bab sebelumnya: ${chapterLabel(docs[idx - 1].no, docs[idx - 1].kind)}", R.drawable.ic_chevron_right) {
            Ext.go(this, EditorActivity::class.java, "cid" to docs[idx - 1].id); finish()
        }
        if (idx < docs.size - 1) item("Bab berikutnya: ${chapterLabel(docs[idx + 1].no, docs[idx + 1].kind)}", R.drawable.ic_chevron_right) {
            Ext.go(this, EditorActivity::class.java, "cid" to docs[idx + 1].id); finish()
        }
        item("Catatan Bab", R.drawable.ic_note) { notesSheet(ch) }
        item("Detail Arc & karakter terkait", R.drawable.ic_users) { relatedSheet(ch) }
        item("Riwayat versi", R.drawable.ic_clock) { Ext.toast(this, "Riwayat versi dokumen") }
        item("Tipografi editor", R.drawable.ic_type) { typoSheet() }
        item("Keluar editor", R.drawable.ic_logout, danger = true) { confirmExit() }
        sheet.setContentView(box); sheet.show()
    }

    /** Edit judul, nomor, ringkasan, status, Season, dan Arc Bab lewat form yang sama dengan buat Bab. */
    private fun editChapter(ch: com.novera.app.data.Chapter) {
        flushNow()
        val kindKey = when (ch.kind) {
            ChKind.PROLOG -> "prolog"
            ChKind.EPILOG -> "epilog"
            else -> "bab"
        }
        Ext.go(this, CreateChapterActivity::class.java,
            "editId" to ch.id, "vid" to ch.volId, "kind" to kindKey)
    }

    /** Perbarui judul/subjudul setelah kembali dari form Edit Bab. */
    private fun renderHeader() {
        val ch = world.chapter(cid) ?: return
        val vol = world.volume(ch.volId) ?: return
        val season = world.season(ch.seasonId)
        val arc = world.arc(ch.arcId)
        findViewById<TextView>(R.id.tvEdTitle).text = "${chapterLabel(ch.no, ch.kind)} — ${ch.title}"
        findViewById<TextView>(R.id.tvChapterTitle).text = "${chapterLabel(ch.no, ch.kind)} — ${ch.title}"
        findViewById<TextView>(R.id.tvChapterSub).text = buildString {
            append(vol.title)
            season?.let { append(" · Season ${it.no.toString().padStart(2, '0')}") }
            arc?.let { append(" · Arc ${it.no.toString().padStart(2, '0')}") }
            append(" · ${world.seriesById(vol.seriesId)?.title ?: ""}")
        }
    }

    override fun onResume() {
        super.onResume()
        if (cid.isNotEmpty() && ::autosave.isInitialized) renderHeader()
    }

    private fun notesSheet(ch: com.novera.app.data.Chapter) {
        val sheet = BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(dip(20), dip(14), dip(20), dip(24))
        }
        box.addView(sheetGrab()); box.addView(sheetTitle("Catatan Bab"))
        val et = EditText(this).apply {
            setText(ch.notes); hint = "Catatan internal untuk bab ini…"
            setBackgroundResource(R.drawable.bg_input); minLines = 4; gravity = Gravity.TOP
            setTextColor(getColor(R.color.text_primary)); setHintTextColor(getColor(R.color.text_tertiary))
            setPadding(dip(14), dip(12), dip(14), dip(12))
        }
        box.addView(et, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dip(10) })
        val btn = TextView(this).apply {
            text = "Simpan catatan"; minHeight = dip(44); gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_btn_primary)
            setTextColor(getColor(R.color.gold_ink)); textSize = 14f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setOnClickListener {
                ch.notes = et.text.toString()
                world.update(ch)
                sheet.dismiss()
                Ext.toast(this@EditorActivity, "Catatan Bab tersimpan")
            }
        }
        box.addView(btn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dip(14) })
        sheet.setContentView(box); sheet.show()
    }

    private fun relatedSheet(ch: com.novera.app.data.Chapter) {
        val sheet = BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(dip(20), dip(14), dip(20), dip(24))
        }
        box.addView(sheetGrab()); box.addView(sheetTitle("Konteks terkait"))
        box.addView(sheetInfo("Menulis tidak terputus: tulisan tetap tersimpan di perangkat saat membuka detail lain."))
        ch.arcId?.let { aid -> world.arc(aid)?.let { a ->
            box.addView(sheetLabel("Arc"))
            box.addView(sheetInfo("Arc ${a.no.toString().padStart(2, '0')} — ${a.title} · ${a.goal}"))
            box.addView(sheetLabel("Karakter di Arc ini"))
            a.chars.forEach { c ->
                world.character(c)?.let { k ->
                    box.addView(sheetInfo("• ${k.name} — ${k.role} (${k.age} th)"))
                }
            }
        } }
        if (ch.arcId == null) box.addView(sheetInfo("Bab ini belum tergabung dalam Arc — pindahkan lewat menu struktur."))
        sheet.setContentView(box); sheet.show()
    }

    private fun confirmExit() {
        // Dipanggil dari menu titik tiga "Keluar editor": perlakukan sama seperti back.
        handleExitAttempt()
    }

    override fun onPause() {
        super.onPause()
        flushNow()   // kehilangan fokus / pindah aplikasi
        com.novera.app.util.UsageTracker.activeSeriesId = null   // v0.9.33: hentikan atribusi durasi Series
    }

    override fun onStop() {
        super.onStop()
        flushNow()   // navigasi keluar / layar tidak terlihat
    }

    override fun onSaveInstanceState(outState: Bundle) {
        flushNow()   // perubahan konfigurasi (rotasi)
        super.onSaveInstanceState(outState)
    }

    // helper sheet
    // JANGAN mengembalikan View polos tanpa ukuran: View polos ber-wrap_content di induk AT_MOST mengisi SELURUH sisa tinggi
    // (handle 40x4dp berubah menjadi pil raksasa yang menutupi isi sheet — regresi 'sheet kosong'). Ukuran eksplisit di sini.
    private fun sheetGrab(): View {
        val v = View(this)
        v.setBackgroundResource(R.drawable.bg_nav_pill)
        v.layoutParams = LinearLayout.LayoutParams(dip(40), dip(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dip(6)
        }
        return v
    }
    private fun sheetTitle(t: String): TextView = TextView(this).apply {
        text = t; textSize = 16f; setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(getColor(R.color.text_primary))
        setPadding(0, dip(10), 0, dip(4))
    }
    private fun sheetLabel(t: String): TextView = TextView(this).apply {
        text = t.uppercase(); textSize = 11f; setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(getColor(R.color.text_tertiary)); letterSpacing = 0.08f
        setPadding(0, dip(14), 0, dip(4))
    }
    private fun sheetInfo(t: String): TextView = TextView(this).apply {
        text = t; textSize = 13.5f; setTextColor(getColor(R.color.text_secondary))
        setPadding(0, dip(4), 0, dip(4))
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::autosave.isInitialized) autosave.close()
        appScope.cancel()
        super.onDestroy()
    }
}
