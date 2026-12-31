package com.novera.app.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.Instant
import java.time.ZoneId

/**
 * AlarmReceiver (v0.9.39) — alarm berbunyi → jalankan dispatcher (sapaan hari spesial
 * + kerinduan/tips pada jam wajar) → jadwalkan alarm berikutnya (rantai).
 * Tidak dibuka oleh aplikasi; selalu menutup dengan reschedule agar rantai tidak putus.
 */
class AlarmReceiver : BroadcastReceiver() {
    companion object { const val ACTION_GREETING_ALARM = "com.novera.app.GREETING_ALARM" }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_GREETING_ALARM) return
        val ctx = context.applicationContext
        runCatching {
            val nowMs = System.currentTimeMillis()
            val now = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
            val date = now.toLocalDate()
            val hijri = runCatching { HijriDates.from(date) }.getOrNull()
            val special = GreetingEngine.forDate(date, hijri, now.hour, date.year) ?: GreetingEngine.imlek(date)
            val days = GreetingPrefs.daysSinceOpen(ctx, nowMs)
            val candidates = mutableListOf<Greeting>()
            special?.let { candidates += it }
            if (special == null) {
                GreetingEngine.nudgeFor(days, date.year)?.let { candidates += it }
                if (candidates.isEmpty()) GreetingEngine.tipFor(date)?.let { candidates += it }
            }
            NotificationDispatcher.dispatchAuto(ctx, candidates, nowMs, days, date.year)
        }
        AlarmScheduler.scheduleNext(ctx)
    }
}
