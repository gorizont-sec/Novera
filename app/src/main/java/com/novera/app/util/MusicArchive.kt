package com.novera.app.util

import android.content.Context
import android.os.Environment
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

import com.novera.app.R

/**
 * MusicArchive (v0.9.11) — provider "Internet Archive" untuk Repo Sumber Novera.
 *
 * Menyediakan LAGU PENUH yang legal & gratis dari archive.org (live music archive,
 * netlabel, koleksi publik) — tanpa API key, HTTPS saja:
 * - Pencarian: advancedsearch.php (mediatype:audio) → kandidat identifier.
 * - Metadata : /metadata/<id> → daftar berkas audio + format + durasi.
 * - Berkas dipilih per TINGKAT KUALITAS (tier) yang pengguna pilih di sheet unduhan:
 *   flac_hires (24-bit) → flac_lossless → mp3 (VBR/any) → ogg (jalan terakhir).
 *   Tier yang diminta tidak ada → JUJUR di pesan hasil: kualitas mana yang benar-benar
 *   tersimpan, bukan diam-diam mengganti.
 * - Unduhan memakai jalur yang sama dengan MusicNet (MusicDownloads.saveStream) →
 *   berkas masuk Music/Novera + terdaftar ke perpustakaan lewat MusicLibraryIndex,
 *   ditambah sidecar sampul (thumbnail item) di Pictures/Novera.
 * - v0.9.27: searchProviderSync() — kini juga bisa DICARI langsung dari Musik Internet
 *   (MusicNet.search), bukan hanya lewat pencocokan saat unduh.
 *
 * Fungsi murni (buildQuery/parseLength/normalizeFormat/pickFile/encodePathSegment/
 * sanitize) tanpa Android → diuji JVM (MusicArchiveTest).
 */
object MusicArchive {

    const val PROV_IA = "Internet Archive"
    private const val SEARCH_URL = "https://archive.org/advancedsearch.php"
    private const val METADATA_URL = "https://archive.org/metadata/"
    private const val DOWNLOAD_URL = "https://archive.org/download/"
    private const val ART_URL = "https://archive.org/services/img/"
    private const val UA = "Novera/0.9.11 (Android; archive.org downloader)"

    // lazy: fungsi murni (buildQuery/pickFile/…) bisa diuji JVM tanpa menyentuh Looper
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val exec = Executors.newSingleThreadExecutor()

    /** Satu berkas audio di dalam item archive.org. */
    data class IaFile(val name: String, val format: String, val lengthSec: Int?)

    /** Item (identifier) + berkas audionya, siap dipilih per tier kualitas. */
    data class IaItem(
        val identifier: String,
        val title: String,
        val creator: String,
        val artUrl: String,
        val files: List<IaFile>
    ) {
        val bestDurationSec: Int? get() = files.mapNotNull { it.lengthSec }.firstOrNull()
    }

    // ---------- fungsi murni (diuji JVM) ----------

    /** Query advancedsearch untuk judul (+ artis opsional), dibatasi mediatype:audio. */
    fun buildQuery(title: String, artist: String?): String {
        val t = title.trim().replace("\"", "")
        val a = artist?.trim()?.replace("\"", "") ?: ""
        val sb = StringBuilder("title:(\"").append(t).append("\")")
        if (a.isNotEmpty()) sb.append(" AND creator:(\"").append(a).append("\")")
        sb.append(" AND mediatype:audio")
        return sb.toString()
    }

    /** Durasi IA punya dua bentuk: "213.49" (detik) atau "3:33"/"1:02:03" (jam:menit:detik). */
    fun parseLength(raw: String?): Int? {
        val s = raw?.trim() ?: return null
        if (s.isEmpty()) return null
        return try {
            if (s.contains(":")) {
                val parts = s.split(":").map { it.trim().toIntOrNull() ?: 0 }
                var sec = 0
                for (p in parts) sec = sec * 60 + p
                sec
            } else {
                s.toDouble().toInt()
            }
        } catch (e: Exception) { null }
    }

