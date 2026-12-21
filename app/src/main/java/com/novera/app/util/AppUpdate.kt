package com.novera.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Versi terbaru yang tersedia di GitHub Releases (hasil pengecekan updater).
 *  [notes] = catatan rilis (body) dari GitHub Release; "" bila tidak tersedia
 *  (mis. sumber fallback releases.atom tidak menyediakan body). */
data class UpdateInfo(val version: String, val downloadUrl: String, val notes: String = "")

/** Dilempar saat unduhan dibatalkan pengguna (tombol Batal) — bukan kegagalan jaringan. */
class DownloadCancelledException : Exception("Unduhan dibatalkan")

/**
 * Perbandingan versi & format angka — MURNI (tanpa import android.*) agar bisa diuji
 * di JVM biasa. Versi Novera berformat "0.9.9" (segmen numerik dipisah titik);
 * prefiks "v" dan sufiks "-beta" diperbolehkan dan diabaikan.
 */
object UpdateVersions {

    /** Batas karakter catatan rilis yang tampil di dialog update (anti dialog membengkak). */
    const val NOTES_MAX_CHARS = 1200

    /** "v0.9.9-beta" → [0, 9, 9]. Segmen tanpa digit angka di depan dianggap 0. */
    fun parseVersion(raw: String): List<Int> {
        val s = raw.trim().removePrefix("v").removePrefix("V")
        if (s.isEmpty()) return listOf(0)
        return s.split('.').map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    }

    /** true bila [latest] lebih baru daripada [current] (segmen hilang dianggap 0). */
    fun isNewer(current: String, latest: String): Boolean {
        val a = parseVersion(current)
        val b = parseVersion(latest)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (y != x) return y > x
        }
        return false
    }

    /** 48029696 → "45,8" (desimal koma, gaya Indonesia) — dipakai teks progres unduhan. */
    fun formatMb(bytes: Long): String =
        DecimalFormat("0.#", DecimalFormatSymbols(Locale("in", "ID")))
            .format(bytes / (1024.0 * 1024.0))

    /**
     * Rapikan catatan rilis (body GitHub Release, format Markdown) agar nyaman dibaca
     * di dialog "Update Tersedia": gambar/tautan Markdown dan tag HTML dibuang,
     * penekanan (**bold**, __italic__, `code`) dilucuti, heading "## " dirapikan,
     * bullet "- " / "* " menjadi "• ", penomoran dipertahankan, baris kosong beruntun
     * dirapatkan, dan panjang dibatasi [NOTES_MAX_CHARS] karakter (diakhiri "…").
     * MURNI operasi string — diuji di JVM tanpa Robolectric.
     */
    fun sanitizeNotes(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        s = Regex("!\\[([^\\]]*)]\\([^)]*\\)").replace(s, "$1")   // ![alt](url) → alt
        s = Regex("\\[([^\\]]*)]\\([^)]*\\)").replace(s, "$1")    // [teks](url) → teks
        s = Regex("</?[a-zA-Z][^>]*>").replace(s, "")             // tag HTML → ""
        s = s.replace("**", "").replace("__", "").replace("`", "")
        s = Regex("(?m)^#{1,6}\\s*").replace(s, "")               // heading Markdown
        s = Regex("(?m)^\\s*-\\s+").replace(s, "• ")
        s = Regex("(?m)^\\s*\\*\\s+").replace(s, "• ")
        s = Regex("(?m)^\\s*(\\d+)\\.\\s+").replace(s, "$1. ")
        s = Regex("\\n{3,}").replace(s, "\n\n")
        s = s.trim()
        if (s.length > NOTES_MAX_CHARS) s = s.take(NOTES_MAX_CHARS).trimEnd() + "…"
        return s
    }
}

/**
 * Pembaruan otomatis (v0.9.9): memeriksa GitHub Releases `gorizont-sec/Novera` dan
 * mengunduh APK-nya. Sumber utama `releases/latest` (JSON) — bila kena rate-limit
 * (HTTP 403) fallback ke `releases.atom` (tanpa rate limit). Unduhan memakai
 * HttpURLConnection (pola yang sama dengan modul Music internet) — TIDAK ada
 * dependensi baru. Semua koneksi HTTPS, sesuai kebijakan manifest (cleartext ditolak).
 * v0.9.10: body release (catatan "apa yang baru") ikut dibaca untuk dialog update.
 */
object AppUpdate {

    const val REPO = "gorizont-sec/Novera"
    private const val API_LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val ATOM_FEED = "https://github.com/$REPO/releases.atom"
    private const val APK_PREFIX = "Novera-v"

    /** URL aset rilis standar untuk [version] (dipakai tombol "Unduh ulang"). */
    fun releaseUrl(version: String): String =
        "https://github.com/$REPO/releases/download/v$version/$APK_PREFIX$version.apk"

