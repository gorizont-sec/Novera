package com.novera.app.util

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.novera.app.data.NovelStore
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * LibraryArchive (v0.9.21) — baca/tulis ZIP naskah di folder pilihan pengguna (SAF).
 *
 * Tulis: satu berkas ZIP baru di folder pilihan. Nama sama diganti (berkas lama dihapus
 * dulu) supaya tidak menumpuk berkas `(1)`, `(2)`.
 * Baca: ZIP dari mana pun lewat pemilih berkas sistem; isi dibatasi agar memori aman.
 * Semua panggilan I/O harus dijalankan di background (layar memakai lifecycleScope + IO).
 */
object LibraryArchive {

    private const val MAX_ENTRIES = 5000
    private const val MAX_TOTAL_BYTES = 32L * 1024L * 1024L

    /** Tulis ZIP ke folder pilihan. Mengembalikan nama berkas yang dibuat. */
    fun export(context: Context, folder: Uri, name: String, entries: List<NovelArchive.Entry>): String {
        val resolver = context.contentResolver
        val treeDoc = DocumentsContract.buildDocumentUriUsingTree(
            folder, DocumentsContract.getTreeDocumentId(folder)
        )
        // Ganti berkas dengan nama yang sama supaya cadangan tidak menumpuk.
        findChild(context, folder, name)?.let { old ->
            runCatching { DocumentsContract.deleteDocument(resolver, old) }
        }
        val file = DocumentsContract.createDocument(resolver, treeDoc, "application/zip", name)
            ?: throw IllegalStateException("Folder tidak bisa menulis berkas ZIP")
        resolver.openOutputStream(file, "w")?.use { out ->
            ZipOutputStream(out.buffered()).use { zip ->
                entries.forEach { entry ->
                    zip.putNextEntry(ZipEntry(entry.path))
                    zip.write(entry.text.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
            }
        } ?: throw IllegalStateException("Berkas ZIP tidak bisa dibuka untuk ditulis")
        return name
    }

    /** Baca isi ZIP: pasangan (nama relatif, isi teks). Berkas non-teks dilewati. */
    fun readZip(context: Context, uri: Uri): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        var total = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input.buffered()).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null && out.size < MAX_ENTRIES) {
                    val current = entry
                    if (!current.isDirectory) {
                        val bytes = zip.readBytes()
                        total += bytes.size
                        if (total > MAX_TOTAL_BYTES) break
                        if (!looksBinary(bytes)) {
                            out += current.name to String(bytes, Charsets.UTF_8)
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } ?: throw IllegalStateException("Berkas ZIP tidak bisa dibaca")
        return out
    }

    /** Impor ZIP ke basis data. Mengembalikan jumlah bab yang dibuat. */
    suspend fun importFrom(context: Context, uri: Uri): Int {
        val rows = NovelArchive.parse(readZip(context, uri))
        if (rows.isEmpty()) return 0
        return NovelStore.importRows(rows)
    }

    /** Nama ringkas file ZIP untuk pesan hasil, mis. `Novera-backup-20261220-1530.zip`. */
    fun displayName(context: Context, uri: Uri): String {
        val fallback = uri.lastPathSegment ?: "berkas.zip"
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
    }

    fun sizeLabel(bytes: Long): String =
        if (bytes >= 1024L * 1024L) String.format(Locale("in", "ID"), "%.1f MB", bytes / (1024.0 * 1024.0))
        else String.format(Locale("in", "ID"), "%d KB", (bytes / 1024L).coerceAtLeast(1L))

    private fun looksBinary(bytes: ByteArray): Boolean =
        bytes.any { it == 0.toByte() }

    /** Cari berkas dengan nama tertentu di folder pilihan (untuk menimpa cadangan lama). */
    private fun findChild(context: Context, folder: Uri, name: String): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            folder, DocumentsContract.getTreeDocumentId(folder)
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        return runCatching {
            context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val display = cursor.getString(1) ?: continue
                    if (display.equals(name, ignoreCase = true)) {
                        return@use DocumentsContract.buildDocumentUriUsingTree(folder, docId)
                    }
                }
                null
            }
        }.getOrNull()
    }
}
