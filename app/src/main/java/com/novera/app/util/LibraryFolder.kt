package com.novera.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract

/**
 * LibraryFolder (v0.9.21) — folder penyimpanan naskah yang dipilih pengguna (SAF).
 *
 * Pilihan disimpan di SharedPreferences `novera_library` bersama izin persisten, jadi
 * folder tetap bisa dipakai setelah aplikasi ditutup atau HP restart. Folder ini dipakai
 * untuk cadangan (ZIP) dan impor (ZIP). Data utama tetap di Room; folder bukan sumber
 * kebenaran, hanya tujuan berkas.
 */
object LibraryFolder {

    private const val PREFS = "novera_library"
    private const val KEY_URI = "tree_uri"
    private const val KEY_NAME = "tree_name"

    @Volatile
    private var uriString: String? = null

    @Volatile
    private var label: String = ""

    fun bind(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        uriString = prefs.getString(KEY_URI, null)
        label = prefs.getString(KEY_NAME, "") ?: ""
    }

    val isSet: Boolean get() = uriString != null
    val uri: Uri? get() = uriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
    val name: String get() = label

    /** Simpan folder terpilih + ambil izin baca/tulis persisten. */
    fun set(context: Context, treeUri: Uri) {
        val resolver = context.applicationContext.contentResolver
        runCatching {
            resolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        val text = displayName(context, treeUri)
        uriString = treeUri.toString()
        label = text
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_URI, uriString).putString(KEY_NAME, text).apply()
    }

    fun clear(context: Context) {
        uriString = null
        label = ""
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().clear().apply()
    }

    /** Nama folder untuk ditampilkan; jatuh ke segmen URI bila query gagal. */
    private fun displayName(context: Context, treeUri: Uri): String {
        val fallback = treeUri.lastPathSegment ?: "Folder"
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            context.contentResolver.query(docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
    }
}