    /** File APK unduhan untuk [version], di filesDir/updates (storage internal). */
    fun apkFile(context: Context, version: String): File =
        File(File(context.filesDir, "updates"), "$APK_PREFIX$version.apk")

    /** Hapus APK sisa unduhan sebelumnya — dipanggil sebelum tiap unduhan baru. */
    fun clearOldApks(context: Context) {
        val children = File(context.filesDir, "updates").listFiles() ?: return
        for (f in children) f.delete()
    }

    /** Ambil versi terbaru; null bila jaringan gagal / rate-limit (pemanggil diam saja). */
    fun fetchLatest(): UpdateInfo? {
        val fromApi = tryFetchApi()
        if (fromApi != null) return fromApi
        return tryFetchAtom()
    }

    private fun tryFetchApi(): UpdateInfo? {
        val body = httpGet(API_LATEST)
        if (body.isEmpty()) return null
        return try {
            val root = JSONObject(body)
            val version = root.optString("tag_name").trim().removePrefix("v")
            if (version.isEmpty()) return null
            val notes = root.optString("body").trim()
            var url = ""
            val assets = root.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    if (asset.optString("name").endsWith(".apk")) {
                        url = asset.optString("browser_download_url")
                        break
                    }
                }
            }
            if (url.isEmpty()) {
                url = "https://github.com/$REPO/releases/download/v$version/$APK_PREFIX$version.apk"
            }
            UpdateInfo(version, url, notes)
        } catch (e: Exception) {
            null
        }
    }

    /** Fallback tanpa rate limit: ambil tag pertama (paling baru) dari feed atom rilis.
     *  Feed atom tidak menyediakan body — notes dikosongkan dan dialog menyembunyikan
     *  bagian catatan rilis. */
    private fun tryFetchAtom(): UpdateInfo? {
        val body = httpGet(ATOM_FEED)
        if (body.isEmpty()) return null
        val m = Regex("releases/tag/v?([0-9]+(?:\\.[0-9]+)*)").find(body) ?: return null
        val version = m.groupValues[1]
        return UpdateInfo(
            version,
            "https://github.com/$REPO/releases/download/v$version/$APK_PREFIX$version.apk"
        )
    }

    /** GET teks; "" bila gagal — tidak pernah melempar ke pemanggil. */
    private fun httpGet(url: String): String {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Novera-Updater")
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                ""
            }
        } catch (e: Exception) {
            ""
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Unduh APK dari [url] ke [dest]. HARUS di background thread. [onProgress] dipanggil
     * (bytesRead, totalBytes; total = -1 bila server tidak memberi panjang isi).
     * Melempar IOException / DownloadCancelledException; APK setengah jadi SELALU dihapus
     * agar tidak pernah ada APK korup yang bisa terpasang.
     */
    fun downloadApk(
        url: String,
        dest: File,
        isCancelled: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ) {
        dest.parentFile?.mkdirs()
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = true   // aset release di-redirect ke CDN GitHub
            conn.setRequestProperty("User-Agent", "Novera-Updater")
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val total = conn.contentLengthLong
            val input = conn.inputStream
            val output = FileOutputStream(dest)
            val buf = ByteArray(8192)
            var read = 0L
            var lastStep = -1L
            try {
                while (true) {
                    if (isCancelled()) throw DownloadCancelledException()
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    read += n
                    val step = if (total > 0) read * 100 / total else read / 262144
                    if (step != lastStep) {
                        lastStep = step
                        onProgress(read, total)
                    }
                }
                output.flush()
            } finally {
                try { output.close() } catch (e: Exception) { }
                try { input.close() } catch (e: Exception) { }
            }
            if (isCancelled()) throw DownloadCancelledException()
            onProgress(read, total)
        } catch (e: Exception) {
            dest.delete()   // jangan tinggalkan APK parsial
            throw e
        } finally {
            conn?.disconnect()
        }
    }
}

/**
 * Memasang APK hasil unduhan lewat installer sistem. APK disimpan di filesDir/updates
 * (internal) dan dibagikan lewat FileProvider (exported=false, hanya URI grant).
 * Android 8+ memerlukan izin "Izinkan dari sumber ini": bila belum diberikan,
 * halaman pengaturannya dibuka dan fungsi mengembalikan false — pengguna kembali
 * lalu menekan tombol Pasang lagi.
 */
object ApkInstaller {

    fun canInstall(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return context.packageManager.canRequestPackageInstalls()
    }

    /** true bila installer langsung terbuka; false bila izin diminta dulu / gagal. */
    fun install(context: Context, file: File): Boolean {
        if (!file.exists()) return false
        if (!canInstall(context)) {
            return try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.packageName)
                )
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                false
            } catch (e: Exception) {
                false
            }
        }
        return try {
            val uri = FileProvider.getUriForFile(
                context, context.packageName + ".fileprovider", file
            )
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
}
