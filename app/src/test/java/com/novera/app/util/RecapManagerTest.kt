package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Tes JVM murni penjadwalan Recap (v0.9.34).
 *
 * Menguji aturan kelayakan periode — khususnya perbaikan BUG 3: Tahunan hanya
 * siap SETELAH tahunnya benar-benar berakhir (hari ini >= 1 Januari tahun
 * berikutnya), bukan pra-tayang di akhir tahun. Semua fungsi menerima `nowMs`
 * (jam dapat disuntik) sehingga dapat diuji deterministik di JVM.
 */
class RecapManagerTest {

    private fun cal(y: Int, month: Int, d: Int, h: Int = 12, min: Int = 0): Calendar =
        Calendar.getInstance().apply {
            clear()
            set(y, month - 1, d, h, min, 0)
            set(Calendar.MILLISECOND, 0)
        }

    private fun day(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(ms))

    // ------------------------------------------------------------- tahunan

    /** BUG 3: pada 27 Des 2026 tahun 2026 BELUM selesai → Recap 2026 TIDAK siap. */
    @Test fun yearly_notReadyOn27Dec2026() {
        val now = cal(2026, 12, 27, 15).timeInMillis
        val periods = RecapManager.Schedule.yearlyPeriods(now)
        assertFalse("Recap 2026 tidak boleh prematur di 27 Des 2026",
            periods.any { it.key == "Y:2026" })
        // Tahun terakhir yang sudah tuntas = 2025.
        assertEquals("Y:2025", periods.firstOrNull()?.key)
        assertNull(RecapManager.Schedule.periodFor(RecapManager.Freq.YEARLY, now)?.takeIf { it.key == "Y:2026" })
    }

    /** Recap 2026 siap tepat sejak 1 Januari 2027 (hari ini >= 1 Jan Y+1). */
    @Test fun yearly_readyOn1Jan2027() {
        val now = cal(2027, 1, 1, 0, 30).timeInMillis
        val p = RecapManager.Schedule.periodFor(RecapManager.Freq.YEARLY, now)
        assertNotNull(p)
        assertEquals("Y:2026", p!!.key)
        assertEquals("Recap 2026", p.title)
        assertEquals("2026-01-01", day(p.startMs))
        assertEquals("2026-12-31", day(p.endMs))
        assertTrue(p.endMs > p.startMs)
    }

