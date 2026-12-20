package com.novera.app.util

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * MotionCurves (v0.9.12) — matematika spring MURNI (tanpa kelas Android) untuk gaya
 * Material 3 Expressive "jelly/kenyal" di seluruh Novera.
 *
 * Kenapa murni JVM? Bisa diuji cepat di CI (testDebugUnitTest tanpa Robolectric) —
 * properti kurva (mulai 0, berakhir tepat 1, ada overshoot untuk zeta < 1) dijaga
 * oleh MotionCurvesTest sehingga animasi tidak bisa "nyangkut" di 0.997.
 *
 * Model: osilator teredam standar (damped harmonic oscillator) untuk respons langkah
 * 0 -> 1 dengan rasio redaman zeta:
 *
 *     x(t) = 1 - e^(-zeta*omega*t) * ( cos(wd*t) + (zeta/sqrt(1-zeta^2)) * sin(wd*t) )
 *     wd   = omega * sqrt(1 - zeta^2)
 *
 * - zeta < 1 (underdamped) -> melewati 1 lalu kembali = efek "kenyal/jelly".
 * - zeta >= 1              -> tanpa overshoot (langsung mengendap).
 * - omega dipilih agar ~satu overshoot terlihat lalu mengendap di ujung durasi.
 * - Nilai akhir DINORMALISASI dengan raw(1) supaya x(1) tepat 1.0.
 *
 * GPU-friendly: hasil kurva hanya dipakai untuk scale/translation/alpha (properti
 * yang dirender pipeline transformasi), tidak pernah mengubah layout (layout/measure).
 */
object MotionCurves {

    // ===== skala tekan (M3 Expressive: ~0.92-0.96, jangan terlalu kecil) =====
    const val PRESS_SCALE = 0.92f          // tombol utama (play, FAB, kartu)
    const val PRESS_SCALE_SOFT = 0.96f     // baris daftar / pil lirik: lebih halus

    // ===== rasio redaman (makin kecil makin kenyal) =====
    const val DAMPING_PRESS = 0.55f        // lepas tombol: jelly jelas (~12.6% overshoot)
    const val DAMPING_SOFT = 0.72f         // bounce daftar di tepi: tenang (~3.8%)
    const val DAMPING_SLIDE = 0.65f        // pill nav / snap header: di antaranya
    const val DAMPING_JELLY = 0.52f        // lepas tarik-overscroll: pantulan paling kenyal (~14.8%)

    /** Squash ringan saat ditekan: sumbu Y sedikit lebih pendek dari X (terasa kenyal). */
    const val PRESS_SQUASH = 0.985f

    // ===== durasi (ms) =====
    const val DUR_PRESS_IN = 110L          // jari menahan: cepat
    const val DUR_PRESS_OUT = 380L         // lepas: spring mengendap
    const val DUR_ELASTIC = 430L           // bounce tepi daftar
    const val DUR_ELASTIC_IN = 90L         // masuk rubber-band sebelum spring balik
    const val DUR_STRETCH_OUT = 520L       // lepas tarik: waktu pantulan jelly mengendap

    /** Amplitude bounce tepi daftar (faktor dp; dikali density di pemanggil). */
    const val ELASTIC_BOUNCE_DP = 10f

    // ===== tarik-overscroll ELASTIS (v0.9.14) =====
    /** Regangan maksimum konten saat ditarik di tepi (10% = "sedikit memanjang"). */
    const val STRETCH_MAX = 0.10f
    /** Jarak tarik (dp) untuk mencapai SEPARUH regangan maksimum (kurva jenuh). */
    const val STRETCH_DAMP_DP = 110f
    /** Ikut-geser konten (dp) maksimum mengikuti jari saat ditarik. */
    const val STRETCH_SHIFT_DP = 16f

    // frekuensi sudut natural (rad per satuan t ternormalisasi 0..1):
    // 2.5*PI -> satu puncak overshoot di sekitar t=0.5 lalu mengendap sebelum t=1.
    private val OMEGA = 2.5f * PI.toFloat()

    /**
     * Progres spring 0..1 pada waktu ternormalisasi t (0..1).
     * Selalu: spring(0)=0, spring(1)=1 TEPAT; untuk zeta<1 ada titik >1 (overshoot).
     */
    fun spring(t: Float, zeta: Float): Float {
        val tc = t.coerceIn(0f, 1f)
        if (tc == 0f) return 0f
        if (tc == 1f || zeta >= 1f) return 1f
        val denom = raw(1f, zeta)
        if (denom <= 1e-6f) return 1f
        return raw(tc, zeta) / denom
    }

    /** Respons langkah mentah (raw(0) = 0). */
    private fun raw(t: Float, zeta: Float): Float {
        val wd = OMEGA * sqrt(1f - zeta * zeta)
        val decay = exp(-zeta * OMEGA * t)
        val c = zeta / sqrt(1f - zeta * zeta)
        return 1f - decay * (cos(wd * t) + c * sin(wd * t))
    }

    /**
     * Puncak overshoot teoretis (relatif terhadap target 1): 1.0947 berarti 9,47%
     * melewati target. zeta >= 1 -> tepat 1 (tanpa overshoot).
     */
    fun overshoot(zeta: Float): Float {
        if (zeta >= 1f) return 1f
        return 1f + exp(-PI.toFloat() * zeta / sqrt(1f - zeta * zeta))
    }

    /** Interpolasi linear untuk memetakan offset scroll ke fraksi 0..1. */
    fun fraction(offset: Float, range: Float): Float =
        if (range <= 0f) 0f else (offset / range).coerceIn(0f, 1f)

    /**
     * Redaman tarik (rubber-band) 0..1: naik cepat di awal, lalu JENUH mendekati 1.
     * Hasil = 1 - k/(k+pull) sehingga tarikan sepanjang apa pun tidak pernah
     * melampaui batas — konten tidak bisa "ditarik lepas" dari layar.
     */
    fun rubber(pullPx: Float, kPx: Float): Float {
        if (pullPx <= 0f || kPx <= 0f) return 0f
        return 1f - kPx / (kPx + pullPx)
    }

    /**
     * Regangan (fraksi tinggi) untuk tarikan sejauh [pullPx] piksel.
     * 0 di awal, monoton naik, selalu di bawah [STRETCH_MAX].
     */
    fun stretchScale(pullPx: Float, density: Float): Float {
        if (density <= 0f) return 0f
        return STRETCH_MAX * rubber(pullPx, STRETCH_DAMP_DP * density)
    }

    /** Geser konten (piksel) mengikuti jari; juga jenuh di [STRETCH_SHIFT_DP]. */
    fun stretchShift(pullPx: Float, density: Float): Float {
        if (density <= 0f) return 0f
        return STRETCH_SHIFT_DP * density * rubber(pullPx, STRETCH_DAMP_DP * density)
    }

    /** Kurva smoothstep 0..1 (turunan halus di kedua ujung) untuk penyusutan header. */
    fun smooth(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }
}
