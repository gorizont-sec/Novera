package com.novera.app.util

import com.novera.app.data.ChKind
import com.novera.app.data.Chapter
import com.novera.app.data.Series
import com.novera.app.data.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes JVM untuk format ZIP Novera (v0.9.21): penamaan folder, isi arsip per hierarki,
 * dan pembacaan kembali arsip menjadi baris impor.
 */
class NovelArchiveTest {

    private fun chapter(
        id: String,
        volId: String,
        title: String,
        no: Int?,
        kind: ChKind = ChKind.BAB,
        seasonId: String? = null,
        arcId: String? = null,
        content: String = "isi $title"
    ) = Chapter(
        id = id, volId = volId, seasonId = seasonId, arcId = arcId, kind = kind, no = no,
        title = title, synopsis = "", status = "ide", words = 2, created = "", updated = "",
        notes = "", content = content
    )

    @Test
    fun `clean replaces illegal characters`() {
        assertEquals("A-B-C-D", NovelArchive.clean("A/B\\C:D"))
        assertEquals(NovelArchive.FALLBACK, NovelArchive.clean("   "))
    }

    @Test
    fun `plan mirrors series volume season arc chapter`() {
        val series = Series("s1", "Nama/Series", emptyList(), emptyList(), "", "ide", "Indonesia", "", "", mutableListOf(), 0)
        val volume = Volume("v1", "s1", 1, "Awal", "", "ide", true, mutableListOf(), 0, "", "")
        val season = com.novera.app.data.Season("sn1", "v1", 1, "Musim Satu", "", "draft", mutableListOf())
        val arc = com.novera.app.data.Arc("a1", "sn1", 1, "Konflik", "", "", "", "direncanakan", emptyList(), emptyList(), "", "v1")
        val chapters = listOf(
            chapter("c1", "v1", "Pembuka", 1, ChKind.PROLOG, seasonId = "sn1"),
            chapter("c2", "v1", "Bab Satu", 1, arcId = "a1", seasonId = "sn1"),
            chapter("c3", "v1", "Penutup", null, ChKind.EPILOG, seasonId = "sn1")
        )

        val plan = NovelArchive.plan(listOf(series), listOf(volume), listOf(season), listOf(arc), chapters)
        val paths = plan.map { it.path }

        assertEquals(
            listOf(
                "01 - Nama-Series/Vol 01 - Awal/Season 01 - Musim Satu/Prolog.txt",
                "01 - Nama-Series/Vol 01 - Awal/Season 01 - Musim Satu/Arc 01 - Konflik/01 - Bab Satu.txt",
                "01 - Nama-Series/Vol 01 - Awal/Season 01 - Musim Satu/Epilog.txt"
            ),
            paths
        )
        assertEquals("isi Pembuka", plan.first().text)
    }

    @Test
    fun `plan keeps loose chapters at volume level`() {
        val series = Series("s1", "Solo", emptyList(), emptyList(), "", "ide", "Indonesia", "", "", mutableListOf(), 0)
        val volume = Volume("v1", "s1", 2, "Kedua", "", "ide", false, mutableListOf(), 0, "", "")
        val plan = NovelArchive.plan(
            listOf(series), listOf(volume), emptyList(), emptyList(),
            listOf(chapter("c1", "v1", "Bebas", 3))
        )
        assertEquals("01 - Solo/Vol 02 - Kedua/03 - Bebas.txt", plan.single().path)
    }

    @Test
    fun `parse reads back a planned archive`() {
        val series = Series("s1", "Nama Series", emptyList(), emptyList(), "", "ide", "Indonesia", "", "", mutableListOf(), 0)
        val volume = Volume("v1", "s1", 1, "Awal", "", "ide", true, mutableListOf(), 0, "", "")
        val season = com.novera.app.data.Season("sn1", "v1", 2, "Musim Dua", "", "draft", mutableListOf())
        val arc = com.novera.app.data.Arc("a1", "sn1", 4, "Perang", "", "", "", "direncanakan", emptyList(), emptyList(), "", "v1")
        val chapters = listOf(
            chapter("c1", "v1", "Bab Satu", 1, arcId = "a1", seasonId = "sn1", content = "naskah satu"),
            chapter("c2", "v1", "Epilog", null, ChKind.EPILOG, seasonId = "sn1")
        )
        val plan = NovelArchive.plan(listOf(series), listOf(volume), listOf(season), listOf(arc), chapters)
        val rows = NovelArchive.parse(plan.map { it.path to it.text })

        assertEquals(2, rows.size)
        val first = rows.first()
        assertEquals("Nama Series", first.series)
        assertEquals(1, first.volumeNo)
        assertEquals("Awal", first.volume)
        assertEquals(2, first.seasonNo)
        assertEquals("Musim Dua", first.season)
        assertEquals(4, first.arcNo)
        assertEquals("Perang", first.arc)
        assertEquals(ChKind.BAB, first.kind)
        assertEquals(1, first.number)
        assertEquals("Bab Satu", first.title)
        assertEquals("naskah satu", first.text)

        val second = rows[1]
        assertEquals(ChKind.EPILOG, second.kind)
        assertNull(second.number)
        assertNull(second.arc)
    }

    @Test
    fun `parse skips files outside the hierarchy`() {
        val rows = NovelArchive.parse(
            listOf(
                "catatan.txt" to "x",
                "01 - S/Vol 01 - V/cover.png" to "x",
                "01 - S/file.txt" to "x"
            )
        )
        assertTrue(rows.isEmpty())
    }

    @Test
    fun `backup name has zip extension and timestamp`() {
        val name = NovelArchive.backupName(0L)
        assertTrue(name.startsWith("Novera-backup-"))
        assertTrue(name.endsWith(".zip"))
    }
}
