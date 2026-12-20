package com.novera.app.ui.main

import com.novera.app.R

/**
 * Isi sidebar Novera (v0.9.18).
 *
 * Urutan di sini = urutan baris di bawah header sidebar. `enabled = false` berarti
 * layarnya belum dibangun (tahap perombakan berikutnya); baris tetap tampil tetapi
 * ditandai "Segera hadir" dan tidak bisa diklik — tidak pernah membuka layar kosong.
 */
object SidebarMenu {

    enum class Target { HOME, LIBRARY, PLANNING, NOTES, BACKUP, EXPORT, PRIVACY, ABOUT, SOON }

    data class Item(
        val key: String,
        val icon: Int,
        val label: String,
        val target: Target,
        val enabled: Boolean = true
    )

    fun items(): List<Item> = listOf(
        Item("home", R.drawable.ic_home, "Beranda", Target.HOME),
        Item("library", R.drawable.ic_book, "Library", Target.LIBRARY),
        Item("planning", R.drawable.ic_compass, "Planning", Target.PLANNING),
        Item("files", R.drawable.ic_file_text, "Manajemen Berkas", Target.SOON, enabled = false),
        Item("stats", R.drawable.ic_database, "Statistik & Kata", Target.SOON, enabled = false),
        Item("notes", R.drawable.ic_note, "Catatan Cepat", Target.NOTES),
        Item("backup", R.drawable.ic_cloud, "Cadangan", Target.BACKUP),
        Item("history", R.drawable.ic_clock, "Riwayat", Target.SOON, enabled = false),
        Item("export", R.drawable.ic_swap, "Impor / Ekspor", Target.EXPORT),
        Item("trash", R.drawable.ic_trash, "Tempat Sampah", Target.SOON, enabled = false),
        Item("privacy", R.drawable.ic_shield, "Privasi & Keamanan", Target.PRIVACY),
        Item("about", R.drawable.ic_info, "Tentang Novera", Target.ABOUT)
    )
}
