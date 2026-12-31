package com.novera.app.util

import android.content.Context

/**
 * NotificationDispatcher (v0.9.39) — SATU jalur pengiriman untuk semua notifikasi
 * Novera (WorkManager, AlarmManager, FCM). Urutan keputusan:
 *   izin sistem → saklar kategori → jam tenang (kecuali Tahun Baru 00:00 / FCM urgent)
 *   → prioritas (satu per sesi) → dedupe terpusat → rate-limit → kirim → catat.
 * Setiap fungsi mengembalikan kunci dedupe yang benar-benar dikirim (null bila dilewati).
 */
object NotificationDispatcher {

    enum class Source { WORKER, ALARM, FCM, TEST }

    fun dispatchAuto(
        context: Context,
        candidates: List<Greeting>,
        nowMs: Long,
        lastOpenDay: Long,
        year: Int,
        store: DedupeStore = PrefDedupeStore(context)
    ): String? {
        if (candidates.isEmpty() || !NoveraNotifications.canPost(context)) return null
        val hour = java.time.Instant.ofEpochMilli(nowMs).atZone(java.time.ZoneId.systemDefault()).hour
        val quiet = NoveraNotifications.quietHours(context)
        val isNewYearMidnight = hour == AlarmPlanner.NEW_YEAR_HOUR && quiet.isQuiet(hour)
        val allowed = candidates.filter { g ->
            val on = when {
                g.key.startsWith("miss-") || g.key.startsWith("tip-") -> NoveraNotifications.remindersEnabled(context)
                g.key.startsWith("update-") -> NoveraNotifications.updatesEnabled(context)
                else -> NoveraNotifications.greetingsEnabled(context)
            }
            on && (!quiet.isQuiet(hour) || isNewYearMidnight || g.key.startsWith("eidfitr-"))
        }
        if (allowed.isEmpty()) return null
        val g = NotificationPolicy.pickHighest(allowed) { it.key } ?: return null
        val dk = DedupeKeys.forGreeting(g, year, lastOpenDay)
        if (store.isSent(dk)) return null
        if (!NotificationPolicy.isCritical(g.key) && nowMs - store.lastAutoSentMs() < NotificationPolicy.AUTO_WINDOW_MS) return null
        NoveraNotifications.greeting(context, g)
        store.markSent(dk)
        store.markAutoSent(nowMs)
        return g.key
    }

    /** Notifikasi "Update tersedia" — dedupe per tag, saklar Update, tombol Lihat Update. */
    fun dispatchUpdate(
        context: Context,
        versionTag: String,
        summary: String,
        nowMs: Long,
        store: DedupeStore = PrefDedupeStore(context)
    ): Boolean {
        if (!NoveraNotifications.canPost(context) || !NoveraNotifications.updatesEnabled(context)) return false
        val dk = DedupeKeys.update(versionTag)
        if (store.isSent(dk)) return false
        NoveraNotifications.updateAvailable(context, UpdateNotificationFilter.normalizeTag(versionTag), summary)
        store.markSent(dk)
        return true
    }

    /** Pesan FCM — dedupe per notif_id, saklar per kategori, quiet hours kecuali urgent. */
    fun dispatchFcm(
        context: Context,
        p: FcmPayload,
        nowMs: Long,
        store: DedupeStore = PrefDedupeStore(context)
    ): Boolean {
        if (!NoveraNotifications.canPost(context)) return false
        if (!FcmPayloadParser.shouldShow(p, com.novera.app.BuildConfig.VERSION_NAME)) return false
        val on = when (p.category.lowercase()) {
            FcmPayloadParser.CATEGORY_UPDATE -> NoveraNotifications.updatesEnabled(context)
            FcmPayloadParser.CATEGORY_GREETING -> NoveraNotifications.greetingsEnabled(context)
            FcmPayloadParser.CATEGORY_REMINDER -> NoveraNotifications.remindersEnabled(context)
            else -> NoveraNotifications.announcementsEnabled(context)
        }
        if (!on) return false
        val hour = java.time.Instant.ofEpochMilli(nowMs).atZone(java.time.ZoneId.systemDefault()).hour
        if (!p.urgent && NoveraNotifications.quietHours(context).isQuiet(hour)) return false
        val dk = DedupeKeys.fcm(p.notifId)
        if (store.isSent(dk)) return false
        NoveraNotifications.announcement(context, p)
        store.markSent(dk)
        return true
    }
}
