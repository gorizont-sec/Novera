package com.novera.app.ui.main

import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.tabs.TabLayout
import com.novera.app.R
import com.novera.app.data.NovelStore
import com.novera.app.ui.files.FileManagerActivity
import com.novera.app.ui.settings.AboutActivity
import com.novera.app.ui.settings.AppearanceActivity
import com.novera.app.ui.settings.DemoStateActivity
import com.novera.app.ui.settings.EditorSettingsActivity
import com.novera.app.ui.settings.NotificationsActivity
import com.novera.app.ui.settings.PrivacyActivity
import com.novera.app.ui.settings.ProfileActivity
import com.novera.app.ui.settings.StorageActivity
import com.novera.app.ui.tools.BackupActivity
import com.novera.app.ui.tools.ImportExportActivity
import com.novera.app.util.AppOptions
import com.novera.app.util.Dialogs
import com.novera.app.util.Ext
import com.novera.app.util.FaqCatalog
import com.novera.app.util.WordCountEngine
import com.novera.app.util.dp

/**
 * SETTINGS — layar Pengaturan lengkap (tahap 5 perombakan, v0.9.22).
 *
 * Dua tab:
 * - Opsi: preferensi yang benar-benar tersimpan (tema, mode hitung kata awal, kurangi
 *   gerakan, folder penyimpanan) plus pintasan ke halaman detail lain.
 * - FAQs: daftar tanya jawab per kategori dengan pencarian langsung.
 */
class SettingsFragment : Fragment() {

    private val faqOpen = mutableSetOf<String>()

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View =
        i.inflate(R.layout.fragment_settings, c, false)

    override fun onViewCreated(v: View, s: Bundle?) {
        val user = NovelStore.user
        v.findViewById<TextView>(R.id.tvName).text = user.name
        v.findViewById<TextView>(R.id.tvEmail).text = user.email
        Ext.setAvatar(v.findViewById(R.id.avatar), user.name, 0)
        v.findViewById<View>(R.id.rowProfile).setOnClickListener { Ext.go(requireContext(), ProfileActivity::class.java) }

        setupTabs(v)
        fillRows(v)
        addOptionCards(v)
        setupFaq(v)
    }

    // ------------------------------------------------------------------ tab

