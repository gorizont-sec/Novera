package com.novera.app.util

import java.net.URLEncoder
import org.json.JSONObject

/**
 * MusicRadio (v0.9.27) — provider "Radio Browser" untuk Repo Sumber Novera.
 *
 * RIBUAN stasiun radio dunia, siaran LANGSUNG — tanpa API key, HTTPS saja:
 * - Pencarian: /json/stations/search (hidebroken, is_https=true, order=votes).
 *   Hanya stream HTTPS yang dikembalikan — jaringan Novera melarang cleartext.
 * - Codec yang disetujui: MP3, AAC/AACP, OGG, FLAC — sisanya (sic! dll) disaring.
 * - Lagu radio punya sifat khusus: durationSec = 0 (langsung, tidak ada durasi),
 *   netFull = true (tidak ada pemotongan preview) — pemutar Novera sudah aman untuk
 *   live stream (prepareAsync + progres memakai pengaman durasi 0).
 * - Tidak bisa diunduh (siaran langsung): tombol unduh dimatikan di UI
 *   (MusicNetActivity/MusicSheets memeriksa netProvider == Radio Browser).
 *
 * Fungsi murni (isPlayableStream/artistLabel/albumLabel/sanitize/hostList) tanpa
 * Android → diuji JVM (MusicRadioTest). Sengaja TIDAK menyentuh MusicNet.*
 * agar tes JVM tidak memicu init Looper.
 */
object MusicRadio {

    const val PROV_RADIO = "Radio Browser"
    private const val UA = "Novera/0.9.27 (Android; radio directory client)"
    private const val ID_PFX = "net:rb:"
    private const val FOLDER = "net"                    // sama dengan MusicNet.FOLDER_NET
    private const val MAX_ROWS = 15

    // ---------- fungsi murni (diuji JVM) ----------

    /** Host utama + cadangan directory Radio Browser (semua HTTPS). */
    fun hostList(): List<String> = listOf(
        "https://de1.api.radio-browser.info",
        "https://nl1.api.radio-browser.info",
        "https://at1.api.radio-browser.info"
    )

    /** Stream layak diputar: HTTPS + codec yang didukung Android MediaPlayer. */
    fun isPlayableStream(url: String, codec: String): Boolean {
        if (!url.startsWith("https://")) return false
        return when (codec.trim().uppercase()) {
            "MP3", "MP2", "AAC", "AACP", "AAC+", "OGG", "FLAC" -> true
            else -> false
        }
    }

    /** Subjudul artis: negara + genre pertama ("Indonesia · jazz, pop"). */
    fun artistLabel(country: String, tags: String): String {
        val genre = tags.split(',').map { it.trim() }.firstOrNull { it.isNotEmpty() }
        val c = country.trim()
        return when {
            c.isNotEmpty() && genre != null -> c + " · " + genre
            c.isNotEmpty() -> c
            genre != null -> genre
            else -> "Radio internet"
        }
    }

    /** Subjudul album: codec + bitrate ("MP3 128 kbps"). */
    fun albumLabel(codec: String, bitrate: Int): String {
        val c = codec.trim().uppercase().ifBlank { "Audio" }
        return if (bitrate > 0) c + " " + bitrate + " kbps" else c
    }

    /** Nama stasiun bersih untuk nama berkas/urutan. */
    fun sanitize(raw: String): String {
        val s = raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ").trim().trim('.')
        return if (s.length > 80) s.substring(0, 80).trim() else s
    }

    /** URL pencarian stasiun (murni agar mudah diuji). */
    fun buildSearchUrl(host: String, term: String, limit: Int): String =
        host + "/json/stations/search?name=" + URLEncoder.encode(term.trim(), "UTF-8") +
            "&limit=" + limit + "&hidebroken=true&is_https=true&order=votes&reverse=true"

    // ---------- jaringan ----------

    private fun httpGetJson(urlStr: String): org.json.JSONArray? {
        var conn: java.net.HttpURLConnection? = null
        return try {
            val url = java.net.URL(urlStr)
            if (!url.protocol.equals("https", ignoreCase = true)) return null
            conn = (url.openConnection() as java.net.HttpURLConnection).apply {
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
            org.json.JSONArray(sb.toString())
        } catch (e: Exception) { null }
        finally { conn?.disconnect() }
    }

    /**
     * Pencarian sinkron untuk thread MusicNet.search (jangan di thread utama).
     * Host utama dicoba dulu; gagal → host cadangan.
     */
    fun searchSync(term: String): List<com.novera.app.data.MusicTrack> {
        val t = term.trim()
        if (t.isEmpty()) return emptyList()
        var arr: org.json.JSONArray? = null
        for (host in hostList()) {
            arr = httpGetJson(buildSearchUrl(host, t, 30))
            if (arr != null && arr.length() > 0) break
        }
        arr ?: return emptyList()
        val out = ArrayList<com.novera.app.data.MusicTrack>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "").trim()
            val stream = o.optString("url_resolved", "").ifBlank { o.optString("url", "") }
            val codec = o.optString("codec", "")
            if (name.isEmpty() || !isPlayableStream(stream, codec)) continue
            val fav = o.optString("favicon", "")
            val uuid = o.optString("stationuuid", "").ifBlank { name.toLowerCase().replace(" ", "-") }
            out.add(com.novera.app.data.MusicTrack(
                id = ID_PFX + uuid,
                title = name,
                artistId = "na:rb", albumId = null, folderId = FOLDER,
                durationSec = 0,  // siaran langsung: tanpa durasi (UI menandai "Live")
                tag = "Internet", addedOrder = 0, path = null,
                streamUrl = stream,
                netArtUrl = fav.takeIf { it.startsWith("https://") },
                netArtist = artistLabel(o.optString("country", ""), o.optString("tags", "")),
                netAlbum = albumLabel(codec, o.optInt("bitrate", 0)),
                netProvider = PROV_RADIO, netFull = true
            ))
            if (out.size >= MAX_ROWS) break
        }
        return out
    }
}
