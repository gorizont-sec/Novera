package com.novera.app.util

import android.content.Context
import android.os.Environment
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

import com.novera.app.R

/**
 * MusicCommons (v0.9.27) — provider "Wikimedia Commons" untuk Repo Sumber Novera.
 *
 * LAGU PENUH yang legal & gratis dari commons.wikimedia.org (domain publik &
 * Creative Commons) — tanpa API key, HTTPS saja:
 * - Pencarian: action=query + generator=search (gsrnamespace=6, filetype:audio).
 * - Setiap berkas: imageinfo (url, size, mime, duration) + extmetadata
 *   (Artist, LicenseShortName) untuk baris yang jujur ("siapa pemilik & lisensinya").
 * - Format yang ditawarkan dibatasi yang benar-benar bisa diputar Android:
 *   ogg/oga/opus/flac/wav/mp3/m4a/aac/webm — MIDI/modul (xm/mod) DISARING.
 * - Ukuran dibatasi 150 MB supaya daftar hanya berisi lagu, bukan rekaman jam panjang.
 * - Unduhan memakai jalur yang sama dengan MusicArchive (MusicDownloads.saveStream) →
 *   berkas masuk Music/Novera + terdaftar ke perpustakaan lewat MusicLibraryIndex.
 *   Format TIDAK diubah: berkas tersimpan apa adanya (ogg tetap ogg, flac tetap flac).
 *
 * Fungsi murni (audioFormat/fileExt/mimeTypeFor/cleanTitle/stripHtml/sanitize/
 * durationClose/tooBig/buildSearchUrl) tanpa Android → diuji JVM (MusicCommonsTest).
 * Sengaja TIDAK menyentuh MusicNet.* agar tes JVM tidak memicu init Looper.
 */
object MusicCommons {

    const val PROV_COM = "Wikimedia Commons"
    private const val UA = "Novera/0.9.27 (Android; Wikimedia Commons audio client)"
    private const val API = "https://commons.wikimedia.org/w/api.php"
    private const val ID_PFX = "net:wc:"
    private const val FOLDER = "net"                    // sama dengan MusicNet.FOLDER_NET
    private const val MAX_FILE_BYTES = 150L * 1024 * 1024
    private const val MAX_ROWS = 15

    // ---------- fungsi murni (diuji JVM) ----------

    /** Ekstensi kecil dari URL berkas (buang query) — "a/b.oga?utm=1" → "oga". */
    fun fileExt(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val name = path.substringAfterLast('/')
        val ext = name.substringAfterLast('.', "")
        return ext.lowercase()
    }

    /** Mime/ekstensi berkas → kanonik yang bisa diputar Android; null = DISARING. */
    fun audioFormat(mime: String, url: String): String? {
        val e = fileExt(url)
        val m = mime.lowercase()
        return when {
            e == "ogg" || e == "oga" || m.contains("ogg") -> "ogg"
            e == "opus" || m.contains("opus") -> "opus"
            e == "flac" || m.contains("flac") -> "flac"
            e == "wav" || m.contains("wav") -> "wav"
            e == "mp3" || e == "mpga" || m.contains("mpeg") -> "mp3"
            e == "m4a" || e == "aac" || e == "m4b" || m.contains("mp4") || m.contains("aac") -> "m4a"
            e == "webm" || m.contains("webm") -> "webm"
            // midi, xm/mod/it/s3m, speex, pdf, txt dsb → tidak disetujui
            else -> null
        }
    }

    /** label format → mime MediaStore. */
    fun mimeTypeFor(fmt: String): String = when (fmt) {
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "webm" -> "audio/webm"
        else -> "audio/ogg"  // ogg & opus (opus di dalam container ogg)
    }

    /** Ekstensi simpan untuk format kanonik (oga disimpan sebagai ogg). */
    fun extFor(fmt: String): String = when (fmt) {
        "ogg", "oga", "opus" -> ".ogg"
        "flac" -> ".flac"
        "wav" -> ".wav"
        "mp3" -> ".mp3"
        "m4a" -> ".m4a"
        else -> ".webm"
    }

