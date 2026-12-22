package com.novera.app.util

import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.novera.app.R
import com.novera.app.data.World

/** Dialog & bottom sheet demo — semua tindakan integrasi nyata diberi label Demo. */
object Dialogs {

    fun confirm(ctx: android.content.Context, title: String, body: String,
                positive: String = ctx.getString(R.string.btn_hapus),
                danger: Boolean = true, onYes: () -> Unit) {
        MaterialAlertDialogBuilder(ctx)
            .setTitle(title).setMessage(body)
            .setNegativeButton(R.string.btn_batal, null)
            .setPositiveButton(positive) { _, _ -> onYes() }
            .show()
    }

    /** [onDone] opsional dipanggil saat tombol positif ditekan (trailing lambda terikat ke parameter TERAKHIR ini). */
    fun info(ctx: android.content.Context, title: String, body: String, posText: String = "Pahami",
             onDone: (() -> Unit)? = null) {
        MaterialAlertDialogBuilder(ctx)
            .setTitle(title).setMessage(body)
            .setPositiveButton(posText) { _, _ -> onDone?.invoke() }.show()
    }

    /** Simulasi tombol Google — BUKAN OAuth. Integrasi Google Sign-In di tahap engineering. */
    fun googleSignInInfo(ctx: android.content.Context, onProceed: () -> Unit) {
        MaterialAlertDialogBuilder(ctx)
            .setTitle("Masuk dengan Google")
            .setMessage("Google Sign-In belum aktif di perangkat ini: tidak ada OAuth, dan tidak ada kredensial yang diminta atau disimpan. Kamu bisa memakai Novera secara lokal.\n\nLanjutkan?")
            .setNegativeButton(R.string.btn_batal, null)
            .setPositiveButton("Lanjut") { _, _ -> onProceed() }
            .show()
    }

    fun forgotPassword(ctx: android.content.Context) {
        info(ctx, "Lupa kata sandi",
            "Alur reset kata sandi (email verifikasi, tautan reset) akan diimplementasikan pada tahap engineering. Alurnya akan hadir di pembaruan berikutnya.")
    }

    fun coverPickerInfo(ctx: android.content.Context) {
        info(ctx, "Unggah gambar",
            "Unggah gambar dari perangkat belum tersedia. Sementara, pilih salah satu gaya sampul bawaan Novera.")
    }

    /** Dokumen ToS/Privacy (ditampilkan di layar pengaturan). */
    fun doc(ctx: android.content.Context, title: String, body: String) {
        val d = ctx.resources.displayMetrics.density
        val tv = TextView(ctx).apply {
            text = body; textSize = 13f
            setTextColor(ctx.getColor(R.color.text_secondary))
            setPadding((20 * d).toInt(), (10 * d).toInt(), (20 * d).toInt(), (16 * d).toInt())
            setLineSpacing(2 * d, 1.1f)
        }
        MaterialAlertDialogBuilder(ctx).setTitle(title).setView(tv)
            .setPositiveButton("Tutup", null).show()
    }

    fun logout(ctx: android.content.Context, onYes: () -> Unit) {
        confirm(ctx, "Keluar dari akun?",
            "Kamu akan kembali ke layar Masuk. Naskah lokal tetap tersimpan di perangkat.",
            "Keluar", true, onYes)
    }

