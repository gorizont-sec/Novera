package com.novera.app.util

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes JVM murni untuk provider YouTube Music via Piped (v0.9.31) — tanpa Context dan
 * TANPA menyentuh MusicNet (menghindari init Looper), pola sama dengan MusicRadioTest.
 * Jaringan tidak diuji di sini — hanya fungsi murni + TTL cache.
 */
class MusicYtTest {

    // ---------- host & url ----------

    @Test fun hostList_allHttps_andAtLeastTwo() {
        val hosts = MusicYt.hostList()
        assertTrue(hosts.size >= 2)
        assertTrue(hosts.all { it.startsWith("https://") })
        // tidak ada host duplikat
        assertEquals(hosts.size, hosts.toSet().size)
    }

    @Test fun buildSearchUrl_usesMusicFilterAndEncodes() {
        val url = MusicYt.buildSearchUrl("https://pipedapi.kavin.rocks", "coldplay viva la vida")
        assertTrue(url.startsWith("https://pipedapi.kavin.rocks/search?q="))
        assertTrue(url.contains("filter=music_songs"))
        assertFalse(url.contains(" "))  // spasi ter-encode
    }

    @Test fun buildStreamsUrl_composesHostAndId() {
        assertEquals("https://h/streams/dQw4w9WgXcQ", MusicYt.buildStreamsUrl("https://h", "dQw4w9WgXcQ"))
    }

    // ---------- parse video id ----------

    @Test fun parseVideoId_acceptsWatchPaths_andFullUrls() {
        assertEquals("dQw4w9WgXcQ", MusicYt.parseVideoId("/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", MusicYt.parseVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", MusicYt.parseVideoId("/watch?v=dQw4w9WgXcQ&t=30"))
        assertEquals("a-b_cDEFGHI", MusicYt.parseVideoId("/watch?v=a-b_cDEFGHI"))  // karakter sah
    }

    @Test fun parseVideoId_rejectsGarbage() {
        assertNull(MusicYt.parseVideoId(""))
        assertNull(MusicYt.parseVideoId("/watch?v="))
        assertNull(MusicYt.parseVideoId("/watch?v=short"))      // ≠ 11 karakter
        assertNull(MusicYt.parseVideoId("/watch?v=waytoolongid"))
        assertNull(MusicYt.parseVideoId("/watch?v=has space!!"))
        assertNull(MusicYt.parseVideoId("/channel/x"))           // tanpa v=
    }

    // ---------- thumbnail ----------

    @Test fun thumbUrl_canonicalHttps() {
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg",
            MusicYt.thumbUrl("dQw4w9WgXcQ"))
    }

    // ---------- pilihan stream audio ----------

    @Test fun isAudioMime_onlyAudioContainers() {
        assertTrue(MusicYt.isAudioMime("audio/mp4"))
        assertTrue(MusicYt.isAudioMime("audio/webm; codecs=\"opus\""))
        assertTrue(MusicYt.isAudioMime("audio/mpeg"))
        assertTrue(MusicYt.isAudioMime("audio/aac"))
        assertFalse(MusicYt.isAudioMime("video/mp4"))   // video dilarang (audio-only)
        assertFalse(MusicYt.isAudioMime("video/webm"))
        assertFalse(MusicYt.isAudioMime(""))
    }

    @Test fun audioRank_prefersMp4_andMidBitrate() {
        val mp4mid = MusicYt.audioRank("audio/mp4", 128000)
        val webmmid = MusicYt.audioRank("audio/webm", 128000)
        val mp4high = MusicYt.audioRank("audio/mp4", 320000)
        val mp4unknown = MusicYt.audioRank("audio/mp4", 0)
        assertTrue(mp4mid < webmmid)      // AAC lebih didahulukan (kompatibilitas)
        assertTrue(mp4mid < mp4high)      // bitrate menengah lebih didahulukan
        assertTrue(mp4mid < mp4unknown)   // bitrate tak diketahui paling belakang
    }

    @Test fun pickAudioStreamUrl_httpsAudioOnly_bestFirst() {
        val arr = JSONArray()
        arr.put(JSONObject().put("mimeType", "video/mp4").put("bitrate", 1000000)
            .put("url", "https://x/video"))                       // video → ditolak
        arr.put(JSONObject().put("mimeType", "audio/webm").put("bitrate", 128000)
            .put("url", "https://x/opus"))                        // webm
        arr.put(JSONObject().put("mimeType", "audio/mp4").put("bitrate", 128000)
            .put("url", "https://x/aac"))                         // mp4 mid → TERBAIK
        arr.put(JSONObject().put("mimeType", "audio/mp4").put("bitrate", 320000)
            .put("url", "https://x/aac-hi"))                      // mp4 ekstrem
        arr.put(JSONObject().put("mimeType", "audio/mp4").put("bitrate", 128000)
            .put("url", "http://x/insecure"))                     // http → ditolak
        assertEquals("https://x/aac", MusicYt.pickAudioStreamUrl(arr))
    }

    @Test fun pickAudioStreamUrl_emptyOrNothingPlayable_returnsNull() {
        assertNull(MusicYt.pickAudioStreamUrl(JSONArray()))
        val arr = JSONArray()
        arr.put(JSONObject().put("mimeType", "video/mp4").put("url", "https://x/v"))
        assertNull(MusicYt.pickAudioStreamUrl(arr))
    }

    // ---------- cache TTL stream ----------

    @Test fun cachedStream_respectsTtl() {
        val id = "cacheTest01"
        val url = "https://pipedproxy/stream.m4a"
        assertNull(MusicYt.cachedStream(id, 1_000L))
        MusicYt.rememberStreamAt(id, url, 1_000L)
        assertEquals(url, MusicYt.cachedStream(id, 1_000L + 9 * 60 * 1000L))  // segar
        assertNull(MusicYt.cachedStream(id, 1_000L + 11 * 60 * 1000L))        // kedaluwarsa
        assertNull(MusicYt.cachedStream(id, 2_000L))                          // entri hilang
    }

    // ---------- sanitize ----------

    @Test fun sanitize_likeOtherProviders() {
        assertEquals("My Song - Live", MusicYt.sanitize("My Song - Live"))
        assertEquals("A_B", MusicYt.sanitize("A/B"))
        assertEquals(80, MusicYt.sanitize("x".repeat(200)).length)
    }

    // ---------- konstanta provider ----------

    @Test fun providerId_matchesRepoSource() {
        assertEquals(MusicRepo.SRC_YT, MusicYt.PROV_YT)
        assertEquals(MusicRepo.SRC_YT, MusicNet.PROV_YT)
    }
}
