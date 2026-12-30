package com.novera.app.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Konversi Hijriah (Umm al-Qura bawaan Android) + orkestrasi sapaan — Robolectric API 34. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HijriDatesAndRunnerTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test fun hijriConversion_isRealUmmAlQura_notHardcoded() {
        // 1 Ramadan 1448 H menurut Umm al-Qura jatuh sekitar pertengahan Februari 2027;
        // rentang longgar sengaja: kalender sistem boleh bergeser 1 hari sesuai ketetapan.
        val a = HijriDates.from(LocalDate.of(2027, 2, 10))!!
        val b = HijriDates.from(LocalDate.of(2027, 3, 5))!!
        assertTrue("awal Februari 2027 masih Sya'ban/awal Ramadan: $a", a.month in 8..9)
        assertEquals("awal Maret 2027 sudah Ramadan: $b", 9, b.month)
        // Hari berturut-tanggal Hijriah bertambah 1 (atau ganti bulan ke tanggal 1).
        val d1 = HijriDates.from(LocalDate.of(2027, 3, 5))!!
        val d2 = HijriDates.from(LocalDate.of(2027, 3, 6))!!
        assertTrue(d2.day == d1.day + 1 || (d2.day == 1 && d2.month == d1.month + 1))
        assertTrue(d1.day in 1..30 && d1.month in 1..12)
    }

    @Test fun today_returnsValidDate() {
        val t = HijriDates.today()!!
        assertTrue(t.month in 1..12 && t.day in 1..30)
        assertEquals(t, HijriDates.today())   // deterministik dalam hari yang sama
    }

    @Test fun runner_sendsGreetingOnce_thenNeverAgain() {
        val sent = mutableListOf<Greeting>()
        val prefs = FakePrefs()
        val date = LocalDate.of(2027, 1, 1)
        val first = GreetingRunner.checkAndPost(ctx, date, 9, 0L, hijri = HijriDate(1448, 7, 3),
            post = { _, g -> sent += g }, canPost = { true }, prefs = prefs)
        assertEquals(listOf("newyear-2027"), first)
        val second = GreetingRunner.checkAndPost(ctx, date, 9, 0L, hijri = HijriDate(1448, 7, 3),
            post = { _, g -> sent += g }, canPost = { true }, prefs = prefs)
        assertTrue(second.isEmpty())
        assertEquals(1, sent.size)
    }

    @Test fun runner_noGreetingWhenPermissionOrToggleOff() {
        val prefs = FakePrefs()
        val r = GreetingRunner.checkAndPost(ctx, LocalDate.of(2027, 1, 1), 9, 0L, hijri = HijriDate(1448, 7, 3),
            post = { _, _ -> error("tidak boleh kirim") }, canPost = { false }, prefs = prefs)
        assertTrue(r.isEmpty())
    }

    @Test fun runner_nudgeAfterThreeDays_butNotOnSpecialDay() {
        val sent = mutableListOf<Greeting>()
        val prefs = FakePrefs().apply { days = 4 }
        val threeDaysAgo = 4L * 86_400_000L
        // Hari biasa + 4 hari tidak buka → sapaan kerinduan (sekali).
        val r = GreetingRunner.checkAndPost(ctx, LocalDate.of(2027, 3, 3), 9, threeDaysAgo, hijri = HijriDate(1448, 8, 23),
            post = { _, g -> sent += g }, canPost = { true }, prefs = prefs)
        assertEquals(listOf("miss-3"), r)
        // Hari spesial: tidak ada sapaan kerinduan (cukup satu notifikasi).
        val r2 = GreetingRunner.checkAndPost(ctx, LocalDate.of(2027, 1, 1), 9, threeDaysAgo, hijri = HijriDate(1448, 7, 3),
            post = { _, g -> sent += g }, canPost = { true }, prefs = FakePrefs().apply { days = 4 })
        assertEquals(listOf("newyear-2027"), r2)
    }

    @Test fun runner_noNudgeWhenGapTooShort() {
        val prefs = FakePrefs().apply { days = 10; canNudge = false }
        val r = GreetingRunner.checkAndPost(ctx, LocalDate.of(2027, 3, 3), 9, 10L * 86_400_000L, hijri = HijriDate(1448, 8, 23),
            post = { _, _ -> error("tidak boleh kirim") }, canPost = { true }, prefs = prefs)
        assertTrue(r.isEmpty())
    }

    private class FakePrefs : GreetingPrefsFacade {
        val sentKeys = mutableSetOf<String>()
        var days = 0L
        var canNudge = true
        override fun isSent(ctx: Context, key: String) = key in sentKeys
        override fun markSent(ctx: Context, key: String) { sentKeys += key }
        override fun daysSinceOpen(ctx: Context, nowMs: Long) = days
        override fun canNudge(ctx: Context, nowMs: Long) = canNudge
        override fun markNudged(ctx: Context, nowMs: Long) { canNudge = false }
    }
}