    /** Pindahkan Bab ke Arc lain — alternatif drag-and-drop (lebih nyaman di HP). */
    fun moveChapter(ctx: android.content.Context, world: com.novera.app.data.NovelStore, currentArc: String?, onMoved: (String?) -> Unit) {
        val d = ctx.resources.displayMetrics.density
        val arcs = world.seasons.flatMap { world.arcsOf(it.id) }
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0) }
        val group = android.widget.RadioGroup(ctx).apply { orientation = LinearLayout.VERTICAL }
        var selected: String? = currentArc
        val none = RadioButton(ctx).apply {
            text = "Bab tanpa Arc"
            setTextColor(ctx.getColor(R.color.text_primary))
            textSize = 14.5f
            isChecked = currentArc == null
            setOnClickListener { selected = null }
            minHeight = (44 * d).toInt()
        }
        group.addView(none)
        arcs.forEach { a ->
            val r = RadioButton(ctx).apply {
                text = "Arc ${a.no.toString().padStart(2, '0')} — ${a.title}"
                setTextColor(ctx.getColor(R.color.text_primary))
                textSize = 14.5f
                isChecked = currentArc == a.id
                setOnClickListener { selected = a.id }
                minHeight = (44 * d).toInt()
            }
            group.addView(r)
        }
        box.addView(group)
        val scroll = ScrollView(ctx).apply { addView(box) }
        MaterialAlertDialogBuilder(ctx)
            .setTitle("Pindahkan Bab ke…")
            .setView(scroll)
            .setNegativeButton(R.string.btn_batal, null)
            .setPositiveButton("Pindahkan") { _, _ -> onMoved(selected) }
            .show()
    }

    /** Sheet form generik kecil (tambah Arc / event / entri world / versi karakter). */
    fun formSheet(ctx: android.content.Context, title: String,
                  fields: List<Triple<String, String, Boolean>>, // label, prefill, multiline
                  onDone: (List<String>) -> Unit) {
        val d = ctx.resources.displayMetrics.density
        val sheet = BottomSheetDialog(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding((20 * d).toInt(), (16 * d).toInt(), (20 * d).toInt(), (24 * d).toInt())
        }
        val grab = View_1px(ctx)
        box.addView(grab, LinearLayout.LayoutParams((40 * d).toInt(), (4 * d).toInt()).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val t = TextView(ctx).apply {
            text = title; textSize = 16f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ctx.getColor(R.color.text_primary))
        }
        val tl = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        tl.topMargin = (10 * d).toInt(); tl.bottomMargin = (6 * d).toInt()
        box.addView(t, tl)
        val inputs = mutableListOf<EditText>()
        fields.forEach { (label, prefill, multi) ->
            val l = TextView(ctx).apply {
                text = label; textSize = 12.5f; setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ctx.getColor(R.color.text_secondary))
            }
            box.addView(l, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (12 * d).toInt() })
            val e = EditText(ctx).apply {
                hint = "…"
                setText(prefill)
                setBackgroundResource(R.drawable.bg_input)
                setTextColor(ctx.getColor(R.color.text_primary))
                setHintTextColor(ctx.getColor(R.color.text_tertiary))
                textSize = 15f
                minHeight = (48 * d).toInt()
                setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
                if (multi) minLines = 3 else maxLines = 1
            }
            inputs.add(e)
            box.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val cancel = TextView(ctx).apply {
            text = ctx.getString(R.string.btn_batal)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_btn_soft)
            setTextColor(ctx.getColor(R.color.text_primary)); textSize = 14f
            minHeight = (44 * d).toInt()
            includeFontPadding = false
            setOnClickListener { sheet.dismiss() }
        }
        val ok = TextView(ctx).apply {
            text = "Simpan"
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_btn_primary)
            setTextColor(ctx.getColor(R.color.gold_ink)); textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            minHeight = (44 * d).toInt()
            includeFontPadding = false
            setOnClickListener {
                onDone(inputs.map { it.text.toString().trim() }); sheet.dismiss()
            }
        }
        row.addView(cancel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = (10 * d).toInt() })
        row.addView(ok, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))
        val rl = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rl.topMargin = (18 * d).toInt()
        box.addView(row, rl)
        sheet.setContentView(box)
        sheet.show()
    }

    class View_1px(ctx: android.content.Context) : android.view.View(ctx) {
        override fun onDraw(c: android.graphics.Canvas) {
            c.drawColor(context.getColor(R.color.border_strong))   // 'ctx' = parameter konstruktor, tak terlihat di sini
        }
    }
}
