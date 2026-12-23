package com.novera.app.util

import android.os.Handler
import android.os.Looper
import com.novera.app.data.MusicTrack
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * MusicChart (v0.9.32) — chart ALBUM resmi Apple untuk carousel "Album Sedang
 * Ramai" di Telusuri.
 *
 * Pola sama dengan MusicYt/MusicRadio: objek provider SENDIRI dengan HTTP helper
 * pribadi + fungsi murni (buildFeedUrl/parseAlbums) tanpa Android → diuji JVM.
 * Sengaja TIDAK menyentuh MusicNet.* agar tes JVM tidak memicu init Looper.
 *
 * JUJUR: satu-satunya feed chart album yang benar-benar tersedia adalah
 * "most-played" (RSS Apple). Feed "new-releases" TIDAK ADA (404) — jadi label
 * UI-nya "Album Sedang Ramai", bukan "Rilisan Baru" (tidak ada data palsu).
 * Gagal jaringan → callback null → pemanggil menyembunyikan seksi (bukan data
 * palsu, bukan spinner).
 */
object MusicChart {

    private const val UA = "Novera/0.9.32 (Android; apple-rss-chart-albums)"
    private const val MAX_ALBUMS = 12

    /** Satu album chart: nama, artis, artwork, tanggal rilis. Tanpa lagu. */
    data class Album(
        val name: String,
        val artist: String,
        val artUrl: String,
        val releaseDate: String
    ) {
        /** Representasi MusicTrack agar artwork diikat lewat MusicCover
         *  (cache/fetch yang sama dengan cover internet lain). Tidak diputar:
         *  tap kartu = isi kolom cari dengan nama album. */
        fun toTrack(): MusicTrack = MusicTrack(
            id = MusicNet.ID_PREFIX + "chartalb:" + (name + "|" + artist).hashCode(),
            title = name, artistId = "na:chart", albumId = null,
            folderId = MusicNet.FOLDER_NET, durationSec = 0, tag = "Internet",
            addedOrder = 0, path = null,
            netArtUrl = artUrl, netArtist = artist, netAlbum = name
        )
    }

    // ---------- fungsi murni (diuji JVM) ----------

    /** URL feed chart album (murni agar mudah diuji). */
    fun buildFeedUrl(limit: Int): String =
        "https://rss.applemarketingtools.com/api/v2/us/music/most-played/$limit/albums.json"

    /** Parse JSON feed RSS Apple → daftar Album (murni; null = feed tidak sah). */
    fun parseAlbums(raw: String?): List<Album>? {
        if (raw.isNullOrBlank()) return null
        return try {
            val results = JSONObject(raw).optJSONObject("feed")?.optJSONArray("results")
                ?: return null
            val out = ArrayList<Album>()
            for (i in 0 until minOf(results.length(), MAX_ALBUMS)) {
                val o = results.optJSONObject(i) ?: continue
                val name = o.optString("name", "").trim()
                val artist = o.optString("artistName", "").trim()
                // Artwork resmi Apple: pola "…/100x100bb.jpg" → naikkan ke 300x300.
                val art = o.optString("artworkUrl100", "")
                    .replace("100x100bb", "300x300bb")
                if (name.isEmpty() || artist.isEmpty() || art.isBlank()) continue
                out.add(Album(name, artist, art, o.optString("releaseDate", "")))
            }
            if (out.isEmpty()) null
            else out.distinctBy { it.name.lowercase() to it.artist.lowercase() }
        } catch (e: Exception) { null }
    }

    // ---------- jaringan ----------

    private fun httpGet(urlStr: String): String? {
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
                    if (sb.length > 512 * 1024) return null  // batas respons (audit)
                }
            }
            sb.toString()
        } catch (e: Exception) { null }
        finally { conn?.disconnect() }
    }

    /** Thread eksekusi tunggal + callback selalu kembali di thread utama. */
    private val exec = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "novera-chart").apply { isDaemon = true }
    }
    private val main = Handler(Looper.getMainLooper())

    /**
     * Chart album (async): feed RSS Apple most-played albums; callback di thread
     * utama. null/daftar kosong = gagal → seksi album disembunyikan di UI.
     */
    fun popularAlbums(cb: (List<Album>?) -> Unit) {
        exec.execute {
            val out = try { parseAlbums(httpGet(buildFeedUrl(20))) } catch (e: Exception) { null }
            main.post { cb(out?.ifEmpty { null }) }
        }
    }
}
