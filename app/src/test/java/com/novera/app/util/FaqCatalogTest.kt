package com.novera.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tes JVM untuk isi dan pencarian FAQ Pengaturan (v0.9.22). */
class FaqCatalogTest {

    @Test
    fun `empty query returns every item`() {
        assertEquals(FaqCatalog.items().size, FaqCatalog.search("").size)
        assertEquals(FaqCatalog.items().size, FaqCatalog.search("   ").size)
    }

    @Test
    fun `search matches question words`() {
        val found = FaqCatalog.search("cadangan")
        assertTrue(found.any { it.category == "Berkas & Cadangan" })
        assertTrue(found.all {
            (it.question + it.answer + it.category).lowercase().contains("cadangan")
        })
    }

    @Test
    fun `search matches answer words and ignores case`() {
        val found = FaqCatalog.search("OFFLINE")
        assertTrue(found.any { it.question == "Apakah naskahku aman tanpa internet?" })
    }

    @Test
    fun `unknown word returns nothing`() {
        assertTrue(FaqCatalog.search("zzz-tidak-ada").isEmpty())
    }

    @Test
    fun `grouped keeps first appearance order`() {
        val groups = FaqCatalog.grouped(FaqCatalog.items())
        assertEquals("Dasar", groups.first().first)
        assertTrue(groups.size >= 4)
        assertEquals(FaqCatalog.items().size, groups.sumOf { it.second.size })
    }
}