    /** Periode tahunan mencakup 1 Jan 00:00 s.d. 31 Des 23:59:59 tahun itu. */
    @Test fun yearly_periodCoversFullYear() {
        val now = cal(2027, 3, 15).timeInMillis
        val p = RecapManager.Schedule.yearlyPeriods(now).first { it.key == "Y:2026" }
        val start = cal(2026, 1, 1, 0).timeInMillis
        val end = cal(2026, 12, 31, 23, 59).apply {
            set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(start, p.startMs)
        assertEquals(end, p.endMs)
    }

    /** Arsip tahunan juga hanya berisi tahun yang sudah selesai. */
    @Test fun yearly_archiveExcludesRunningYear() {
        val now = cal(2026, 12, 31, 23).timeInMillis   // 31 Des 2026, masih 1 jam lagi
        val keys = RecapManager.Schedule.archivePeriods(RecapManager.Freq.YEARLY, now).map { it.key }
        assertFalse("tahun berjalan tidak boleh masuk arsip", keys.contains("Y:2026"))
        assertTrue(keys.contains("Y:2025"))
    }

    // ------------------------------------------------------------- bulanan

    /** Bulanan: Desember 2026 belum siap pada 27 Des (bulan belum berakhir). */
    @Test fun monthly_notReadyUntilMonthEnds() {
        val now = cal(2026, 12, 27, 12).timeInMillis
        val periods = RecapManager.Schedule.monthlyPeriods(now)
        assertFalse(periods.any { it.key == "M:2026-12" })
        assertEquals("M:2026-11", periods.firstOrNull()?.key)
    }

    /** Bulanan: Recap Desember 2026 siap sejak 1 Januari 2027. */
    @Test fun monthly_readyNextMonthStart() {
        val now = cal(2027, 1, 1, 0, 1).timeInMillis
        val p = RecapManager.Schedule.periodFor(RecapManager.Freq.MONTHLY, now)
        assertNotNull(p)
        assertEquals("M:2026-12", p!!.key)
        assertEquals("Recap Desember 2026", p.title)
        assertEquals("2026-12-01", day(p.startMs))
        assertEquals("2026-12-31", day(p.endMs))
    }

    /** Batas tepat: 31 Des 23:59:59.999 masih belum siap; 1 Jan 00:00 sudah. */
    @Test fun monthly_exactBoundary() {
        val lastMs = cal(2026, 12, 31, 23, 59).apply {
            set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
        }.timeInMillis
        assertFalse(RecapManager.Schedule.monthlyPeriods(lastMs).any { it.key == "M:2026-12" })
        val firstMs = cal(2027, 1, 1, 0, 0).timeInMillis
        assertTrue(RecapManager.Schedule.monthlyPeriods(firstMs).any { it.key == "M:2026-12" })
    }

    // ------------------------------------------------------------ mingguan

    /** Mingguan: minggu BERJALAN belum siap; minggu penuh sebelumnya siap. */
    @Test fun weekly_runningWeekNotReady() {
        val wed = cal(2026, 12, 23, 12).timeInMillis   // Rabu, 23 Des 2026
        val periods = RecapManager.Schedule.weeklyPeriods(wed)
        // Minggu berjalan 21–27 Des TIDAK boleh ada.
        assertFalse(periods.any { it.key == "W:2026-12-21" })
        // Minggu penuh terakhir = Sen 14 – Min 20 Des.
        val first = periods.firstOrNull()
        assertNotNull(first)
        assertEquals("W:2026-12-14", first!!.key)
        assertEquals("2026-12-14", day(first.startMs))
        assertEquals("2026-12-20", day(first.endMs))
    }

    /** Mingguan: pergantian pekan (Senin pagi) langsung menghadirkan minggu lalu. */
    @Test fun weekly_readyOnNextMonday() {
        val mon = cal(2026, 12, 28, 9).timeInMillis    // Senin, 28 Des 2026
        val p = RecapManager.Schedule.periodFor(RecapManager.Freq.WEEKLY, mon)
        assertNotNull(p)
        assertEquals("W:2026-12-21", p!!.key)
        assertEquals("2026-12-21", day(p.startMs))
        assertEquals("2026-12-27", day(p.endMs))
    }

    // ---------------------------------------------------------------- OFF

    @Test fun off_yieldsNothing() {
        val now = cal(2026, 12, 27).timeInMillis
        assertNull(RecapManager.Schedule.periodFor(RecapManager.Freq.OFF, now))
        assertTrue(RecapManager.Schedule.archivePeriods(RecapManager.Freq.OFF, now).isEmpty())
    }

    // ---------------------------------------------------------- persistensi

    /**
     * Persistensi pilihan jadwal: codec string tersimpan ↔ [RecapManager.Freq]
     * harus bulat sempurna untuk SEMUA nilai (BUG 4: pilihan tidak boleh lupa),
     * dan nilai rusak/tidak dikenal aman kembali ke default YEARLY.
     */
    @Test fun freqCodec_roundtripAllValues() {
        for (f in RecapManager.Freq.values()) {
            assertEquals(f, RecapManager.FreqCodec.parse(RecapManager.FreqCodec.serialize(f)))
        }
        assertEquals("WEEKLY", RecapManager.FreqCodec.serialize(RecapManager.Freq.WEEKLY))
        assertEquals("MONTHLY", RecapManager.FreqCodec.serialize(RecapManager.Freq.MONTHLY))
        assertEquals("YEARLY", RecapManager.FreqCodec.serialize(RecapManager.Freq.YEARLY))
        assertEquals("OFF", RecapManager.FreqCodec.serialize(RecapManager.Freq.OFF))
    }

    @Test fun freqCodec_brokenValueFallsBackToDefault() {
        assertEquals(RecapManager.Freq.YEARLY, RecapManager.FreqCodec.parse(null))
        assertEquals(RecapManager.Freq.YEARLY, RecapManager.FreqCodec.parse(""))
        assertEquals(RecapManager.Freq.YEARLY, RecapManager.FreqCodec.parse("rusak"))
        assertEquals(RecapManager.Freq.YEARLY, RecapManager.FreqCodec.parse("weekly")) // case-sensitive
    }

    /** Urutan pilihan dialog (index 0..3) selalu konsisten dengan kode penyimpanan. */
    @Test fun freqCodec_dialogOrderStable() {
        val order = listOf(
            RecapManager.Freq.WEEKLY, RecapManager.Freq.MONTHLY,
            RecapManager.Freq.YEARLY, RecapManager.Freq.OFF
        )
        for (f in order) {
            val back = RecapManager.FreqCodec.parse(RecapManager.FreqCodec.serialize(f))
            assertEquals(f, back)
        }
    }

    // ------------------------------------------------------------- periodenya

    /** Kunci periode unik & stabil (dipakai sebagai extra Intent + penanda seen). */
    @Test fun periodKeys_areUniqueAndStable() {
        val now = cal(2027, 1, 1, 1).timeInMillis
        val w = RecapManager.Schedule.weeklyPeriods(now).map { it.key }
        val m = RecapManager.Schedule.monthlyPeriods(now).map { it.key }
        val y = RecapManager.Schedule.yearlyPeriods(now).map { it.key }
        assertEquals(w.size, w.distinct().size)
        assertEquals(m.size, m.distinct().size)
        assertEquals(y.size, y.distinct().size)
        assertTrue(y.first().startsWith("Y:"))
        assertTrue(m.first().startsWith("M:"))
        assertTrue(w.first().startsWith("W:"))
    }
}