    /** Format berkas → tier kanonik: flac_hires / flac_lossless / mp3 / ogg / null (bukan audio). */
    fun normalizeFormat(format: String, name: String): String? {
        val f = format.lowercase()
        val n = name.lowercase()
        val isFlac = f.contains("flac") || n.endsWith(".flac")
        val isMp3 = f.contains("mp3") || n.endsWith(".mp3")
        val isOgg = f.contains("ogg") || n.endsWith(".ogg") || n.endsWith(".oga")
        return when {
            isFlac && (f.contains("24") || f.contains("hi-res") || f.contains("hires")) -> "flac_hires"
            isFlac -> "flac_lossless"
            isMp3 -> "mp3"
            isOgg -> "ogg"
            else -> null
        }
    }

    /** Pilih berkas sesuai tier + rantai fallback yang JUJUR (turun/naik kualitas terdekat). */
    fun pickFile(files: List<IaFile>, tier: String): IaFile? {
        val audio = files.filter { normalizeFormat(it.format, it.name) != null }
        if (audio.isEmpty()) return null
        fun of(t: String) = audio.firstOrNull { normalizeFormat(it.format, it.name) == t }
        val chain = when (tier) {
            "flac_hires" -> listOf("flac_hires", "flac_lossless", "mp3", "ogg")
            "flac_lossless" -> listOf("flac_lossless", "flac_hires", "mp3", "ogg")
            else -> listOf("mp3", "flac_lossless", "flac_hires", "ogg")
        }
        for (t in chain) of(t)?.let { return it }
        return audio.first()
    }

    /** Label manusiawi untuk tier yang benar-benar diperoleh (dipakai di pesan hasil). */
    fun formatLabel(format: String): String = when (normalizeFormat(format, "")) {
        "flac_hires" -> "FLAC Hi-Res 24-bit"
        "flac_lossless" -> "FLAC Lossless"
        "mp3" -> "MP3"
        "ogg" -> "Ogg Vorbis"
        else -> format.ifBlank { "audio" }
    }

    /** Encode satu segmen path URL (URLEncoder mengubah spasi jadi '+' → harus %20). */
    fun encodePathSegment(seg: String): String =
        URLEncoder.encode(seg, "UTF-8").replace("+", "%20")

    /** URL unduh langsung untuk berkas di dalam item. */
    fun fileUrl(identifier: String, name: String): String =
        DOWNLOAD_URL + encodePathSegment(identifier) + "/" + encodePathSegment(name)

    /** Nama berkas hasil unduhan (pola MusicNet: "Artis - Judul", tanpa karakter liar). */
    fun sanitize(raw: String): String {
        val s = raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ").trim().trim('.')
        return if (s.length > 80) s.substring(0, 80).trim() else s
    }

    /** Saring kandidat: durasi item dekat dengan durasi lagu sumber (bila keduanya tahu). */
    fun durationClose(expectedSec: Int, itemSec: Int?): Boolean {
        if (expectedSec < 90 || itemSec == null || itemSec <= 0) return true  // durasi sumber sering preview 30 dtk → jangan paksa
        val lo = expectedSec * 0.65
        val hi = expectedSec * 1.45
        return itemSec >= lo && itemSec <= hi
    }

    // ---------- jaringan ----------

    /** JSON IA bisa mengirim string ATAU array untuk title/creator — ambil string pertama. */
    private fun stringOrFirst(o: JSONObject, key: String): String {
        val v = o.opt(key) ?: return ""
        if (v is String) return v
        if (v is JSONArray) {
            if (v.length() > 0) return v.optString(0, "")
            return ""
        }
        return v.toString()
    }

    private fun httpGetJson(urlStr: String): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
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

    private fun parseItemFiles(identifier: String, json: JSONObject): IaItem? {
        val filesJson = json.optJSONArray("files") ?: return null
        val files = ArrayList<IaFile>()
        for (i in 0 until filesJson.length()) {
            val f = filesJson.optJSONObject(i) ?: continue
            val name = f.optString("name", "")
            val format = f.optString("format", "")
            if (name.isBlank()) continue
            if (normalizeFormat(format, name) == null) continue  // bukan audio (jpg/xml/der dll)
            files.add(IaFile(name, format, parseLength(f.optString("length", ""))))
        }
        if (files.isEmpty()) return null
        val meta = json.optJSONObject("metadata") ?: JSONObject()
        val title = stringOrFirst(meta, "title").ifBlank { identifier }
        val creator = stringOrFirst(meta, "creator")
        return IaItem(identifier, title, creator, ART_URL + identifier, files)
    }

