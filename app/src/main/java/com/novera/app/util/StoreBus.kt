package com.novera.app.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * StoreBus (v0.9.35) — sinyal reaktivitas tunggal untuk seluruh layar novel.
 *
 * Akar masalah "item baru lama muncul / tidak muncul": `NovelStore` dulu hanya
 * `MutableList` tanpa observable; layar menggambar sekali di `onViewCreated`
 * dan tidak pernah tahu kalau ada Series/Volume/Season/Arc/Bab baru.
 *
 * Kontrak:
 * 1. `NovelStore` memanggil [bump] SEBELUM coroutine persist selesai —
 *    perubahan in-memory langsung terlihat (< 1 frame) oleh setiap layar yang
 *    mengoleksi [changes].
 * 2. [bump] juga dipanggil setelah muat ulang penuh dari Room supaya layar
 *    selalu menggambar snapshot terakhir.
 * 3. Nilai = epochMs saat perubahan terakhir; pembanding cukup `!=` nilai lama.
 *
 * Kelas ini sengaja tanpa dependensi Android agar bisa diuji di JVM.
 */
object StoreBus {

    private val _changes = MutableStateFlow(0L)

    /** Amati: emisi nilai baru setiap kali data novel berubah. */
    val changes: StateFlow<Long> = _changes

    /** Versi data terakhir (epochMs). */
    val current: Long get() = _changes.value

    /**
     * Tandai bahwa data berubah. Aman dipanggil dari thread mana pun dan dari
     * coroutine apa pun; selalu menaikkan nilai (monotonik + unique).
     */
    fun bump(atMs: Long = System.currentTimeMillis()) {
        // `value += 1` dijamin unik walau dipanggil dua kali pada ms yang sama.
        val previous = _changes.value
        _changes.value = if (atMs > previous) atMs else previous + 1L
    }

    /** Reset (khusus tes). */
    fun resetForTest() {
        _changes.value = 0L
    }
}
