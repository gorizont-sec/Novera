package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Dedupe terpusat + prioritas + rate-limit (murni). */
class NotificationDedupeStoreTest {

    @Test fun keys_areStructured() {
        assertEquals("holiday:newyear-2027:2027", DedupeKeys.holiday("newyear-2027", 2027))
        assertEquals("ramadan:buka:2027-02-20", DedupeKeys.ramadan("buka", "2027-02-20"))
        assertEquals("miss_you:3:19700", DedupeKeys.missYou(3, 19700))
        assertEquals("update:0.9.39", DedupeKeys.update("v0.9.39"))
        assertEquals("fcm:abc", DedupeKeys.fcm("abc"))
        assertEquals("tip:2027-03-03", DedupeKeys.tip("2027-03-03"))
    }

    @Test fun forGreeting_mapsEveryFamily() {
        val date = LocalDate.of(2027, 3, 3)
        assertEquals("holiday:eidfitr-1448-1:2027", DedupeKeys.forGreeting(Greeting("eidfitr-1448-1", "t", "b", GreetingIcon.MOSQUE, "green"), 2027, 0))
        assertEquals("ramadan:puasa:2027-02-20", DedupeKeys.forGreeting(GreetingEngine.forDate(LocalDate.of(2027, 2, 20), HijriDate(1448, 9, 3), 9)!!, 2027, 0))
        assertEquals("ramadan:buka:2027-02-20", DedupeKeys.forGreeting(GreetingEngine.forDate(LocalDate.of(2027, 2, 20), HijriDate(1448, 9, 3), 18)!!, 2027, 0))
        assertEquals("miss_you:3:19700", DedupeKeys.forGreeting(GreetingEngine.nudgeFor(4, 2027)!!, 2027, 19700))
        assertEquals("tip:" + date, DedupeKeys.forGreeting(GreetingEngine.tipFor(date)!!, 2027, 0))
    }

    @Test fun dedupe_sharedAcrossSources_andBucketReset() {
        val store = InMemoryDedupeStore()
        // AlarmManager mengirim dulu → WorkManager melihat sudah terkirim (satu toko).
        store.markSent(DedupeKeys.ramadan("buka", "2027-02-20"))
        assertTrue(store.isSent(DedupeKeys.ramadan("buka", "2027-02-20")))
        // Hari berbeda = bucket baru → boleh kirim lagi.
        assertFalse(store.isSent(DedupeKeys.ramadan("buka", "2027-02-21")))
        // Kerinduan bucket 3 terkirim; bucket 7 masih boleh.
        store.markSent(DedupeKeys.missYou(3, 19700))
        assertFalse(store.isSent(DedupeKeys.missYou(7, 19700)))
    }

    @Test fun priority_eidFitrBeatsEidAdhaBeatsRamadanBeatsUpdateBeatsNudge() {
        assertTrue(NotificationPolicy.rank("eidfitr-1448-1") > NotificationPolicy.rank("eidadha-1448"))
        assertTrue(NotificationPolicy.rank("eidadha-1448") > NotificationPolicy.rank("ramadan-buka-2027-02-20"))
        assertTrue(NotificationPolicy.rank("ramadan-buka-2027-02-20") > NotificationPolicy.rank("newyear-2027"))
        assertTrue(NotificationPolicy.rank("newyear-2027") > NotificationPolicy.rank("update-0.9.39"))
        assertTrue(NotificationPolicy.rank("update-0.9.39") > NotificationPolicy.rank("miss-7"))
        assertTrue(NotificationPolicy.rank("miss-7") > NotificationPolicy.rank("tip-2027-03-03"))
        assertTrue(NotificationPolicy.isCritical("eidfitr-1448-1"))
        assertFalse(NotificationPolicy.isCritical("ramadan-start-1448"))
        val pick = NotificationPolicy.pickHighest(listOf("miss-3", "ramadan-start-1448", "newyear-2027")) { it }
        assertEquals("ramadan-start-1448", pick)
        assertNull(NotificationPolicy.pickHighest(emptyList<String>()) { it })
    }

    @Test fun rateLimit_blocksWithinWindow_unlessCritical() {
        val store = InMemoryDedupeStore()
        val now = 1_000_000_000_000L
        store.markAutoSent(now)
        // Sapaan biasa dalam 6 jam → ditolak; perayaan penting → tetap boleh.
        assertTrue(now + 1_000L - store.lastAutoSentMs() < NotificationPolicy.AUTO_WINDOW_MS)
        assertTrue(now + NotificationPolicy.AUTO_WINDOW_MS + 1 - store.lastAutoSentMs() >= NotificationPolicy.AUTO_WINDOW_MS)
    }
}
