package com.novera.app.util

import com.novera.app.data.MusicTrack
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * MusicYt (v0.9.31) — provider "YouTube Music" untuk Repo Sumber Novera.
 *
 * Katalog resmi YouTube Music diakses lewat JARINGAN PIPED PUBLIK (instances
 * komunitas, tanpa API key, HTTPS saja) — pola yang sama dengan NewPipe/LibreTube:
 * - Pencarian: {host}/search?q=...&filter=music_songs (katalog musik, bukan video biasa).
 * - Stream:    {host}/streams/{videoId} → audioStreams (audio-only, tanpa video).
 * - Streaming SAJA: lagu diputar penuh langsung, TIDAK diunduh ke penyimpanan
 *   (unduhan dari YouTube melanggar ToS — isDownloadable() di MusicNet menolak
 *   sumber ini, sejalan dengan Radio Browser).
 *
 * Fungsi murni (parseVideoId/isAudioMime/audioRank/pickAudioStreamUrl/thumbUrl/
 * buildSearchUrl/buildStreamsUrl/sanitize/hostList) tanpa Android → diuji JVM
 * (MusicYtTest). Sengaja TIDAK menyentuh MusicNet.* agar tes JVM tidak memicu init
 * Looper — pola sama dengan MusicRadio.
 *
 * Keandalan: daftar host Piped dicoba berurutan (utama → cadangan); stream yang
 * gagal di-resolve dilewati (jujur, tanpa baris mati). URL stream yang sudah
 * di-resolve di-cache ±10 menit (TTL) supaya replay tidak menunggu lagi.
 */
object MusicYt {

    const val PROV_YT = MusicRepo.SRC_YT
    private const val UA = "Novera/0.9.31 (Android; youtube-music-via-piped)"
    private const val ID_PFX = "net:yt:"
    private const val FOLDER = "net"                    // sama dengan MusicNet.FOLDER_NET
    private const val MAX_ROWS = 12
    private const val RESOLVE_MAX = 10                  // stream di-resolve eager utk 10 teratas
    private const val RESOLVE_TIMEOUT_S = 8L
    private const val STREAM_TTL_MS = 10 * 60 * 1000L   // URL proxy bisa kedaluwarsa → segarkan

    // ---------- fungsi murni (diuji JVM) ----------

