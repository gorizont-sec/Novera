package com.novera.app.util

/**
 * UpdateNotificationFilter (v0.9.39) — murni: memutuskan apakah tag rilis dari
 * GitHub/FCM layak menjadi notifikasi "Update tersedia".
 * - `v0.9.39` > `0.9.38` → ya; `0.9.38` vs `0.9.38` → tidak (dedupe per tag).
 * - Memakai [UpdateVersions.isNewer] yang sudah teruji (prefiks v, segmen numerik).
 */
object UpdateNotificationFilter {
    fun normalizeTag(raw: String): String = raw.trim().removePrefix("v").removePrefix("V")

    fun shouldNotify(currentVersion: String, latestTag: String): Boolean {
        val latest = normalizeTag(latestTag)
        if (latest.isEmpty()) return false
        return UpdateVersions.isNewer(currentVersion, latest)
    }

    /** Ringkasan singkat untuk isi notifikasi (baris pertama yang bukan heading Markdown, maks 120 karakter). */
    fun shortSummary(notes: String): String {
        val first = notes.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("<!--") }
            ?.removePrefix("- ")?.removePrefix("* ")?.trim()
            ?: return ""
        return if (first.length > 120) first.take(117).trimEnd() + "…" else first
    }
}