    /** Judul halaman Commons "File:Blue Danube (x).ogg" → "Blue Danube (x)". */
    fun cleanTitle(pageTitle: String): String {
        var s = pageTitle.trim()
        if (s.startsWith("File:")) s = s.substring(5)
        val i = s.lastIndexOf('.')
        if (i > 0) s = s.substring(0, i)
        return s.trim().ifBlank { "Tanpa judul" }
    }

    /** HTML kecil (Artist extmetadata) → teks polos; entity umum ikut diurai. */
    fun stripHtml(html: String): String {
        var s = html.replace(Regex("<[^>]*>"), " ")
        s = s.replace("&amp;", "&").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&nbsp;", " ")
        return s.replace(Regex("\\s+"), " ").trim()
    }

    /** Nama berkas hasil unduhan (pola MusicNet/MusicArchive: "Artis - Judul"). */
    fun sanitize(raw: String): String {
        val s = raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ").trim().trim('.')
        return if (s.length > 80) s.substring(0, 80).trim() else s
    }

    /** Saring berkas terlalu besar (rekaman jam panjang bukan "lagu"). */
    fun tooBig(sizeBytes: Long): Boolean = sizeBytes <= 0 || sizeBytes > MAX_FILE_BYTES

    /** Durasi berkas dekat dengan lagu sumber (bila keduanya diketahui) — pola MusicArchive. */
    fun durationClose(expectedSec: Int, fileSec: Int): Boolean {
        if (expectedSec < 90 || fileSec <= 0) return true
        val lo = expectedSec * 0.65
        val hi = expectedSec * 1.45
        return fileSec >= lo && fileSec <= hi
    }

    /** URL API pencarian (dipakai searchSync; murni agar mudah diuji). */
    fun buildSearchUrl(term: String, limit: Int): String {
        val q = "filetype:audio " + term.trim().replace("\"", "")
        return API + "?action=query&format=json&generator=search" +
            "&gsrsearch=" + URLEncoder.encode(q, "UTF-8") +
            "&gsrnamespace=6&gsrlimit=" + limit +
            "&prop=imageinfo&iiprop=url%7Csize%7Cmime%7Cextmetadata" +
            "&iiextmetadatafilter=Artist%7CLicenseShortName"
    }

    // ---------- jaringan ----------