    /** Host Piped publik utama + cadangan (semua HTTPS, tanpa API key). */
    fun hostList(): List<String> = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://api.piped.private.coffee",
        "https://pipedapi.reallyaweso.me",
        "https://pipedapi.drgns.space"
    )

    /** URL pencarian katalog musik (murni agar mudah diuji). */
    fun buildSearchUrl(host: String, term: String): String =
        host + "/search?q=" + URLEncoder.encode(term.trim(), "UTF-8") + "&filter=music_songs"

    /** URL detail stream (murni agar mudah diuji). */
    fun buildStreamsUrl(host: String, videoId: String): String = host + "/streams/" + videoId

    /** Ambil videoId dari item Piped ("/watch?v=dQw4…" atau URL penuh). */
    fun parseVideoId(url: String): String? {
        val i = url.indexOf("v=")
        if (i < 0) return null
        val rest = url.substring(i + 2)
        val end = rest.indexOfFirst { it == '&' || it == '#' }
        val id = if (end >= 0) rest.substring(0, end) else rest
        return id.takeIf { it.length == 11 && it.all { c -> c.isLetterOrDigit() || c == '_' || c == '-' } }
    }

    /** Thumbnail kanonik stabil (bukan proxy yang bisa berubah) — HTTPS. */
    fun thumbUrl(videoId: String): String = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"

    /** MIME audio yang bisa diputar Android MediaPlayer. */
    fun isAudioMime(mime: String): Boolean {
        val m = mime.trim().lowercase()
        return m.startsWith("audio/mp4") || m.startsWith("audio/webm") ||
            m.startsWith("audio/aac") || m.startsWith("audio/mpeg")
    }

    /**
     * Peringkat kualitas stream audio (makin kecil makin baik):
     * - AAC/mp4 lebih dulu (kompatibilitas MediaPlayer terbaik di semua API 24+),
     * - lalu WebM/Opus, bitrate menengah 96-160 kbps lebih dulu dari ekstrem
     *   (hemat kuota; kualitas tidak beda jauh untuk musik).
     */
    fun audioRank(mime: String, bitrate: Int): Int {
        val mp4 = mime.trim().lowercase().startsWith("audio/mp4") ||
            mime.trim().lowercase().startsWith("audio/aac")
        val base = if (mp4) 0 else 10
        // bitrate dari Piped dalam bits-per-second (contoh 128000, 320000) → jadikan kbps
        val b = if (bitrate > 0) bitrate / 1000 else 0
        val penalty = when {
            b <= 0 -> 6          // tak tahu bitrate → taruh paling belakang per tipe
            b in 96..192 -> 0    // pilihan manis
            b in 64..255 -> 2
            else -> 4            // > 256 kbps (bisa juga 0 dari server)
        }
        return base + penalty
    }

    /** Pilih URL audio terbaik dari array "audioStreams" Piped (HTTPS saja). */
    fun pickAudioStreamUrl(streams: JSONArray): String? {
        var bestUrl: String? = null
        var bestRank = Int.MAX_VALUE
        for (i in 0 until streams.length()) {
            val o = streams.optJSONObject(i) ?: continue
            val mime = o.optString("mimeType", "")
            val url = o.optString("url", "")
            if (!isAudioMime(mime) || !url.startsWith("https://")) continue
            val r = audioRank(mime, o.optInt("bitrate", 0))
            if (r < bestRank) { bestRank = r; bestUrl = url }
        }
        return bestUrl
    }

    /** Judul bersih untuk nama berkas/urutan. */
    fun sanitize(raw: String): String {
        val s = raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ").trim().trim('.')
        return if (s.length > 80) s.substring(0, 80).trim() else s
    }

    // ---------- cache stream (proses, TTL) ----------

    private val streamCache = HashMap<String, Pair<Long, String>>()  // videoId → (waktu, url)

    /** URL stream cached bila masih segar (TTL); null = perlu resolve ulang. */
    fun cachedStream(videoId: String, nowMs: Long): String? {
        val hit = synchronized(streamCache) { streamCache[videoId] } ?: return null
        return if (nowMs - hit.first < STREAM_TTL_MS) hit.second
        else { synchronized(streamCache) { streamCache.remove(videoId) }; null }
    }

    private fun rememberStream(videoId: String, url: String) {
        synchronized(streamCache) { streamCache[videoId] = System.currentTimeMillis() to url }
    }

    /** Simpan pasangan (videoId, url) dengan waktu TERSPEKIFIKASI — hanya untuk tes JVM
     *  TTL cache; produksi selalu memakai overload di atas. */
    internal fun rememberStreamAt(videoId: String, url: String, nowMs: Long) {
        synchronized(streamCache) { streamCache[videoId] = nowMs to url }
    }

    // ---------- jaringan ----------

    private fun httpGetJson(urlStr: String): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            if (!url.protocol.equals("https", ignoreCase = true)) return null
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 12000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code !in 200..299) return null
            val sb = StringBuilder()
            conn.inputStream.bufferedReader().use { r ->
                val buf = CharArray(8192)
                while (true) {
                    val n = r.read(buf)
                    if (n <= 0) break
                    sb.append(buf, 0, n)
                    if (sb.length > 2 * 1024 * 1024) return null  // batas respons (audit)
                }
            }
            JSONObject(sb.toString())
        } catch (e: Exception) { null }
        finally { conn?.disconnect() }
    }

    /**
     * Resolve URL audio untuk SATU video. Host dicoba berurutan; null = gagal semua.
     * Boleh dipanggil dari thread MusicNet (JANGAN thread utama).
     */
    fun streamSync(videoId: String): String? {
        if (videoId.isBlank()) return null
        cachedStream(videoId, System.currentTimeMillis())?.let { return it }
        for (host in hostList()) {
            val j = httpGetJson(buildStreamsUrl(host, videoId)) ?: continue
            val url = pickAudioStreamUrl(j.optJSONArray("audioStreams") ?: JSONArray()) ?: continue
            rememberStream(videoId, url)
            return url
        }
        return null
    }

    /**
     * Pencarian sinkron untuk thread MusicNet.search (jangan di thread utama).
     * 10 lagu teratas stream-nya DI-RESOLVE eager (paralel, pola sama dengan Audius)
     * supaya antrean/media session langsung berisi URL yang bisa diputar; yang gagal
     * dilewati (tanpa baris mati).
     */
    fun searchSync(term: String): List<MusicTrack> {
        val t = term.trim()
        if (t.isEmpty()) return emptyList()
        var items: JSONArray? = null
        for (host in hostList()) {
            val j = httpGetJson(buildSearchUrl(host, t)) ?: continue
            val arr = j.optJSONArray("items") ?: continue
            if (arr.length() > 0) { items = arr; break }
        }
        items ?: return emptyList()

        // Kumpulkan lagu valid (music_songs punya uploaderName + duration)
        data class Song(val id: String, val title: String, val uploader: String, val dur: Int)
        val songs = ArrayList<Song>()
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            if (o.optString("type", "stream") == "channel" ||
                o.optString("type", "stream") == "playlist") continue
            val vid = parseVideoId(o.optString("url", "")) ?: continue
            val title = o.optString("title", "").trim()
            if (title.isEmpty()) continue
            songs.add(Song(vid, title,
                o.optString("uploaderName", "").ifBlank { "YouTube Music" },
                o.optInt("duration", -1)))
            if (songs.size >= MAX_ROWS) break
        }
        if (songs.isEmpty()) return emptyList()

        // Resolve eager paralel untuk teratas (stream URL final siap sebelum diputar)
        val resolveCount = minOf(RESOLVE_MAX, songs.size)
        val resolved = arrayOfNulls<String>(resolveCount)
        val latch = java.util.concurrent.CountDownLatch(resolveCount)
        for (i in 0 until resolveCount) {
            Thread {
                resolved[i] = try { streamSync(songs[i].id) } catch (x: Exception) { null }
                latch.countDown()
            }.start()
        }
        latch.await(RESOLVE_TIMEOUT_S, java.util.concurrent.TimeUnit.SECONDS)

        val out = ArrayList<MusicTrack>()
        for (i in songs.indices) {
            val s = songs[i]
            val url = if (i < resolveCount) resolved[i] ?: continue else continue
            out.add(MusicTrack(
                id = ID_PFX + s.id,
                title = s.title,
                artistId = "na:yt", albumId = null, folderId = FOLDER,
                durationSec = if (s.dur > 0) s.dur else 1,
                tag = "Internet", addedOrder = 0, path = null,
                streamUrl = url,
                netArtUrl = thumbUrl(s.id),
                netArtist = s.uploader,
                netAlbum = null,
                netProvider = PROV_YT, netFull = true, netOriginId = s.id
            ))
        }
        return out
    }
}
