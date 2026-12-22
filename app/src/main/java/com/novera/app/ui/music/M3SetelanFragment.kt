package com.novera.app.ui.music

import android.content.Context
import android.os.Bundle
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.novera.app.BuildConfig
import com.novera.app.R
import com.novera.app.data.MusicMockData
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.MusicLogic
import com.novera.app.util.MusicPrefs
import com.novera.app.util.MusicPlayer

/**
 * M3SetelanFragment (v0.9.28) — SETELAN Material 3 Expressive dengan SEMUA
 * preferensi berfungsi nyata dan tersimpan persisten:
 *  - Tampilan: tema Sistem/Terang/Gelap (SharedPreferences "novera" — kontrak yang
 *    sama dengan NoveraApp.applyTheme) + AMOLED Hitam Murni (rebuild shell).
 *  - Pemutaran: lanjutkan/otomatis/acak/mode ulangi/antrean/berhenti saat keluar/
 *    notifikasi/layar kunci/headset — lewat MusicMockData.pref* yang ditopang
 *    MusicPrefs (DataStore "music_settings"), satu sumber kebenaran yang sama
 *    dipakai engine pemutaran.
 *  - Lirik: ukuran font + auto-scroll (dipakai mode Lirik di layar Sedang Memutar).
 *  - Koleksi Lokal: pindai ulang, folder dikecualikan, status izin.
 *  - Writing Ambience: playlist bawaan, pulihkan lagu, durasi sesi, berhenti saat
 *    sesi selesai (fitur ciri khas Novera tetap utuh).
 *  - Pencarian setelan menyaring baris nyata (tanpa baris palsu).
 */
class M3SetelanFragment : Fragment() {

