package com.novera.app.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.novera.app.data.MusicTrack
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * MusicPlaylists (v0.9.32) — Playlist Pilihan di Telusuri: playlist kurasi RESMI
 * Deezer (api.deezer.com/chart/0/playlists, API publik tanpa API key). Tap kartu ->
 * isi playlist -> Putar/Unduh lewat jalur MusicNet.downloadAlbum (sama seperti
 * album internet; preview 30 dtk otomatis dicocokkan ke Audius utk versi penuh).
 *
 * Pola jaringan sama dengan MusicNet: HTTPS saja, batas byte, timeout jelas,
 * callback SELALU kembali di thread utama, sumber terpisah agar MusicNet tak berubah.
 */
object MusicPlaylists {

    /** Playlist kurasi (kartu carousel Telusuri). */
    data class NetPlaylist(
        val id: String,
        val title: String,
        val curator: String,
        val artUrl: String
    )

    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor { r ->
        Thread(r).apply { isDaemon = true }
    }

    /** Daftar playlist pilihan (async). cb(null) = gagal/lewat batas — seksi disembunyikan. */
    fun fetch(cb: (List<NetPlaylist>?) -> Unit) {
        exec.execute {
            val out = try { fetchSync() } catch (t: Exception) { null }
            main.post { cb(out) }
        }
    }

    private fun fetchSync(): List<NetPlaylist>? {
        val raw = httpGet("https://api.deezer.com/chart/0/playlists") ?: return null
        val arr = JSONObject(raw).optJSONArray("data") ?: return null
        val out = ArrayList<NetPlaylist>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0)
            val title = o.optString("title", "").trim()
            if (id == 0L || title.isBlank()) continue
            val art = o.optString("picture_big", "").ifBlank { o.optString("picture_medium", "") }
            val curator = o.optJSONObject("user")?.optString("name", "") ?: ""
            out.add(NetPlaylist("pl:$id", title, curator.ifBlank { "Deezer" }, art))
        }
        return out.ifEmpty { null }
    }

    /** Isi playlist -> lagu Deezer (preview resmi 30 dtk). cb(null) = gagal. */
    fun tracks(p: NetPlaylist, cb: (List<MusicTrack>?) -> Unit) {
        exec.execute {
            val out = try { tracksSync(p) } catch (t: Exception) { null }
            main.post { cb(out?.ifEmpty { null }) }
        }
    }

    private fun tracksSync(p: NetPlaylist): List<MusicTrack>? {
        val id = p.id.removePrefix("pl:")
        val raw = httpGet("https://api.deezer.com/playlist/$id") ?: return null
        val j = JSONObject(raw)
        val title = j.optString("title", p.title).ifBlank { p.title }
        val arr = j.optJSONObject("tracks")?.optJSONArray("data") ?: return null
        val out = ArrayList<MusicTrack>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val preview = o.optString("preview", "")
            if (preview.isBlank()) continue
            val alb = o.optJSONObject("album")
            val art = (alb?.optString("cover_big", "") ?: "")
                .ifBlank { alb?.optString("cover_medium", "") ?: "" }
            val artist = o.optJSONObject("artist")?.optString("name", "") ?: ""
            out.add(MusicTrack(
                id = "net:dzpl:t:" + o.optLong("id", title.hashCode().toLong()),
                title = o.optString("title", "Tanpa judul"),
                artistId = "na:dz",
                albumId = "al:dz:" + (alb?.optLong("id", 0) ?: 0),
                folderId = MusicNet.FOLDER_NET,
                durationSec = o.optInt("duration", 30).coerceAtLeast(1),
                tag = "Internet",
                addedOrder = 0,
                path = null,
                streamUrl = preview,
                netArtUrl = art.ifBlank { p.artUrl.ifBlank { null } },
                netArtist = artist.ifBlank { p.curator },
                netAlbum = title,
                netProvider = MusicRepo.SRC_DEEZER,
                netFull = false
            ))
        }
        return out
    }

    // ---------- jaringan (pola MusicNet: HTTPS saja + batas byte) ----------

    private const val MAX_TEXT_BYTES = 2 * 1024 * 1024
    private const val UA = "Novera/1.10 (Android; multi-provider music client)"

    private fun httpsConnection(urlStr: String): HttpURLConnection? {
        val url = try { URL(urlStr) } catch (t: Exception) { return null }
        if (!url.protocol.equals("https", ignoreCase = true)) return null
        return try { url.openConnection() as HttpURLConnection } catch (t: Exception) { null }
    }

    private fun httpGet(urlStr: String): String? {
        var c: HttpURLConnection? = null
        return try {
            c = httpsConnection(urlStr) ?: return null
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("User-Agent", UA)
            if (c.responseCode / 100 != 2) return null
            val input = c.inputStream
            val out = ByteArrayOutputStream(16 * 1024)
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val r = input.read(buf)
                if (r <= 0) break
                total += r
                if (total > MAX_TEXT_BYTES) return null
                out.write(buf, 0, r)
            }
            out.toByteArray().toString(Charsets.UTF_8)
        } catch (t: Exception) {
            null
        } finally {
            c?.disconnect()
        }
    }
}
