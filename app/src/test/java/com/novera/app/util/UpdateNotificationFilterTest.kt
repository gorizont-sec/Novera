package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Filter notifikasi update (perbandingan tag semver, dedupe per tag, ringkasan). */
class UpdateNotificationFilterTest {

    @Test fun newerTag_notifies_olderOrSameDoesNot() {
        assertTrue(UpdateNotificationFilter.shouldNotify("0.9.38", "v0.9.39"))
        assertFalse(UpdateNotificationFilter.shouldNotify("0.9.39", "0.9.39"))
        assertFalse(UpdateNotificationFilter.shouldNotify("0.9.39", "v0.9.38"))
        assertTrue(UpdateNotificationFilter.shouldNotify("0.9.9", "0.9.10"))
        assertTrue(UpdateNotificationFilter.shouldNotify("1.0", "1.0.1"))
        assertFalse(UpdateNotificationFilter.shouldNotify("1.0.1", "1.0"))
    }

    @Test fun tagNormalization_andDedupeKey() {
        assertEquals("0.9.39", UpdateNotificationFilter.normalizeTag("v0.9.39"))
        assertEquals("0.9.39", UpdateNotificationFilter.normalizeTag("V 0.9.39".replace(" ", "")))
        assertEquals("update:0.9.39", DedupeKeys.update("v0.9.39"))
        assertFalse(UpdateNotificationFilter.shouldNotify("0.9.39", ""))
    }

    @Test fun shortSummary_skipsMarkdownHeadingsAndBullets_andTruncates() {
        val notes = "# RELEASE NOTES\n\n## 1. Fitur\n- Sapaan hari spesial"
        assertEquals("Sapaan hari spesial", UpdateNotificationFilter.shortSummary(notes))
        val long = "x".repeat(200)
        val short = UpdateNotificationFilter.shortSummary(long)
        assertTrue(short.length <= 120 && short.endsWith("…"))   // terpotong rapi dengan elipsis
        assertEquals("", UpdateNotificationFilter.shortSummary("   \n  "))
    }
}
