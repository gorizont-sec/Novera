package com.novera.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * CoverImages (v0.9.37) — unggah gambar sampul/portret yang BENAR-BENAR bekerja.
 *
 * Sebelumnya tombol "Unggah gambar" hanya membuka dialog "belum tersedia"; kolom
 * `coverPath`/`portraitPath` hanya pernah terisi lewat pemulihan cadangan.
 *
 * Alur:
 * 1. [CoverImagePicker] membuka Photo Picker sistem (tanpa izin penyimpanan;
 *    di perangkat lama ActivityResult otomatis memakai pemilih dokumen).
 * 2. [importFromUri] menyalin gambar ke `filesDir/covers/` sebagai JPEG terkompresi
 *    (sisi terpanjang maks [MAX_EDGE]) supaya database/ZIP tidak membengkak.
 * 3. Jalur berkas disimpan di kolom Room `coverPath`/`portraitPath`; cadangan ZIP
 *    (`BackupRunner.coverBytes`) membaca berkas ini, dan pemulihan menulisnya kembali.
 */
object CoverImages {
    const val MAX_EDGE = 1200
    const val JPEG_QUALITY = 88

    fun dir(context: Context): File = File(context.filesDir, "covers").apply { mkdirs() }

    /** Salin gambar dari [uri] ke penyimpanan aplikasi; null bila gambar tak terbaca. */
    fun importFromUri(context: Context, uri: Uri, base: String): String? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_EDGE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        val scaled = scaleDown(bmp)
        val file = File(dir(context), "${base}_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        file.absolutePath
    }.getOrNull()

    private fun scaleDown(bmp: Bitmap): Bitmap {
        val longest = maxOf(bmp.width, bmp.height)
        if (longest <= MAX_EDGE) return bmp
        val ratio = MAX_EDGE.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bmp,
            (bmp.width * ratio).toInt().coerceAtLeast(1),
            (bmp.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    /** Hapus berkas lama (kegagalan diabaikan — berkas yatim tidak mengganggu aplikasi). */
    fun delete(path: String?) {
        path?.let { runCatching { File(it).delete() } }
    }

    /**
     * v0.9.40: bersihkan cache gambar di disk setelah restore. Loader Novera
     * (`CoverArt`, `Ext.setAvatarPhoto`) mendekode langsung dari berkas dan tidak
     * menyimpan bitmap statis, jadi yang perlu dibersihkan adalah sisa cache
     * disk/sementara agar gambar hasil restore selalu dibaca dari berkas baru.
     */
    fun clearCaches(context: Context) {
        runCatching { File(context.cacheDir, "cover_cache").deleteRecursively() }
        runCatching { File(context.cacheDir, "image_cache").deleteRecursively() }
    }
}

/**
 * Pembungkus Photo Picker untuk satu layar. Dibuat SEKALI di `onCreate` (syarat
 * `registerForActivityResult`). [onReady] dipanggil di main thread dengan jalur
 * gambar saat ini: berubah bila pengguna memilih/menghapus, tetap bila dibatalkan.
 */
class CoverImagePicker(
    private val activity: AppCompatActivity,
    private val base: String,
    private val onReady: (String?) -> Unit
) {
    private var current: String? = null

    private val launcher = activity.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) { onReady(current); return@registerForActivityResult }
        activity.lifecycleScope.launch(Dispatchers.IO) {
            val path = CoverImages.importFromUri(activity, uri, base)
            withContext(Dispatchers.Main) {
                if (path == null) {
                    Toast.makeText(activity, activity.getString(com.novera.app.R.string.cover_import_fail), Toast.LENGTH_SHORT).show()
                } else {
                    CoverImages.delete(current)
                    current = path
                }
                onReady(current)
            }
        }
    }

    val currentPath: String? get() = current

    fun pick() {
        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    /** Pasang jalur awal (mode edit) tanpa memicu panggilan balik. */
    fun restore(path: String?) { current = path }

    fun clear() {
        CoverImages.delete(current)
        current = null
        onReady(null)
    }
}
