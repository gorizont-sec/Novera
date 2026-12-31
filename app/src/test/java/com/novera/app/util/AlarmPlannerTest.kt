package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Perencana alarm (murni) — tanpa izin exact, zona disuntik, kalender disuntik. */
class AlarmPlannerTest {

    private val zone: ZoneId = ZoneId.of("Asia/Jakarta")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    private val noHijri: (LocalDate) -> HijriDate? = { null }

    @Test fun newYear_schedulesMidnightJan1_evenInQuietHours() {
        val now = at(2026, 12, 31, 23, 30)
        val next = AlarmPlanner.nextTrigger(now, zone, noHijri, QuietHours.DEFAULT)
        assertEquals(at(2027, 1, 1, 0, 0), next)   // 00:00 dikecualikan dari jam tenang
    }

    @Test fun ramadan_schedulesMorningAndBuka() {
        val hijri: (LocalDate) -> HijriDate? = { HijriDate(1448, 9, 3) }   // setiap hari = Ramadan
        val now = at(2027, 2, 20, 8, 0)           // pagi lewat 07:00 → berikutnya berbuka 17:30
        assertEquals(at(2027, 2, 20, 17, 30), AlarmPlanner.nextTrigger(now, zone, hijri, QuietHours.DEFAULT))
        val night = at(2027, 2, 20, 21, 0)        // malam → besok 07:00 (sahur), bukan 09:00
        assertEquals(at(2027, 2, 21, 7, 0), AlarmPlanner.nextTrigger(night, zone, hijri, QuietHours.DEFAULT))
    }

    @Test fun eid_schedulesSevenAm() {
        val hijri: (LocalDate) -> HijriDate? = { if (it == LocalDate.of(2027, 3, 10)) HijriDate(1448, 10, 1) else null }
        val now = at(2027, 3, 9, 12, 0)
        assertEquals(at(2027, 3, 10, 7, 0), AlarmPlanner.nextTrigger(now, zone, hijri, QuietHours.DEFAULT))
    }

    @Test fun christmas_schedulesSevenAm() {
        val now = at(2026, 12, 24, 12, 0)
        assertEquals(at(2026, 12, 25, 7, 0), AlarmPlanner.nextTrigger(now, zone, noHijri, QuietHours.DEFAULT))
    }

    @Test fun ordinaryDay_schedulesNineAm_notInsideQuietHours() {
        val now = at(2027, 3, 3, 23, 0)           // jam tenang → besok 09:00
        assertEquals(at(2027, 3, 4, 9, 0), AlarmPlanner.nextTrigger(now, zone, noHijri, QuietHours.DEFAULT))
        val morning = at(2027, 3, 3, 9, 30)       // lewat 09:00 hari ini → besok
        assertEquals(at(2027, 3, 4, 9, 0), AlarmPlanner.nextTrigger(morning, zone, noHijri, QuietHours.DEFAULT))
    }

    @Test fun quietHoursDisabled_allowsEarlyMorningReminder() {
        val now = at(2027, 3, 3, 5, 0)
        val next = AlarmPlanner.nextTrigger(now, zone, noHijri, QuietHours(false, 22, 6))
        assertEquals(at(2027, 3, 3, 9, 0), next)
    }

    @Test fun quietHours_wrapsAcrossMidnight() {
        val q = QuietHours(true, 22, 6)
        assertTrue(q.isQuiet(23)); assertTrue(q.isQuiet(3)); assertTrue(!q.isQuiet(12)); assertTrue(!q.isQuiet(9))
        assertTrue(!QuietHours(false, 22, 6).isQuiet(23))
    }

    @Test fun nextTrigger_alwaysInFuture() {
        val now = at(2027, 12, 31, 23, 59)
        val next = AlarmPlanner.nextTrigger(now, zone, noHijri, QuietHours.DEFAULT)
        assertTrue(next > now)
    }
}
