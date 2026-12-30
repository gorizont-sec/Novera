package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Aturan sapaan v0.9.38 — deterministik: tanggal Masehi & Hijriah disuntik, jam disuntik.
 */
class GreetingEngineTest {

    private fun hijri(y: Int, m: Int, d: Int) = HijriDate(y, m, d)

    @Test fun newYear_firstOfJanuary_partyIconSignedByTeamAndOwner() {
        val g = GreetingEngine.forDate(LocalDate.of(2027, 1, 1), hijri(1448, 7, 3), 9)!!
        assertEquals("newyear-2027", g.key)
        assertEquals("Selamat Tahun Baru 2027", g.title)
        assertEquals(GreetingIcon.PARTY, g.icon)
        assertTrue(g.body.contains("Tim Novera"))
        assertTrue(g.body.contains("Gorizont"))
    }

    @Test fun newYear_variesByYear() {
        val a = GreetingEngine.forDate(LocalDate.of(2027, 1, 1), null, 9)!!
        val b = GreetingEngine.forDate(LocalDate.of(2028, 1, 1), null, 9)!!
        assertNotEquals(a.body, b.body)   // dua variasi, tahun genap/ganjil berbeda
    }

    @Test fun christmas_december25_treeIcon() {
        val g = GreetingEngine.forDate(LocalDate.of(2026, 12, 25), hijri(1448, 6, 15), 9)!!
        assertEquals("christmas-2026", g.key)
        assertEquals(GreetingIcon.TREE, g.icon)
        assertTrue(g.title.contains("Natal"))
    }

    @Test fun independence_august17_flagIcon() {
        val g = GreetingEngine.forDate(LocalDate.of(2027, 8, 17), hijri(1449, 1, 24), 9)!!
        assertEquals("independence-2027", g.key)
        assertEquals(GreetingIcon.FLAG, g.icon)
        assertTrue(g.title.contains("Dirgahayu"))
        assertTrue(g.title.contains("ke-82"))   // 2027 − 1945
    }

    @Test fun eidFitr_firstShawal_mosqueIcon_mohonMaafLahirBatin() {
        val g = GreetingEngine.forDate(LocalDate.of(2027, 3, 10), hijri(1448, 10, 1), 9)!!
        assertEquals("eidfitr-1448-1", g.key)
        assertEquals(GreetingIcon.MOSQUE, g.icon)
        assertTrue(g.title.contains("Idul Fitri"))
        assertTrue(g.body.contains("maaf lahir dan batin"))
        assertTrue(g.body.contains("Gorizont"))
    }

    @Test fun eidFitr_secondDay_hasOwnKey() {
        val g = GreetingEngine.forDate(LocalDate.of(2027, 3, 11), hijri(1448, 10, 2), 9)!!
        assertEquals("eidfitr-1448-2", g.key)
    }

    @Test fun eidAdha_tenthDhulhijjah() {
        val g = GreetingEngine.forDate(LocalDate.of(2027, 5, 17), hijri(1448, 12, 10), 9)!!
        assertEquals("eidadha-1448", g.key)
        assertEquals(GreetingIcon.MOSQUE, g.icon)
    }

    @Test fun ramadan_firstDay_once() {
        val g = GreetingEngine.forDate(LocalDate.of(2027, 2, 18), hijri(1448, 9, 1), 9)!!
        assertEquals("ramadan-start-1448", g.key)
        assertEquals(GreetingIcon.CRESCENT, g.icon)
        assertTrue(g.title.contains("Ramadan"))
    }

    @Test fun ramadan_morning_isPuasa_evening_isBuka_keysPerDay() {
        val date = LocalDate.of(2027, 2, 20)
        val am = GreetingEngine.forDate(date, hijri(1448, 9, 3), 9)!!
        val pm = GreetingEngine.forDate(date, hijri(1448, 9, 3), 18)!!
        assertEquals("ramadan-puasa-2027-02-20", am.key)
        assertEquals("Selamat menjalani puasa", am.title)
        assertEquals("ramadan-buka-2027-02-20", pm.key)
        assertEquals("Selamat berbuka puasa", pm.title)
        assertEquals(GreetingIcon.CRESCENT, pm.icon)
    }

    @Test fun islamicNewYear_mawlid_israMiraj() {
        assertEquals("hijri-newyear-1449", GreetingEngine.forDate(LocalDate.of(2027, 6, 6), hijri(1449, 1, 1), 9)!!.key)
        val mawlid = GreetingEngine.forDate(LocalDate.of(2027, 8, 14), hijri(1449, 3, 12), 9)!!
        assertEquals("mawlid-1449", mawlid.key)
        assertTrue(mawlid.title.contains("Maulid"))
        val isra = GreetingEngine.forDate(LocalDate.of(2027, 1, 5), hijri(1448, 7, 27), 9)!!
        assertEquals("isra-miraj-1448", isra.key)
        assertEquals(GreetingIcon.STAR, isra.icon)
    }

    @Test fun eidWinsOverNewYearWhenSameDay() {
        // 1 Syawal kebetulan 1 Januari: Idul Fitri diprioritaskan (satu notifikasi saja).
        val g = GreetingEngine.forDate(LocalDate.of(2027, 1, 1), hijri(1448, 10, 1), 9)!!
        assertEquals("eidfitr-1448-1", g.key)
    }

    @Test fun ordinaryDay_hasNoGreeting() {
        // 23 Sya'ban (bulan 8) — bukan Ramadan, bukan tanggal 1/10/12/27 apa pun.
        assertNull(GreetingEngine.forDate(LocalDate.of(2027, 3, 3), hijri(1448, 8, 23), 9))
    }

    @Test fun newYearsEve_sparkIcon() {
        val g = GreetingEngine.forDate(LocalDate.of(2026, 12, 31), hijri(1448, 6, 21), 21)!!
        assertEquals("nye-2026", g.key)
        assertEquals(GreetingIcon.SPARK, g.icon)
    }

    @Test fun nudge_buckets_onceEach_andNoneBeforeThreeDays() {
        assertNull(GreetingEngine.nudgeFor(2, 2027))
        assertEquals("miss-3", GreetingEngine.nudgeFor(3, 2027)!!.key)
        assertEquals(GreetingIcon.HEART, GreetingEngine.nudgeFor(3, 2027)!!.icon)
        assertEquals("miss-7", GreetingEngine.nudgeFor(9, 2027)!!.key)
        assertEquals("miss-14", GreetingEngine.nudgeFor(20, 2027)!!.key)
        assertEquals("miss-30", GreetingEngine.nudgeFor(45, 2027)!!.key)
        assertTrue(GreetingEngine.nudgeFor(45, 2027)!!.body.contains("Tim Novera"))
    }

    @Test fun welcome_isRich_signedAndListsSteps() {
        val w = GreetingEngine.welcome()
        assertTrue(w.title.contains("Selamat datang"))
        assertTrue(w.body.contains("Gorizont"))
        assertTrue(w.body.contains("✓"))
        assertTrue(w.body.contains("Auto-backup"))
        assertEquals(GreetingIcon.SPARK, w.icon)
    }

    @Test fun pick_isDeterministicAndWithinRange() {
        val v = listOf("a", "b", "c")
        assertEquals("a", GreetingEngine.pick(v, 0))
        assertEquals("c", GreetingEngine.pick(v, -1))   // seed negatif tetap aman
        assertEquals(GreetingEngine.pick(v, 7), GreetingEngine.pick(v, 7))
        assertNotNull(GreetingEngine.pick(v, 2027))
    }
}
