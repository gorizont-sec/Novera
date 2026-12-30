package com.novera.app.util

import android.content.Context
import android.content.Intent
import android.widget.TextView
import android.widget.Toast
import com.novera.app.R
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Helper status, format angka Indonesia, avatar inisial, dan navigasi antar layar. */
object Ext {

    private val LABELS = mapOf(
        "ide" to "Ide", "draft" to "Draft", "revisi" to "Revisi", "selesai" to "Selesai",
        "hiatus" to "Hiatus", "ditulis" to "Sedang ditulis", "perencanaan" to "Perencanaan",
        "direncanakan" to "Direncanakan", "arsip" to "Arsip"
    )
    fun statusLabel(s: String): String = LABELS[s] ?: s

    /** Warna teks badge status (konsisten di seluruh aplikasi; selalu disertai teks, bukan warna saja). */
    fun statusColor(s: String): Int = when (s) {
        "ide", "perencanaan", "direncanakan" -> R.color.cyan
        "draft", "ditulis" -> R.color.gold_text
        "revisi", "hiatus" -> R.color.warning
        "selesai" -> R.color.success
        else -> R.color.text_secondary
    }

    fun statusBadgeBg(s: String): Int = when (s) {
        "ide", "perencanaan", "direncanakan" -> R.drawable.bg_badge_ide
        "draft", "ditulis" -> R.drawable.bg_badge_draft
        "revisi", "hiatus" -> R.drawable.bg_badge_revisi
        "selesai" -> R.drawable.bg_badge_selesai
        else -> R.drawable.bg_badge_neutral
    }

    fun setBadge(tv: TextView, status: String) {
        tv.text = statusLabel(status)
        tv.setBackgroundResource(statusBadgeBg(status))
        tv.setTextColor(tv.context.getColor(statusColor(status)))
        val d = tv.context.resources.displayMetrics.density
        tv.setPadding((9 * d).toInt(), (3 * d).toInt(), (9 * d).toInt(), (3 * d).toInt())
    }

    /** Format angka gaya Indonesia: 4.624 */
    fun fmt(n: Int): String =
        DecimalFormat("#,###", DecimalFormatSymbols.getInstance(Locale("in", "ID"))).format(n.toLong())

    fun initials(name: String): String =
        name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercase() }.joinToString("")

    fun setAvatar(tv: TextView, name: String, idx: Int) {
        val bgs = intArrayOf(R.drawable.bg_avatar_0, R.drawable.bg_avatar_1, R.drawable.bg_avatar_2,
            R.drawable.bg_avatar_3, R.drawable.bg_avatar_4)
        tv.setBackgroundResource(bgs[idx % bgs.size])
        tv.text = initials(name)
    }

    /**
     * v0.9.37: foto karakter nyata sebagai avatar lingkaran. Mengembalikan `false`
     * (dan membiarkan inisial) bila berkas tidak ada/tidak terbaca.
     */
    fun setAvatarPhoto(tv: TextView, path: String?): Boolean {
        if (path.isNullOrBlank() || !java.io.File(path).exists()) return false
        return runCatching {
            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
            val bmp = android.graphics.BitmapFactory.decodeFile(path, opts) ?: return false
            val rd = androidx.core.graphics.drawable.RoundedBitmapDrawableFactory.create(tv.resources, bmp)
            rd.isCircular = true
            tv.background = rd
            tv.text = ""
            true
        }.getOrDefault(false)
    }

    fun go(ctx: Context, cls: Class<*>, vararg params: Pair<String, String>) {
        val i = Intent(ctx, cls)
        params.forEach { i.putExtra(it.first, it.second) }
        ctx.startActivity(i)
    }

    /** Toast pendek dengan pesan netral (tanpa label tambahan apa pun). */
    fun toast(ctx: Context, msg: String) =
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
}

/** Label bab: Bab 03 / Prolog / Epilog. */
fun chapterLabel(no: Int?, kind: com.novera.app.data.ChKind): String = when (kind) {
    com.novera.app.data.ChKind.PROLOG -> "Prolog"
    com.novera.app.data.ChKind.EPILOG -> "Epilog"
    else -> "Bab ${(no ?: 0).toString().padStart(2, '0')}"
}

/** dp helper untuk kode programatis. */
fun Int.dp(context: Context): Int = (this * context.resources.displayMetrics.density).toInt()
