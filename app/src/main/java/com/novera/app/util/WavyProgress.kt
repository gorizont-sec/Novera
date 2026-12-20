package com.novera.app.util

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * WaveProgress (v0.9.15) — matematika gelombang seekbar MURNI (tanpa kelas Android)
 * sehingga bisa diuji di JVM:
 *
 * - [taper]      : amplitudo 0 di ujung garis progres, maksimum di tengah → gelombang
 *                  tidak pernah "menjulur" keluar dari ujung garis.
 * - [waveOffset] : simpangan vertikal (px) di posisi x, dibatasi amplitudo.
 * - [phaseFor]   : fase gelombang dari waktu berjalan (modulo satu gelombang).
 *
 * Semua hasil hanya dipakai menggambar garis tipis progres (bukan mengubah layout),
 * jadi tidak memicu measure/layout dan tidak menggeser konten.
 */
object WavyProgress {

    /** Amplitudo gelombang (dp) — kecil supaya tetap terbaca sebagai progres. */
    const val AMP_DP = 2.6f

    /** Panjang satu gelombang penuh (dp). */
    const val WAVE_LENGTH_DP = 24f

    /** Satu gelombang penuh memakan waktu ini (ms). */
    const val PERIOD_MS = 1500L

    /** Bagian ujung yang amplitudonya diredam (fraksi 0..1 di tiap ujung). */
    const val TAPER = 0.18f

    private const val TAU = (2 * PI).toFloat()

    /** Redaman amplitudo di posisi [fraction] (0..1) sepanjang garis progres. */
    fun taper(fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        val a = smooth(f / TAPER)
        val b = smooth((1f - f) / TAPER)
        return a * b
    }

    /**
     * Simpangan vertikal (px) gelombang pada [xPx].
     * Selalu di dalam -[ampPx]..[ampPx]; nol bila amplitudo/panjang gelombang <= 0.
     */
    fun waveOffset(xPx: Float, phaseRad: Float, ampPx: Float, waveLengthPx: Float): Float {
        if (ampPx <= 0f || waveLengthPx <= 0f) return 0f
        return ampPx * sin(TAU * xPx / waveLengthPx + phaseRad)
    }

    /** Fase (radian) pada waktu [elapsedMs]; selalu 0..TAU. */
    fun phaseFor(elapsedMs: Long): Float {
        if (elapsedMs <= 0L) return 0f
        val t = (elapsedMs % PERIOD_MS).toFloat() / PERIOD_MS.toFloat()
        return t * TAU
    }

    /** Amplitudo (px) dari [AMP_DP] dikali kepadatan layar. */
    fun amplitudePx(density: Float): Float = AMP_DP * density

    /** Panjang gelombang (px). */
    fun waveLengthPx(density: Float): Float = WAVE_LENGTH_DP * density

    /** Gelombang dianggap rata (tidak bergerak) untuk pengujian/batas aman. */
    fun isStill(ampPx: Float): Boolean = abs(ampPx) < 1e-3f

    private fun smooth(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }
}
