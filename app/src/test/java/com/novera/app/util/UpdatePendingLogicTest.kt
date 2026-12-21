package com.novera.app.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.9.26: status unduhan pembaruan (murni, tanpa Android). Menjaga tiga janji:
 * menu "belum terpasang" hanya muncul sekali, APK sisa dihapus setelah update
 * terpasang, dan menu tidak tampil bila tidak ada APK yang menunggu.
 */
class UpdatePendingLogicTest {

    @Test
    fun apkLebihBaruDariAplikasiBerartiPending() {
        assertTrue(UpdatePendingLogic.isPending("0.9.26", "0.9.27"))
        assertFalse(UpdatePendingLogic.isPending("0.9.27", "0.9.27"))
        assertFalse(UpdatePendingLogic.isPending("0.9.27", "0.9.26"))
        assertFalse(UpdatePendingLogic.isPending("0.9.27", null))
        assertFalse(UpdatePendingLogic.isPending("0.9.27", " "))
    }

    @Test
    fun menuPendingHanyaSekaliPerVersiUnduhan() {
        assertTrue(UpdatePendingLogic.shouldPromptOnce("0.9.26", "0.9.27", null))
        assertTrue(UpdatePendingLogic.shouldPromptOnce("0.9.26", "0.9.27", "0.9.25"))
        assertFalse(UpdatePendingLogic.shouldPromptOnce("0.9.26", "0.9.27", "0.9.27"))
        assertFalse(UpdatePendingLogic.shouldPromptOnce("0.9.27", "0.9.27", null))
    }

    @Test
    fun apkDihapusHanyaSetelahUpdateTerpasang() {
        assertFalse(UpdatePendingLogic.shouldCleanup("0.9.26", "0.9.27"))
        assertTrue(UpdatePendingLogic.shouldCleanup("0.9.27", "0.9.27"))
        assertTrue(UpdatePendingLogic.shouldCleanup("0.9.28", "0.9.27"))
        assertFalse(UpdatePendingLogic.shouldCleanup("0.9.27", null))
    }
}
