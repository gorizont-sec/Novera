package com.novera.app.util

import android.content.Context
import java.time.LocalDate

/**
 * GreetingRunner (v0.9.39) — mengumpulkan kandidat sapaan untuk satu putaran
 * (hari spesial / kerinduan / tips) lalu menyerahkannya ke [NotificationDispatcher]
 * (satu jalur keputusan). Dipisah dari Worker agar dapat diuji tanpa WorkManager.
 * Mengembalikan daftar kunci sapaan yang benar-benar dikirim.
 *
 * [includeTips] false secara default (hanya Worker yang mengaktifkan) agar kerinduan
 * tidak "bersaing" dengan tips pada jalur AlarmManager.
 */
object GreetingRunner {

    fun checkAndPost(
        context: Context,
        date: LocalDate,
        hour: Int,
        nowMs: Long,
        hijri: HijriDate? = runCatching { HijriDates.from(date) }.getOrNull(),
        post: (Context, Greeting) -> Unit = { c, g -> NoveraNotifications.greeting(c, g) },
        canPost: (Context) -> Boolean = { NoveraNotifications.canPost(it) && NoveraNotifications.infoEnabled(it) },
        prefs: GreetingPrefsFacade = GreetingPrefsFacade.DEFAULT,
        includeTips: Boolean = false
    ): List<String> {
        if (!canPost(context)) return emptyList()
        val special = GreetingEngine.forDate(date, hijri, hour) ?: GreetingEngine.imlek(date)
        val candidates = mutableListOf<Greeting>()
        special?.let { candidates += it }
        if (special == null) {
            val days = prefs.daysSinceOpen(context, nowMs)
            val nudge = GreetingEngine.nudgeFor(days, date.year)
            if (nudge != null && prefs.canNudge(context, nowMs)) candidates += nudge
            if (nudge == null && includeTips) GreetingEngine.tipFor(date)?.let { candidates += it }
        }
        if (candidates.isEmpty()) return emptyList()
        // Prioritas: satu sapaan saja per putaran; kerinduan tidak dikirim di hari spesial.
        val g = NotificationPolicy.pickHighest(candidates) { it.key } ?: return emptyList()
        val dedupeKey = DedupeKeys.forGreeting(g, date.year, prefs.lastOpenDay(context, nowMs))
        if (prefs.isSent(context, dedupeKey)) return emptyList()
        // Jam tenang: lewati kecuali perayaan penting (Idul Fitri/Adha/Tahun Baru 00:00).
        val quiet = if (canQuiet(context)) NoveraNotifications.quietHours(context) else QuietHours.DEFAULT.copy(enabled = false)
        if (quiet.isQuiet(hour) && !NotificationPolicy.isCritical(g.key) && !g.key.startsWith("newyear")) return emptyList()
        // Rate-limit: maksimal 1 sapaan otomatis per 6 jam, kecuali perayaan penting
        // (pengiriman pertama — lastAuto masih 0 — selalu boleh).
        val lastAuto = prefs.lastAutoSentMs(context)
        if (lastAuto > 0L && !NotificationPolicy.isCritical(g.key) && nowMs - lastAuto < NotificationPolicy.AUTO_WINDOW_MS) return emptyList()
        post(context, g)
        prefs.markSent(context, dedupeKey)
        prefs.markAutoSent(context, nowMs)
        return listOf(g.key)
    }

    /** Jalur tes menyuntik `canPost`; pengaturan jam tenang dibaca hanya bila tersedia (bukan tes). */
    private fun canQuiet(context: Context): Boolean = runCatching { NoveraNotifications.quietHours(context); true }.getOrDefault(false)
}

/** Lapisan tipis atas [GreetingPrefs] agar runner dapat diuji dengan implementasi palsu. */
interface GreetingPrefsFacade {
    fun isSent(ctx: Context, key: String): Boolean
    fun markSent(ctx: Context, key: String)
    fun daysSinceOpen(ctx: Context, nowMs: Long): Long
    fun canNudge(ctx: Context, nowMs: Long): Boolean
    fun markNudged(ctx: Context, nowMs: Long)
    /** v0.9.39: hari (epoch/86_400_000) terakhir aplikasi dibuka — untuk kunci `miss_you:<bucket>:<day>`. */
    fun lastOpenDay(ctx: Context, nowMs: Long): Long = 0L
    fun lastAutoSentMs(ctx: Context): Long = 0L
    fun markAutoSent(ctx: Context, nowMs: Long) {}

    companion object {
        val DEFAULT: GreetingPrefsFacade = object : GreetingPrefsFacade {
            override fun isSent(ctx: Context, key: String) = GreetingPrefs.isSent(ctx, key)
            override fun markSent(ctx: Context, key: String) = GreetingPrefs.markSent(ctx, key)
            override fun daysSinceOpen(ctx: Context, nowMs: Long) = GreetingPrefs.daysSinceOpen(ctx, nowMs)
            override fun canNudge(ctx: Context, nowMs: Long) = GreetingPrefs.canNudge(ctx, nowMs)
            override fun markNudged(ctx: Context, nowMs: Long) = GreetingPrefs.markNudged(ctx, nowMs)
            override fun lastOpenDay(ctx: Context, nowMs: Long) = GreetingPrefs.lastOpenMs(ctx) / 86_400_000L
            override fun lastAutoSentMs(ctx: Context) = com.novera.app.util.NotificationDedupeStoreBridge.lastAutoSentMs(ctx)
            override fun markAutoSent(ctx: Context, nowMs: Long) = com.novera.app.util.NotificationDedupeStoreBridge.markAutoSent(ctx, nowMs)
        }
    }
}
