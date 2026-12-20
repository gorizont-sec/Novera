package com.novera.app.util

import com.novera.app.data.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tes Riwayat (v0.9.23): pengelompokan hari dan label waktu. */
class HistoryTimelineTest {

    private fun item(id: String, ts: Long) = HistoryItem(id, "chapter", "Bab $id", "Volume", ts)

    // now = 20 Des 2026, 10.00 waktu perangkat
    private val now: Long = run {
        val c = java.util.Calendar.getInstance()
        c.set(2026, java.util.Calendar.DECEMBER, 20, 10, 0, 0)
        c.set(java.util.Calendar.MILLISECOND, 0)
        c.timeInMillis
    }

    private fun at(daysAgo: Int, hour: Int): Long {
        val c = java.util.Calendar.getInstance()
        c.timeInMillis = now
        c.add(java.util.Calendar.DAY_OF_YEAR, -daysAgo)
        c.set(java.util.Calendar.HOUR_OF_DAY, hour)
        return c.timeInMillis
    }

    @Test
    fun todayIsNotYesterday() {
        assertEquals(HistoryTimeline.Bucket.TODAY, HistoryTimeline.bucket(at(0, 0), now))
        assertEquals(HistoryTimeline.Bucket.YESTERDAY, HistoryTimeline.bucket(at(1, 23), now))
    }

    @Test
    fun lateYesterdayStaysYesterday() {
        // Perubahan 23.50 kemarin harus tetap "Kemarin", bukan "Minggu ini".
        assertEquals(HistoryTimeline.Bucket.YESTERDAY, HistoryTimeline.bucket(at(1, 23), now))
    }

    @Test
    fun sixDaysAgoIsThisWeek() {
        assertEquals(HistoryTimeline.Bucket.THIS_WEEK, HistoryTimeline.bucket(at(6, 9), now))
    }

    @Test
    fun eightDaysAgoIsEarlier() {
        assertEquals(HistoryTimeline.Bucket.EARLIER, HistoryTimeline.bucket(at(8, 9), now))
    }

    @Test
    fun groupOrdersBucketsAndSkipsEmpty() {
        val items = listOf(
            item("a", at(0, 9)),
            item("b", at(2, 9)),
            item("c", at(1, 20))
        )
        val groups = HistoryTimeline.group(items, now)
        assertEquals(3, groups.size)
        assertEquals(HistoryTimeline.Bucket.TODAY, groups[0].first)
        assertEquals(HistoryTimeline.Bucket.YESTERDAY, groups[1].first)
        assertEquals(HistoryTimeline.Bucket.THIS_WEEK, groups[2].first)
        assertEquals("b", groups[2].second.single().id)
    }

    @Test
    fun itemsInsideBucketAreNewestFirst() {
        val groups = HistoryTimeline.group(listOf(item("old", at(0, 7)), item("new", at(0, 9))), now)
        assertEquals(listOf("new", "old"), groups.single().second.map { it.id })
    }

    @Test
    fun todayUsesClockAndOlderUsesDate() {
        val todayLabel = HistoryTimeline.timeLabel(at(0, 14), now)
        assertTrue("label hari ini berisi jam: $todayLabel", todayLabel.contains(":"))

        val oldLabel = HistoryTimeline.timeLabel(at(3, 14), now)
        assertTrue("label lama berisi tanggal: $oldLabel", oldLabel.isNotBlank() && !oldLabel.contains(":"))
    }

    @Test
    fun emptyListGivesNoGroups() {
        assertTrue(HistoryTimeline.group(emptyList(), now).isEmpty())
    }
}
