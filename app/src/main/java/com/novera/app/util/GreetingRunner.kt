package com.novera.app.util

import android.content.Context
import java.time.LocalDate

/**
 * Orkestrasi sapaan (dipisah dari Worker agar bisa dites tanpa WorkManager).
 * Mengembalikan daftar kunci yang benar-benar dikirim (untuk diuji).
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
        prefs: GreetingPrefsFacade = GreetingPrefsFacade.DEFAULT
    ): List<String> {
        if (!canPost(context)) return emptyList()
        val sent = mutableListOf<String>()
        // 1) Hari spesial (Masehi + Hijriah). Imlek dicek terpisah karena butuh kalender Cina.
        val special = GreetingEngine.forDate(date, hijri, hour) ?: GreetingEngine.imlek(date)
        if (special != null && !prefs.isSent(context, special.key)) {
            post(context, special)
            prefs.markSent(context, special.key)
            sent += special.key
        }
        // 2) Kerinduan bila lama tidak dibuka — tidak di hari spesial (jangan dua notifikasi sekaligus).
        if (special == null) {
            val days = prefs.daysSinceOpen(context, nowMs)
            val nudge = GreetingEngine.nudgeFor(days, date.year)
            if (nudge != null && !prefs.isSent(context, nudge.key) && prefs.canNudge(context, nowMs)) {
                post(context, nudge)
                prefs.markSent(context, nudge.key)
                prefs.markNudged(context, nowMs)
                sent += nudge.key
            }
        }
        return sent
    }
}

/** Lapisan tipis atas [GreetingPrefs] agar runner dapat diuji dengan implementasi palsu. */
interface GreetingPrefsFacade {
    fun isSent(ctx: Context, key: String): Boolean
    fun markSent(ctx: Context, key: String)
    fun daysSinceOpen(ctx: Context, nowMs: Long): Long
    fun canNudge(ctx: Context, nowMs: Long): Boolean
    fun markNudged(ctx: Context, nowMs: Long)

    companion object {
        val DEFAULT: GreetingPrefsFacade = object : GreetingPrefsFacade {
            override fun isSent(ctx: Context, key: String) = GreetingPrefs.isSent(ctx, key)
            override fun markSent(ctx: Context, key: String) = GreetingPrefs.markSent(ctx, key)
            override fun daysSinceOpen(ctx: Context, nowMs: Long) = GreetingPrefs.daysSinceOpen(ctx, nowMs)
            override fun canNudge(ctx: Context, nowMs: Long) = GreetingPrefs.canNudge(ctx, nowMs)
            override fun markNudged(ctx: Context, nowMs: Long) = GreetingPrefs.markNudged(ctx, nowMs)
        }
    }
}
