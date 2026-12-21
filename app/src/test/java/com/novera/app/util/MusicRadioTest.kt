package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes JVM murni untuk provider Radio Browser (v0.9.27) — tanpa Context dan
 * TANPA menyentuh MusicNet (menghindari init Looper). Jaringan tidak diuji di sini.
 */
class MusicRadioTest {

    // ---------- stream yang bisa diputar ----------

    @Test fun isPlayableStream_httpsOnly_andSupportedCodecs() {
        assertTrue(MusicRadio.isPlayableStream("https://radio.example/stream.mp3", "MP3"))
        assertTrue(MusicRadio.isPlayableStream("https://radio.example/stream.aac", "AAC"))
        assertTrue(MusicRadio.isPlayableStream("https://radio.example/stream.aac", "AACP"))
        assertTrue(MusicRadio.isPlayableStream("https://radio.example/stream.aac", "AAC+"))
        assertTrue(MusicRadio.isPlayableStream("https://radio.example/stream.ogg", "OGG"))
        assertTrue(MusicRadio.isPlayableStream("https://radio.example/stream.f", "FLAC"))
        assertTrue(MusicRadio.isPlayableStream("https://radio.example/s.mp3", "mp3"))  // codec huruf kecil
    }

    @Test fun isPlayableStream_rejectsHttpAndUnknownCodecs() {
        // cleartext DILARANG di Novera — stream http ditolak walau codecnya didukung
        assertFalse(MusicRadio.isPlayableStream("http://radio.example/stream.mp3", "MP3"))
        assertFalse(MusicRadio.isPlayableStream("https://radio.example/s", "UNKNOWN"))
        assertFalse(MusicRadio.isPlayableStream("https://radio.example/s", "sic"))
        assertFalse(MusicRadio.isPlayableStream("", "MP3"))
    }

    // ---------- label baris ----------

    @Test fun artistLabel_combinesCountryAndGenre() {
        assertEquals("Indonesia · jazz", MusicRadio.artistLabel("Indonesia", "jazz, pop"))
        assertEquals("Indonesia", MusicRadio.artistLabel("Indonesia", ""))
        assertEquals("jazz", MusicRadio.artistLabel("", "jazz, pop"))
        assertEquals("Radio internet", MusicRadio.artistLabel("", ""))
    }

    @Test fun albumLabel_codecAndBitrate() {
        assertEquals("MP3 128 kbps", MusicRadio.albumLabel("mp3", 128))
        assertEquals("AAC", MusicRadio.albumLabel("aac", 0))
        assertEquals("Audio", MusicRadio.albumLabel("", 0))
    }

    // ---------- host & url ----------

    @Test fun hostList_allHttps() {
        val hosts = MusicRadio.hostList()
        assertTrue(hosts.size >= 2)
        assertTrue(hosts.all { it.startsWith("https://") })
    }

    @Test fun buildSearchUrl_hasHttpsFilterAndOrder() {
        val url = MusicRadio.buildSearchUrl("https://de1.api.radio-browser.info", "jazz", 30)
        assertTrue(url.startsWith("https://de1.api.radio-browser.info/json/stations/search"))
        assertTrue(url.contains("name=jazz"))
        assertTrue(url.contains("is_https=true"))   // filter HTTPS di sisi server
        assertTrue(url.contains("hidebroken=true"))
        assertTrue(url.contains("order=votes"))
    }

    @Test fun sanitize_likeOtherProviders() {
        assertEquals("101 Smooth Jazz", MusicRadio.sanitize("101 Smooth Jazz"))
        assertEquals("A_B", MusicRadio.sanitize("A/B"))
        assertEquals(80, MusicRadio.sanitize("x".repeat(200)).length)
    }
}