    private fun httpGetJson(urlStr: String): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            if (!url.protocol.equals("https", ignoreCase = true)) return null
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("User-Agent", UA)
            }
            val code = conn.responseCode
            if (code !in 200..299) return null
            val sb = StringBuilder()
            conn.inputStream.bufferedReader().use { r ->
                var line = r.readLine()
                while (line != null) { sb.append(line); line = r.readLine() }
            }
            JSONObject(sb.toString())
        } catch (e: Exception) { null }
        finally { conn?.disconnect() }
    }

    /**
     * Pencarian sinkron untuk thread MusicNet.search (jangan di thread utama).
     * Hanya berkas HTTPS yang bisa diputar yang dikembalikan — URL http DIBUANG
     * (jaringan Novera melarang cleartext).
     */
    fun searchSync(term: String): List<com.novera.app.data.MusicTrack> {
        val t = term.trim()
        if (t.isEmpty()) return emptyList()
        val raw = httpGetJson(buildSearchUrl(t, 20)) ?: return emptyList()
        val pages = raw.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        data class Row(val index: Int, val id: String, val title: String, val url: String,
                       val fmt: String, val size: Long, val sec: Int, val artist: String,
                       val license: String)
        val rows = ArrayList<Row>()
        for (key in pages.keys()) {
            val p = pages.optJSONObject(key) ?: continue
            val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
            val url = info.optString("url", "")
            val mime = info.optString("mime", "")
            val fmt = audioFormat(mime, url) ?: continue
            if (!url.startsWith("https://")) continue  // jujur: cleartext tidak diputar
            val size = info.optLong("size", 0)
            if (tooBig(size)) continue
            val sec = info.optDouble("duration", 0.0).toInt().coerceAtLeast(0)
            val meta = info.optJSONObject("extmetadata") ?: JSONObject()
            val artist = stripHtml(meta.optJSONObject("Artist")?.optString("value", "") ?: "")
            val license = stripHtml(meta.optJSONObject("LicenseShortName")?.optString("value", "") ?: "")
            rows.add(Row(p.optInt("index", 0), p.optString("pageid", "0"),
                cleanTitle(p.optString("title", "")), url, fmt, size, sec,
                artist.ifBlank { "Wikimedia Commons" }, license))
        }
        rows.sortBy { it.index }
        return rows.take(MAX_ROWS).map { r ->
            com.novera.app.data.MusicTrack(
                id = ID_PFX + r.id,
                title = r.title,
                artistId = "na:wc", albumId = null, folderId = FOLDER,
                durationSec = if (r.sec > 0) r.sec else 1,
                tag = "Internet", addedOrder = 0, path = null,
                streamUrl = r.url,
                netArtUrl = null,
                netArtist = r.artist,
                netAlbum = r.license.ifBlank { "Commons" },
                netProvider = PROV_COM, netFull = true
            )
        }
    }

    // lazy: fungsi murni bisa diuji JVM tanpa menyentuh Looper
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val exec = java.util.concurrent.Executors.newSingleThreadExecutor()

    /**
     * Unduh lagu dari Wikimedia Commons (tier diabaikan — berkas disimpan apa adanya).
     * - Lagu berasal dari Commons → URL berkasnya sendiri (persis yang diputar).
     * - Lagu sumber lain (Apple/Deezer dll) → dicari di Commons berdasar judul.
     * cb(ok, pesan) di thread utama; pesan menyebut format yang benar-benar tersimpan.
     */
    fun download(ctx: Context, t: com.novera.app.data.MusicTrack, tier: String,
                 cb: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        // M4: API 24-28 wajib izin tulis runtime (aturan sama dengan MusicArchive.download).
        if (android.os.Build.VERSION.SDK_INT in 24..28 && !MusicDownloads.hasWriteAccess(app)) {
            cb(false, app.getString(R.string.music_net_need_write))
            return
        }
        exec.execute {
            var result: Pair<Boolean, String>? = null
            try {
                var url = t.streamUrl?.takeIf { it.startsWith("https://") }
                var title = t.title
                var artist = t.netArtist ?: "Commons"
                if (t.netProvider != PROV_COM || url == null) {
                    val found = searchSync(t.title).firstOrNull { c ->
                        durationClose(t.durationSec, c.durationSec) }
                    if (found == null) {
                        result = false to app.getString(R.string.music_commons_not_found)
                    } else {
                        url = found.streamUrl
                        title = found.title
                        artist = found.netArtist ?: artist
                    }
                }
                if (result == null && url != null) {
                    val fmt = audioFormat("", url) ?: "ogg"
                    val ext = extFor(fmt)
                    val mime = mimeTypeFor(fmt)
                    val fileName = sanitize(artist + " - " + title) + ext
                    val relPath = Environment.DIRECTORY_MUSIC + "/Novera"
                    val mediaMeta = mapOf(
                        android.provider.MediaStore.Audio.Media.TITLE to title,
                        android.provider.MediaStore.Audio.Media.ARTIST to artist,
                        android.provider.MediaStore.Audio.Media.ALBUM to
                            (t.netAlbum?.takeIf { it.isNotBlank() } ?: "Commons")
                    )
                    val saved = MusicDownloads.saveStream(
                        app = app, url = url, displayName = fileName, mime = mime,
                        relativeDir = relPath, meta = mediaMeta)
                    if (saved == null) {
                        result = false to app.getString(R.string.music_commons_failed)
                    } else {
                        MusicLibraryIndex.addDownloaded(
                            uri = saved.uri, title = title, artistName = artist,
                            albumName = t.netAlbum?.takeIf { it.isNotBlank() },
                            durationSec = t.durationSec, folderLabel = "Novera")
                        val fmtLabel = fmt.uppercase()
                        result = true to app.getString(R.string.music_commons_done,
                            fileName, fmtLabel)
                    }
                }
            } catch (e: Exception) {
                result = false to app.getString(R.string.music_commons_failed)
            }
            val r = result ?: (false to app.getString(R.string.music_commons_failed))
            main.post { cb(r.first, r.second) }
        }
    }
}
