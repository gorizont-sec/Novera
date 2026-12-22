package com.novera.app.util

import com.novera.app.data.MusicTrack
import java.text.Normalizer

/**
 * MusicSearchRank (v0.9.29) — peringkat hasil pencarian internet yang murni (tanpa
 * Android) sehingga bisa diuji JVM.
 *
 * Masalah nyata di perangkat: hasil "Lagu" didominasi rekaman pengucapan kamus
 * Wikimedia Commons (`LL-Q150…`, `En-us-…`) dan podcast panjang, sehingga lagu
 * sebenarnya (Audius/Apple/Deezer) terdorong ke bawah.
 *
 * Aturan:
 * 1. Kecocokan judul/artis diutamakan (exact > prefix > contains > semua kata).
 * 2. Sumber musik nyata diberi bonus; Commons/arsip paling kecil.
 * 3. Pola rekaman kata/podcast/pidato diberi penalti besar.
 * 4. Durasi sangat panjang (kuliah/rapat) diberi penalti kecil.
 */
object MusicSearchRank {

    private val MARKS = Regex("\\p{M}+")
    private val NON_WORD = Regex("[^a-z0-9]+")

    /** Huruf kecil, tanpa aksen, tanpa tanda baca — "Montagem Nada" → "montagem nada". */
    fun norm(raw: String): String {
        val n = Normalizer.normalize(raw, Normalizer.Form.NFD)
        return n.replace(MARKS, "").lowercase().replace(NON_WORD, " ").trim()
    }

    private val SPOKEN = listOf(
        Regex("^ll q\\d"),                 // LL-Q150 (fra)-WikiLucas00
        Regex("^ll q"),                    // varian tanpa angka
        Regex("^en us "),                  // En-us-surface mount technology
        Regex("^en gb "),
        Regex("\\bpronunciation\\b"),
        Regex("\\bpronounce\\b"),
        Regex("\\bpodcast\\b"),
        Regex("\\bspoken (article|wikipedia|word)\\b"),
        Regex("\\bdictionary\\b"),
        Regex("\\bword list\\b"),
        Regex("\\binterview\\b"),
        Regex("^file \\d+")
    )

    /** Rekaman kata/podcast/pidato — bukan lagu. */
    fun isSpokenWord(track: MusicTrack): Boolean {
        val title = norm(track.title)
        return SPOKEN.any { it.containsMatchIn(title) }
    }

    private fun providerBonus(t: MusicTrack): Int {
        val p = (t.netProvider ?: "").lowercase()
        return when {
            p.contains("audius") -> 30       // lagu penuh legal
            p.contains("apple") || p.contains("deezer") -> 26
            p.contains("archive") -> 12
            p.contains("radio") -> 8
            p.contains("brainz") -> 5
            p.contains("commons") -> 0       // paling rawan rekaman kata
            p.isEmpty() -> 5                  // lokal
            else -> 10
        }
    }

    /** Skor relevansi; makin besar makin atas. Deterministik dan stabil. */
    fun score(t: MusicTrack, query: String): Int {
        val q = norm(query)
        if (q.isEmpty()) return 0
        val title = norm(t.title)
        val artist = norm(t.netArtist ?: "")
        var s = providerBonus(t)

        when {
            title == q -> s += 100
            title.startsWith(q) -> s += 70
            title.contains(q) -> s += 45
            q.split(' ').all { it.isNotBlank() && title.contains(it) } -> s += 35
        }
        if (artist.contains(q)) s += 15
        if (isSpokenWord(t)) s -= 120
        if (t.durationSec >= 20 * 60) s -= 45
        else if (t.durationSec >= 8 * 60) s -= 12
        return s
    }

    /** Urutkan hasil (stabil: skor sama mempertahankan urutan sumber). */
    fun rank(tracks: List<MusicTrack>, query: String): List<MusicTrack> =
        tracks.sortedByDescending { score(it, query) }
}