    private val filtered = ArrayList<Triple<String, View, ViewGroup>>() // label, row, groupBox

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?,
                              savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_m3_setelan, container, false)
    }

    override fun onViewCreated(v: View, savedInstanceState: Bundle?) {
        super.onViewCreated(v, savedInstanceState)
        v.findViewById<View>(R.id.cardBackEditor).setOnClickListener { activity?.finish() }
        val et = v.findViewById<EditText>(R.id.etM3SetSearch)
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                filterRows(s?.toString()?.trim() ?: "")
                v.findViewById<ImageButton>(R.id.btnClearSet).visibility =
                    if (s.isNullOrBlank()) View.GONE else View.VISIBLE
            }
        })
        v.findViewById<ImageButton>(R.id.btnClearSet).setOnClickListener { et.setText("") }
        buildAll()
    }

    override fun onResume() {
        super.onResume()
        buildAll()
    }

    private fun findViewById(id: Int): View = requireView().findViewById(id)

    // ================= builder dasar =================

    private fun m3Prefs() =
        requireContext().getSharedPreferences("music_m3", Context.MODE_PRIVATE)

    private fun addGroup(title: String): LinearLayout {
        val d = resources.displayMetrics.density
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (14 * d).toInt(), 0, 0)
        }
        val label = TextView(ctx).apply {
            text = title
            textSize = 12f
            typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ctx.getColor(R.color.gold_text))
            letterSpacing = 0.06f
        }
        box.addView(label)
        val card = com.google.android.material.card.MaterialCardView(ctx).apply {
            radius = (24 * d).toInt()
            strokeWidth = (1 * d).toInt()
            strokeColor = ctx.getColor(R.color.border)
            setCardBackgroundColor(ctx.getColor(R.color.surface))
            cardElevation = 0f
        }
        val rows = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(rows)
        box.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = (8 * d).toInt() })
        findViewById<LinearLayout>(R.id.groupsBox).addView(box)
        return rows
    }

    private fun row(label: String, sub: String = "", value: String = ""): LinearLayout {
        val d = resources.displayMetrics.density
        val ctx = requireContext()
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
            minimumHeight = (52 * d).toInt()
            background = ctx.getDrawable(R.drawable.bg_m3_state_row)
        }
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(TextView(ctx).apply {
            text = label
            textSize = 13.5f
            setTextColor(ctx.getColor(R.color.text_primary))
        })
        if (sub.isNotBlank()) {
            col.addView(TextView(ctx).apply {
                text = sub
                textSize = 11.5f
                setTextColor(ctx.getColor(R.color.text_tertiary))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (2 * d).toInt() })
        }
        r.addView(col)
        if (value.isNotBlank()) {
            r.addView(TextView(ctx).apply {
                text = value
                textSize = 12.5f
                typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ctx.getColor(R.color.gold_text))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = (8 * d).toInt() })
        }
        return r
    }

    private fun rowSwitch(rows: LinearLayout, label: String, sub: String = "",
                          checked: Boolean, onChange: (Boolean) -> Unit) {
        val d = resources.displayMetrics.density
        val r = row(label, sub)
        val sw = MaterialSwitch(requireContext()).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, on -> onChange(on) }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = (10 * d).toInt() }
        }
        r.addView(sw)
        rows.addView(r)
        filtered.add(Triple(label, r, rows.parent as ViewGroup))
    }

    private fun rowLink(rows: LinearLayout, label: String, sub: String = "",
                        value: String = "", onClick: () -> Unit) {
        val r = row(label, sub, value)
        r.isClickable = true
        r.isFocusable = true
        r.setOnClickListener { onClick() }
        rows.addView(r)
        filtered.add(Triple(label, r, rows.parent as ViewGroup))
    }

    // ================= susunan grup =================

    private fun buildAll() {
        if (!isAdded) return
        filtered.clear()
        findViewById<LinearLayout>(R.id.groupsBox).removeAllViews()
        buildAppearance()
        buildPlayback()
        buildLyrics()
        buildLocal()
        buildWriting()
        buildAbout()
    }

    private fun buildAppearance() {
        val rows = addGroup(getString(R.string.m3_group_appearance))
        // baris tema: 3 chip Sistem/Terang/Gelap
        val d = resources.displayMetrics.density
        val ctx = requireContext()
        val current = ctx.getSharedPreferences("novera", Context.MODE_PRIVATE)
            .getString("theme", "dark") ?: "dark"
        val wrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
        }
        wrap.addView(TextView(ctx).apply {
            text = getString(R.string.m3_set_theme)
            textSize = 13.5f
            setTextColor(ctx.getColor(R.color.text_primary))
        })
        val chipRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * d).toInt() }
        }
        val modes = listOf(
            getString(R.string.m3_theme_system) to "system",
            getString(R.string.m3_theme_light) to "light",
            getString(R.string.m3_theme_dark) to "dark")
        modes.forEach { (label, mode) ->
            chipRow.addView(makeChip(label, current == mode) { setThemeMode(mode) })
        }
        wrap.addView(chipRow)
        rows.addView(wrap)
        filtered.add(Triple(getString(R.string.m3_set_theme), wrap, rows.parent as ViewGroup))

        rowSwitch(rows, getString(R.string.m3_set_amoled),
            getString(R.string.m3_set_amoled_sub), m3Prefs().getBoolean("m3_amoled", false)) {
            m3Prefs().edit().putBoolean("m3_amoled", it).apply()
            activity?.recreate()
        }
    }

    private fun makeChip(text: String, selected: Boolean, onClick: () -> Unit): TextView {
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

    private fun setThemeMode(mode: String) {
        // Kontrak sama dengan NoveraApp: SharedPreferences "novera" key "theme"
        // ("system"/"light"/"dark") + setDefaultNightMode langsung.
        requireContext().getSharedPreferences("novera", Context.MODE_PRIVATE)
            .edit().putString("theme", mode).apply()
        AppCompatDelegate.setDefaultNightMode(when (mode) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        })
    }

    private fun buildPlayback() {
        val rows = addGroup(getString(R.string.m3_group_playback))
        rowSwitch(rows, getString(R.string.m3_set_resume),
            "", MusicMockData.prefResume) { MusicMockData.prefResume = it }
        rowSwitch(rows, getString(R.string.m3_set_autoplay),
            "", MusicMockData.prefAutoplay) { MusicMockData.prefAutoplay = it }
        rowSwitch(rows, getString(R.string.m3_set_shuffle),
            "", MusicMockData.prefShuffleDefault) { MusicMockData.prefShuffleDefault = it }
        rowLink(rows, getString(R.string.m3_set_repeat),
            "", repeatLabel()) {
            MusicMockData.prefRepeatIdx = (MusicMockData.prefRepeatIdx + 1) % 3
            Ext.demoToast(requireContext(), repeatLabel())
            buildAll()
        }
        rowSwitch(rows, getString(R.string.m3_set_queue),
            "", MusicMockData.prefRememberQueue) { MusicMockData.prefRememberQueue = it }
        rowSwitch(rows, getString(R.string.m3_set_stopexit),
            "", MusicMockData.prefStopOnExit) { MusicMockData.prefStopOnExit = it }
        rowSwitch(rows, getString(R.string.m3_set_notif),
            "", MusicMockData.prefMediaNotification) { MusicMockData.prefMediaNotification = it }
        rowSwitch(rows, getString(R.string.m3_set_lock),
            "", MusicMockData.prefLockScreen) { MusicMockData.prefLockScreen = it }
        rowSwitch(rows, getString(R.string.m3_set_headset),
            "", MusicMockData.prefHeadset) { MusicMockData.prefHeadset = it }
    }

    private fun repeatLabel(): String = when (MusicMockData.prefRepeatIdx) {
        1 -> getString(R.string.m3_set_repeat_all)
        2 -> getString(R.string.m3_set_repeat_one)
        else -> getString(R.string.m3_set_repeat_off)
    }

    private fun buildLyrics() {
        val rows = addGroup(getString(R.string.m3_group_lyrics))
        val d = resources.displayMetrics.density
        val ctx = requireContext()
        val wrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
        }
        val sizeNow = m3Prefs().getInt("m3_lyrics_size", 16)
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(TextView(ctx).apply {
            text = getString(R.string.m3_set_lyrics_size)
            textSize = 13.5f
            setTextColor(ctx.getColor(R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val value = TextView(ctx).apply {
            text = "$sizeNow sp"
            textSize = 12.5f
            typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ctx.getColor(R.color.gold_text))
        }
        head.addView(value)
        wrap.addView(head)
        wrap.addView(SeekBar(ctx).apply {
            max = 8 // 14..22 sp
            progress = sizeNow - 14
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    value.text = "${p + 14} sp"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    sb?.let { m3Prefs().edit().putInt("m3_lyrics_size", it.progress + 14).apply() }
                }
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * d).toInt() })
        rows.addView(wrap)
        filtered.add(Triple(getString(R.string.m3_set_lyrics_size), wrap, rows.parent as ViewGroup))

        rowSwitch(rows, getString(R.string.m3_set_lyrics_scroll),
            "", m3Prefs().getBoolean("m3_lyrics_autoscroll", true)) {
            m3Prefs().edit().putBoolean("m3_lyrics_autoscroll", it).apply()
        }
        rowSwitch(rows, getString(R.string.m3_set_dynbar),
            getString(R.string.m3_set_dynbar_sub), MusicMockData.prefDynamicBar) {
            MusicMockData.prefDynamicBar = it
        }
    }

    private fun buildLocal() {
        val rows = addGroup(getString(R.string.m3_group_local))
        rowLink(rows, getString(R.string.m3_set_rescan), "", "") {
            MusicSheets.scanSheet(requireActivity(), {}, null)
        }
        rowLink(rows, getString(R.string.m3_set_excluded), "",
            MusicLogic.countLabel(MusicMockData.excludedFolders.size)) { showExcluded() }
        rowLink(rows, getString(R.string.m3_set_permission), "", "") {
            Ext.go(requireActivity(), MusicPermissionActivity::class.java)
        }
    }

    private fun showExcluded() {
        val act = requireActivity()
        val items = MusicMockData.excludedFolders.map { p ->
            MusicSheets.SheetItem(R.drawable.ic_folder, p) {
                Dialogs.confirm(act, getString(R.string.m3_set_excluded), p,
                    getString(R.string.m3_repo_uninstall_pos)) {
                    MusicPrefs.removeExcludedFolder(p)
                    buildAll()
                }
            }
        }.toMutableList()
        items.add(MusicSheets.SheetItem(R.drawable.ic_add,
            getString(R.string.m3_set_excluded_add)) {
            Dialogs.formSheet(act, getString(R.string.m3_set_excluded_add),
                listOf(Triple("/storage/emulated/0/Music/…", "", false))) { values ->
                val p = values.getOrNull(0)?.trim() ?: ""
                if (p.isNotBlank()) MusicMockData.addExcludedFolder(p)
                buildAll()
            }
        })
        MusicSheets.listSheet(act, getString(R.string.m3_set_excluded), "", items)
    }

    private fun buildWriting() {
        val rows = addGroup(getString(R.string.m3_group_writing))
        val plName = MusicMockData.defaultWritingPlaylistId
            ?.let { MusicMockData.playlist(it)?.name }
            ?: getString(R.string.music_write_none)
        rowLink(rows, getString(R.string.m3_set_writing_pl), "", plName) {
            Ext.go(requireActivity(), MusicPickerActivity::class.java,
                "mode" to MusicPickerActivity.MODE_WRITING_PLAYLIST)
        }
        rowSwitch(rows, getString(R.string.m3_set_writing_restore),
            "", MusicMockData.prefRestoreWriting) { MusicMockData.prefRestoreWriting = it }
        rowLink(rows, getString(R.string.m3_set_session), "",
            getString(R.string.music_write_minutes_fmt, MusicMockData.prefWritingSessionMin)) {
            val opts = MusicLogic.sessionOptions
            MaterialAlertDialogBuilder(requireActivity())
                .setTitle(getString(R.string.m3_set_session))
                .setItems(opts.map { getString(R.string.music_write_minutes_fmt, it) }
                    .toTypedArray()) { _, which ->
                    MusicMockData.prefWritingSessionMin = opts[which]
                    buildAll()
                }
                .show()
        }
        rowSwitch(rows, getString(R.string.m3_set_stop_end),
            "", MusicMockData.prefStopMusicOnSessionEnd) {
            MusicMockData.prefStopMusicOnSessionEnd = it
        }
    }

    private fun buildAbout() {
        val rows = addGroup(getString(R.string.m3_set_about))
        rowLink(rows, getString(R.string.m3_set_version_fmt, BuildConfig.VERSION_NAME),
            "", "") {
            Dialogs.info(requireActivity(), getString(R.string.music_name),
                getString(R.string.music_tagline))
        }
    }

    /** Pencarian setelan: baris tak cocok disembunyikan; grup kosong ikut tersembunyi. */
    private fun filterRows(q: String) {
        val perGroup = HashMap<ViewGroup, Int>()
        for ((label, rowView, group) in filtered) {
            val show = q.isBlank() || label.contains(q, true)
            rowView.visibility = if (show) View.VISIBLE else View.GONE
            if (show) perGroup[group] = (perGroup[group] ?: 0) + 1
        }
        for ((group, n) in perGroup) {
            val box = group.parent as? ViewGroup ?: continue
            val label = if (box.childCount > 0) box.getChildAt(0) else null
            group.visibility = if (n > 0) View.VISIBLE else View.GONE
            label?.visibility = group.visibility
            box.visibility = View.VISIBLE
        }
        if (q.isNotBlank()) {
            // grup yang tak punya baris cocok disembunyikan bersama labelnya
            val allBoxes = ArrayList<ViewGroup>()
            for ((_, _, group) in filtered) if (!allBoxes.contains(group)) allBoxes.add(group)
            for ((_, _, group) in filtered) {
                val box = group.parent as? ViewGroup ?: continue
                if (!perGroup.containsKey(group)) {
                    box.visibility = View.GONE
                }
            }
        } else {
            val seen = HashSet<ViewGroup>()
            for ((_, _, group) in filtered) {
                val box = group.parent as? ViewGroup ?: continue
                if (seen.add(box)) box.visibility = View.VISIBLE
            }
        }
    }
}
