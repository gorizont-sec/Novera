package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parser payload FCM: lengkap, parsial, rusak — tidak pernah melempar. */
class FcmPayloadParserTest {

    @Test fun fullPayload_parsesAllFields() {
        val p = FcmPayloadParser.parse(mapOf(
            "notif_id" to "rel-0939", "category" to "update", "title" to "Novera 0.9.39",
            "body" to "Rilis baru", "icon_key" to "spark", "version_tag" to "v0.9.39",
            "deep_link" to "updates", "silent_if_same_version" to "true", "urgent" to "false"
        ))!!
        assertEquals("rel-0939", p.notifId)
        assertTrue(p.isUpdate)
        assertEquals("0.9.39", p.versionTag)
        assertEquals(GreetingIcon.SPARK, p.icon)
        assertTrue(p.silentIfSameVersion)
        assertFalse(p.urgent)
        assertEquals("updates", p.deepLink)
    }

    @Test fun partialPayload_usesFallbacksAndDefaults() {
        val p = FcmPayloadParser.parse(emptyMap(), fallbackTitle = "Halo", fallbackBody = "Isi")!!
        assertEquals("Halo", p.title)
        assertEquals(FcmPayloadParser.CATEGORY_ANNOUNCEMENT, p.category)
        assertTrue(p.notifId.startsWith("auto-"))
        // version_tag tanpa category → kategori update.
        val u = FcmPayloadParser.parse(mapOf("version_tag" to "v0.9.40", "title" to "Update"))!!
        assertTrue(u.isUpdate)
    }

    @Test fun brokenPayload_isNull_neverThrows() {
        assertNull(FcmPayloadParser.parse(null))
        assertNull(FcmPayloadParser.parse(mapOf("category" to "update")))
        assertNull(FcmPayloadParser.parse(mapOf("title" to "   ", "body" to "")))
        val odd = FcmPayloadParser.parse(mapOf("title" to "T", "icon_key" to "unknown-icon", "urgent" to "TRUE"))
        assertEquals(GreetingIcon.SPARK, odd!!.icon)
        assertTrue(odd.urgent)
    }

    @Test fun staleUpdate_isSuppressed_whenSilentFlagSet() {
        val p = FcmPayloadParser.parse(mapOf("category" to "update", "title" to "U", "version_tag" to "0.9.38", "silent_if_same_version" to "true"))!!
        assertFalse(FcmPayloadParser.shouldShow(p, "0.9.39"))
        assertTrue(FcmPayloadParser.shouldShow(p, "0.9.37"))
        val loud = p.copy(silentIfSameVersion = false)
        assertTrue(FcmPayloadParser.shouldShow(loud, "0.9.39"))
    }

    @Test fun iconKeyMapping() {
        assertEquals(GreetingIcon.TREE, FcmPayloadParser.parseIcon("christmas"))
        assertEquals(GreetingIcon.MOSQUE, FcmPayloadParser.parseIcon("eid"))
        assertEquals(GreetingIcon.CRESCENT, FcmPayloadParser.parseIcon("Ramadan"))
        assertEquals(GreetingIcon.HEART, FcmPayloadParser.parseIcon("heart"))
        assertNotNull(FcmPayloadParser.parseIcon(""))
    }
}