    private fun setupTabs(v: View) {
        val tabs = v.findViewById<TabLayout>(R.id.tabSettings)
        tabs.addTab(tabs.newTab().setText(R.string.settings_tab_options))
        tabs.addTab(tabs.newTab().setText(R.string.settings_tab_faqs))
        val opsi = v.findViewById<View>(R.id.scrollOpsi)
        val faq = v.findViewById<View>(R.id.scrollFaq)
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(t: TabLayout.Tab) {
                val showOptions = t.position == 0
                opsi.visibility = if (showOptions) View.VISIBLE else View.GONE
                faq.visibility = if (showOptions) View.GONE else View.VISIBLE
            }
            override fun onTabUnselected(t: TabLayout.Tab) {}
            override fun onTabReselected(t: TabLayout.Tab) {}
        })
    }

    // ------------------------------------------------------------- baris tautan

    private fun fillRows(v: View) {
        fillRow(v, R.id.rowAppearance, R.drawable.ic_sun, "Tampilan", "Tema gelap/terang/sistem") {
            Ext.go(requireContext(), AppearanceActivity::class.java)
        }
        fillRow(v, R.id.rowEditorSet, R.drawable.ic_type, "Editor", "Font, ukuran, line spacing") {
            Ext.go(requireContext(), EditorSettingsActivity::class.java)
        }
        fillRow(v, R.id.rowStorage, R.drawable.ic_database, "Penyimpanan", "Status lokal") {
            Ext.go(requireContext(), StorageActivity::class.java)
        }
        fillRow(v, R.id.rowFiles, R.drawable.ic_file_text, getString(R.string.settings_files_title),
            getString(R.string.settings_files_sub)) {
            Ext.go(requireContext(), FileManagerActivity::class.java)
        }
        // v0.9.35: subtitle cadangan NYATA (waktu backup terakhir / status folder).
        fillRow(v, R.id.rowBackup, R.drawable.ic_cloud, "Backup & Cloud", backupSubtitle()) {
            Ext.go(requireContext(), BackupActivity::class.java)
        }
        fillRow(v, R.id.rowIO, R.drawable.ic_swap, "Import / Export", "TXT, MD, DOCX, PDF — rencana") {
            Ext.go(requireContext(), ImportExportActivity::class.java)
        }
        fillRow(v, R.id.rowNotif, R.drawable.ic_bell, "Notifikasi", "Pengingat draft & backup") {
            Ext.go(requireContext(), NotificationsActivity::class.java)
        }
        fillRow(v, R.id.rowDemo, R.drawable.ic_zap, "Mode Uji Tampilan", "Empty state, offline, gagal muat") {
            Ext.go(requireContext(), DemoStateActivity::class.java)
        }
        fillRow(v, R.id.rowPrivacy, R.drawable.ic_shield, "Privasi & Keamanan", "Kunci aplikasi (desain)") {
            Ext.go(requireContext(), PrivacyActivity::class.java)
        }
        fillRow(v, R.id.rowAbout, R.drawable.ic_info, "Tentang Novera", "Versi, FAQ, Terms/Privacy") {
            Ext.go(requireContext(), AboutActivity::class.java)
        }
        v.findViewById<View>(R.id.rowLogout).setOnClickListener {
            Dialogs.logout(requireContext()) {
                Ext.toast(requireContext(), "Keluar")
                Ext.go(requireContext(), com.novera.app.ui.auth.LoginActivity::class.java)
                requireActivity().finishAffinity()
            }
        }
    }

    private fun fillRow(root: View, rowId: Int, iconRes: Int, title: String, sub: String?, onClick: () -> Unit) {
        val row = root.findViewById<LinearLayout>(rowId)
        row.removeAllViews()
        val ctx = requireContext()
        val d = 36.dp(ctx)
        val tile = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER
            background = ctx.getDrawable(R.drawable.bg_tile_gold)
            layoutParams = LinearLayout.LayoutParams(d, d)
        }
        tile.addView(ImageView(ctx).apply {
            setImageResource(iconRes)
            setColorFilter(ctx.getColor(R.color.gold_text))
            layoutParams = LinearLayout.LayoutParams(18.dp(ctx), 18.dp(ctx))
        })
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(ctx).apply {
            text = title; textSize = 14.5f
            setTextColor(ctx.getColor(R.color.text_primary))
            setTypeface(typeface, Typeface.BOLD)
        })
        if (sub != null) col.addView(TextView(ctx).apply {
            text = sub; textSize = 11.5f
            setTextColor(ctx.getColor(R.color.text_tertiary))
        })
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.leftMargin = 12.dp(ctx)
        row.addView(tile)
        row.addView(col, lp)
        row.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_chevron_right)
            setColorFilter(ctx.getColor(R.color.text_tertiary))
            layoutParams = LinearLayout.LayoutParams(16.dp(ctx), 16.dp(ctx))
        })
        row.setOnClickListener { onClick() }
    }

    // ------------------------------------------------------- opsi tersimpan

    private fun addOptionCards(v: View) {
        val content = v.findViewById<LinearLayout>(R.id.settingsContent)
        val anchor = v.findViewById<View>(R.id.rowStorage)
        val at = content.indexOfChild(anchor) + 1
        content.addView(modeCard(), at)
        content.addView(motionCard(), at + 1)
    }

    /** Mode hitung kata awal — dibaca oleh layar Statistik & Kata. */
    private fun modeCard(): View {
        val ctx = requireContext()
        val card = optionCard()
        card.addView(titleView(getString(R.string.settings_mode_title), 14.5f, R.color.text_primary, true))
        card.addView(titleView(getString(R.string.settings_mode_sub), 11.5f, R.color.text_tertiary, false))

        val group = MaterialButtonToggleGroup(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        val modes = listOf(
            WordCountEngine.Mode.LITERAL,
            WordCountEngine.Mode.CJK,
            WordCountEngine.Mode.WORDS,
            WordCountEngine.Mode.ALL
        )
        val buttons = modes.map { mode ->
            mode to MaterialButton(ctx).apply {
                id = View.generateViewId()
                text = WordCountEngine.label(mode)
                textSize = 11.5f
                minWidth = 0
                minHeight = 38.dp(ctx)
                insetTop = 0
                insetBottom = 0
            }
        }
        buttons.forEach { pair ->
            group.addView(pair.second, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        val saved = AppOptions.defaultMode(ctx)
        group.check((buttons.firstOrNull { it.first == saved } ?: buttons[2]).second.id)
        group.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            buttons.firstOrNull { it.second.id == checkedId }?.let { AppOptions.setDefaultMode(ctx, it.first) }
        }
        card.addView(group, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 10.dp(ctx) })
        return card
    }

    /** Kurangi gerakan — efek jelly/overscroll langsung no-op; animasi sistem tetap dihormati. */
    private fun motionCard(): View {
        val ctx = requireContext()
        val card = optionCard()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(titleView(getString(R.string.settings_motion_title), 14.5f, R.color.text_primary, true))
        col.addView(titleView(getString(R.string.settings_motion_sub), 11.5f, R.color.text_tertiary, false))
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = 10.dp(ctx)
        })
        row.addView(MaterialSwitch(ctx).apply {
            isChecked = AppOptions.reduceMotion(ctx)
            setOnCheckedChangeListener { _, on -> AppOptions.setReduceMotion(ctx, on) }
        })
        card.addView(row)
        return card
    }

    private fun optionCard(): LinearLayout {
        val ctx = requireContext()
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.getDrawable(R.drawable.bg_card)
            setPadding(16.dp(ctx), 14.dp(ctx), 16.dp(ctx), 12.dp(ctx))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6.dp(ctx) }
        }
    }

    private fun titleView(text: String, size: Float, colorRes: Int, bold: Boolean): TextView {
        val ctx = requireContext()
        return TextView(ctx).apply {
            this.text = text
            textSize = size
            setTextColor(ctx.getColor(colorRes))
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 2.dp(ctx), 0, 2.dp(ctx))
        }
    }

    // ------------------------------------------------------------------ FAQ

    private fun setupFaq(v: View) {
        val field = v.findViewById<EditText>(R.id.etFaqSearch)
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { renderFaq(v, s?.toString().orEmpty()) }
        })
        renderFaq(v, "")
    }

    private fun renderFaq(v: View, query: String) {
        val box = v.findViewById<LinearLayout>(R.id.faqContent) ?: return
        box.removeAllViews()
        val found = FaqCatalog.search(query)
        if (found.isEmpty()) {
            box.addView(titleView(getString(R.string.settings_faq_empty), 12.5f, R.color.text_tertiary, false).apply {
                setPadding(4.dp(requireContext()), 18.dp(requireContext()), 0, 0)
            })
            return
        }
        FaqCatalog.grouped(found).forEach { (category, list) ->
            box.addView(titleView(category.uppercase(), 11f, R.color.text_tertiary, true).apply {
                letterSpacing = 0.08f
                setPadding(4.dp(requireContext()), 16.dp(requireContext()), 0, 6.dp(requireContext()))
            })
            list.forEach { item -> box.addView(faqRow(item)) }
        }
    }

    private fun faqRow(item: FaqCatalog.Item): View {
        val ctx = requireContext()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.getDrawable(R.drawable.bg_card)
            setPadding(16.dp(ctx), 12.dp(ctx), 16.dp(ctx), 12.dp(ctx))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6.dp(ctx) }
        }
        val question = titleView(item.question, 14f, R.color.text_primary, true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val answer = titleView(item.answer, 12.5f, R.color.text_secondary, false).apply {
            setLineSpacing(2.dp(ctx).toFloat(), 1f)
            visibility = if (faqOpen.contains(item.question)) View.VISIBLE else View.GONE
        }
        card.addView(question)
        card.addView(answer)
        card.setOnClickListener {
            if (faqOpen.remove(item.question)) {
                answer.visibility = View.GONE
            } else {
                faqOpen.add(item.question)
                answer.visibility = View.VISIBLE
            }
        }
        return card
    }

    /** v0.9.35: status cadangan nyata untuk baris Pengaturan. */
    private fun backupSubtitle(): String {
        val prefs = com.novera.app.util.BackupPrefs.get(requireContext())
        if (prefs.lastBackupEpochMs <= 0) return getString(R.string.settings_backup_sub_real)
        return "Backup terakhir " + android.text.format.DateFormat.format(
            "d MMM yyyy · HH:mm", java.util.Date(prefs.lastBackupEpochMs)
        ).toString()
    }
}
