package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes JVM murni untuk provider Wikimedia Commons (v0.9.27) — tanpa Context dan
 * TANPA menyentuh MusicNet (menghindari init Looper). Fungsi jaringan tidak diuji
 * di sini (perangkat nyata).
 */
class MusicCommonsTest {

    // ---------- format audio ----------

    @Test fun audioFormat_whitelistPlayableFormats() {
        assertEquals("ogg", MusicCommons.audioFormat("application/ogg", "https://a/x.ogg"))
        assertEquals("ogg", MusicCommons.audioFormat("", "https://a/b.oga"))
        assertEquals("ogg", MusicCommons.audioFormat("audio/ogg", "https://a/c"))
        assertEquals("flac", MusicCommons.audioFormat("audio/x-flac", "https://a/x.flac"))
        assertEquals("wav", MusicCommons.audioFormat("audio/x-wav", "https://a/x.wav"))
        assertEquals("mp3", MusicCommons.audioFormat("audio/mpeg", "https://a/x.mp3"))
        assertEquals("m4a", MusicCommons.audioFormat("audio/mp4", "https://a/x.m4a"))
        assertEquals("opus", MusicCommons.audioFormat("audio/opus", "https://a/x.opus"))
        assertEquals("webm", MusicCommons.audioFormat("audio/webm", "https://a/x.webm"))
    }

    @Test fun audioFormat_rejectsUnplayableAndDocuments() {
        assertNull(MusicCommons.audioFormat("audio/midi", "https://a/x.mid"))
        assertNull(MusicCommons.audioFormat("application/pdf", "https://a/x.pdf"))
        assertNull(MusicCommons.audioFormat("text/plain", "https://a/x.txt"))
        assertNull(MusicCommons.audioFormat("", "https://a/x.s3m"))
        assertNull(MusicCommons.audioFormat("", "https://a/x"))
    }

    @Test fun mimeTypeAndExt_mapping() {
        assertEquals("audio/ogg", MusicCommons.mimeTypeFor("ogg"))
        assertEquals("audio/ogg", MusicCommons.mimeTypeFor("opus"))
        assertEquals("audio/flac", MusicCommons.mimeTypeFor("flac"))
        assertEquals("audio/mpeg", MusicCommons.mimeTypeFor("mp3"))
        assertEquals(".ogg", MusicCommons.extFor("oga"))  // oga disimpan sebagai ogg
        assertEquals(".flac", MusicCommons.extFor("flac"))
        assertEquals(".mp3", MusicCommons.extFor("mp3"))
    }

    @Test fun fileExt_stripsQueryAndCase() {
        assertEquals("oga", MusicCommons.fileExt("https://upload.wikimedia.org/a/b.oga?utm_source=x"))
        assertEquals("flac", MusicCommons.fileExt("https://a/Name.FLAC#frag"))
        assertEquals("", MusicCommons.fileExt("https://a/noext"))
    }

    // ---------- judul & html ----------

    @Test fun cleanTitle_stripsFilePrefixAndExtension() {
        assertEquals("Blue Danube (JMC)", MusicCommons.cleanTitle("File:Blue Danube (JMC).ogg"))
        assertEquals("Piano Sonata No.8", MusicCommons.cleanTitle("File:Piano Sonata No.8.oga"))
        assertEquals("Tanpa judul", MusicCommons.cleanTitle("File:"))
        assertEquals("Tanpa judul", MusicCommons.cleanTitle(""))
    }

    @Test fun stripHtml_stripsTagsAndEntities() {
        assertEquals("Hans Zimmer", MusicCommons.stripHtml("<a href=\"/x\">Hans Zimmer</a>"))
        assertEquals("A & B", MusicCommons.stripHtml("A &amp; B"))
        assertEquals("It's", MusicCommons.stripHtml("It&#39;s"))
    }

    // ---------- batas ----------

    @Test fun tooBig_guardsLongRecordings() {
        assertFalse(MusicCommons.tooBig(5_000_000L))          // 5 MB — lagu normal
        assertTrue(MusicCommons.tooBig(200L * 1024 * 1024))    // 200 MB — rekaman panjang
        assertTrue(MusicCommons.tooBig(0L))                     // tak berukuran → saring
    }

    @Test fun durationClose_likeMusicArchive() {
        assertTrue(MusicCommons.durationClose(30, 400))   // preview 30 dtk → bebas
        assertTrue(MusicCommons.durationClose(200, 220))  // dekat
        assertFalse(MusicCommons.durationClose(200, 900)) // jauh
    }

    @Test fun sanitize_andSearchUrl() {
        assertEquals("A - B", MusicCommons.sanitize("A - B"))
        assertEquals("A_B", MusicCommons.sanitize("A/B"))
        val url = MusicCommons.buildSearchUrl("piano sonata", 20)
        assertTrue(url.startsWith("https://commons.wikimedia.org/w/api.php"))
        assertTrue(url.contains("gsrnamespace=6"))
        assertTrue(url.contains("filetype%3Aaudio"))
        assertTrue(url.contains("gsrlimit=20"))
    }
}