    /** Cari lagu di archive.org: kembalikan item terbaik (durasi dekat, paling relevan). */
    fun searchTrack(title: String, artist: String?, expectedSec: Int, cb: (IaItem?) -> Unit) {
        val t = title.trim()
        if (t.isEmpty()) { main.post { cb(null) }; return }
        exec.execute {
            val q = buildQuery(t, artist)
            val url = SEARCH_URL + "?q=" + encodePathSegment(q) +
                "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator" +
                "&sort%5B%5D=downloads+desc&rows=6&page=1&output=json"
            var found: IaItem? = null
            val res = httpGetJson(url)
            if (res != null) {
                val docs = res.optJSONObject("response")?.optJSONArray("docs")
                if (docs != null) {
                    for (i in 0 until minOf(docs.length(), 6)) {
                        val doc = docs.optJSONObject(i) ?: continue
                        val id = doc.optString("identifier", "")
                        if (id.isBlank()) continue
                        val meta = httpGetJson(METADATA_URL + encodePathSegment(id))
                            ?: continue
                        val item = parseItemFiles(id, meta)
                        if (item != null && durationClose(expectedSec, item.bestDurationSec)) {
                            found = item
                            break
                        }
                    }
                }
            }
            main.post { cb(found) }
        }
    }

    /**
     * Unduh lagu dari Internet Archive sesuai tier kualitas.
     * cb(ok, pesan) di thread utama — pesan menyebut kualitas yang benar-benar tersimpan.
     */
    fun download(ctx: Context, title: String, artist: String?, expectedSec: Int, tier: String,
                 cb: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        // M4: API 24-28 wajib izin tulis runtime (aturan sama dengan MusicNet.download).
        if (android.os.Build.VERSION.SDK_INT in 24..28 && !MusicDownloads.hasWriteAccess(app)) {
            cb(false, app.getString(R.string.music_net_need_write))
            return
        }
        exec.execute {
            var result: Pair<Boolean, String>? = null
            try {
                val item = searchTrackSync(title, artist, expectedSec)
                if (item == null) {
                    result = false to app.getString(R.string.music_ia_not_found)
                } else {
                    val file = pickFile(item.files, tier)
                    if (file == null) {
                        result = false to app.getString(R.string.music_ia_not_found)
                    } else {
                        val achieved = formatLabel(file.format)
                        val wanted = when (tier) {
                            "flac_hires" -> "FLAC Hi-Res"
                            "flac_lossless" -> "FLAC Lossless"
                            else -> "MP3"
                        }
                        val ext = when (normalizeFormat(file.format, file.name)) {
                            "flac_hires", "flac_lossless" -> ".flac"
                            "ogg" -> ".ogg"
                            else -> ".mp3"
                        }
                        val fileName = sanitize((artist ?: item.creator.ifBlank { "Archive" }) +
                            " - " + title) + ext
                        val mime = if (ext == ".flac") "audio/flac"
                            else if (ext == ".ogg") "audio/ogg" else "audio/mpeg"
                        val relPath = Environment.DIRECTORY_MUSIC + "/Novera"
                        val mediaMeta = mapOf(
                            android.provider.MediaStore.Audio.Media.TITLE to title,
                            android.provider.MediaStore.Audio.Media.ARTIST to
                                (artist ?: item.creator.ifBlank { "Archive" }),
                            android.provider.MediaStore.Audio.Media.ALBUM to
                                item.title.ifBlank { "Novera" }
                        )
                        val saved = MusicDownloads.saveStream(
                            app = app, url = fileUrl(item.identifier, file.name),
                            displayName = fileName, mime = mime, relativeDir = relPath,
                            meta = mediaMeta
                        )
                        if (saved == null) {
                            result = false to app.getString(R.string.music_ia_failed)
                        } else {
                            MusicLibraryIndex.addDownloaded(
                                uri = saved.uri, title = title,
                                artistName = artist ?: item.creator.ifBlank { "Archive" },
                                albumName = item.title.ifBlank { null },
                                durationSec = file.lengthSec ?: expectedSec,
                                folderLabel = "Novera"
                            )
                            saveCoverSidecar(app, item.artUrl, fileName.removeSuffix(ext))
                            result = true to if (achieved.startsWith(wanted)) {
                                app.getString(R.string.music_ia_done, fileName, achieved)
                            } else {
                                app.getString(R.string.music_ia_done_fallback, fileName, achieved, wanted)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                result = false to app.getString(R.string.music_ia_failed)
            }
            main.post { cb(result!!.first, result!!.second) }
        }
    }

    /** Pencarian sinkron untuk dipakai di dalam executor download (jangan di thread utama). */
    private fun searchTrackSync(title: String, artist: String?, expectedSec: Int): IaItem? {
        val q = buildQuery(title, artist)
        val url = SEARCH_URL + "?q=" + encodePathSegment(q) +
            "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator" +
            "&sort%5B%5D=downloads+desc&rows=6&page=1&output=json"
        val res = httpGetJson(url) ?: return null
        val docs = res.optJSONObject("response")?.optJSONArray("docs") ?: return null
        for (i in 0 until minOf(docs.length(), 6)) {
            val doc = docs.optJSONObject(i) ?: continue
            val id = doc.optString("identifier", "")
            if (id.isBlank()) continue
            val meta = httpGetJson(METADATA_URL + encodePathSegment(id)) ?: continue
            val item = parseItemFiles(id, meta)
            if (item != null && durationClose(expectedSec, item.bestDurationSec)) return item
        }
        return null
    }

    /**
     * v0.9.27: pencarian bebas untuk PEMILIH SUMBER (MusicNet.search) — kembalikan
     * sampai `max` item audio teratas untuk sebuah kata kunci. Sinkron; panggil dari
     * thread latar (bukan thread utama). Metadata item diambil berurutan (maks 3)
     * supaya tetap cepat.
     */
    fun searchProviderSync(term: String, max: Int = 3): List<IaItem> {
        val t = term.trim()
        if (t.isEmpty()) return emptyList()
        val q = "title:(\"" + t.replace("\"", "") + "\") AND mediatype:audio"
        val url = SEARCH_URL + "?q=" + encodePathSegment(q) +
            "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator" +
            "&sort%5B%5D=downloads+desc&rows=10&page=1&output=json"
        val res = httpGetJson(url) ?: return emptyList()
        val docs = res.optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
        val out = ArrayList<IaItem>()
        for (i in 0 until minOf(docs.length(), max)) {
            val doc = docs.optJSONObject(i) ?: continue
            val id = doc.optString("identifier", "")
            if (id.isBlank()) continue
            val meta = httpGetJson(METADATA_URL + encodePathSegment(id)) ?: continue
            parseItemFiles(id, meta)?.let { out.add(it) }
        }
        return out
    }

    /** Sidecar sampul di Pictures/Novera (thumbnail item) — gagal diam saja (best effort). */
    private fun saveCoverSidecar(app: Context, artUrl: String, baseName: String) {
        try {
            val conn = (URL(artUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000; readTimeout = 10000
                setRequestProperty("User-Agent", UA)
            }
            val bm = conn.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
            conn.disconnect()
            if (bm != null) {
                val bos = java.io.ByteArrayOutputStream()
                bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, bos)
                saveImageSidecar(app, bos.toByteArray(), baseName + ".jpg")
            }
        } catch (e: Exception) { /* sampul best effort */ }
    }

    /**
     * Sidecar gambar ke Pictures/Novera — TIDAK lewat MusicDownloads (AndroidSink
     * memasukkan ke koleksi Audio, gambar di sana ditolak MediaStore). Insert langsung:
     * MediaStore.Images IS_PENDING di API 29+, file + MediaScanner di API 24-28.
     */
    private fun saveImageSidecar(app: Context, bytes: ByteArray, displayName: String) {
        val relPath = Environment.DIRECTORY_PICTURES + "/Novera"
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = app.contentResolver.insert(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
            try {
                app.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                app.contentResolver.update(uri, android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                }, null, null)
            } catch (e: Exception) {
                runCatching { app.contentResolver.delete(uri, null, null) }
            }
        } else {
            if (!MusicDownloads.hasWriteAccess(app)) return
            val dir = java.io.File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Novera")
            if (!dir.exists() && !dir.mkdirs()) return
            val f = java.io.File(dir, displayName)
            try {
                java.io.FileOutputStream(f).use { it.write(bytes) }
                android.media.MediaScannerConnection.scanFile(app, arrayOf(f.absolutePath),
                    arrayOf("image/jpeg"), null)
            } catch (e: Exception) { runCatching { f.delete() } }
        }
    }
}
