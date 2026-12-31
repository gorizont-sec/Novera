package com.novera.app.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.ZoneId

/**
 * AlarmScheduler (v0.9.39) — lapis 2: alarm tepat waktu TANPA izin exact.
 * `setAndAllowWhileIdle` (API 23+) membangunkan perangkat pada jendela ±15 menit
 * tanpa `SCHEDULE_EXACT_ALARM`/`USE_EXACT_ALARM` — aman di Android 12–16.
 * Waktu berikutnya dihitung [AlarmPlanner] (murni). Rantai alarm:
 * AlarmReceiver → dispatcher → scheduleNext lagi.
 */
object AlarmScheduler {
    const val REQUEST_CODE = 7301

    fun scheduleNext(context: Context, nowMs: Long = System.currentTimeMillis()): Long {
        val at = AlarmPlanner.nextTrigger(nowMs, ZoneId.systemDefault(), { d -> HijriDates.from(d) }, NoveraNotifications.quietHours(context))
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return at
        val pi = pendingIntent(context)
        runCatching { am.cancel(pi) }   // tanggal/zona berubah → alarm lama dibatalkan aman
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, at, pi)
            }
        }
        return at
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { am.cancel(pendingIntent(context)) }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_GREETING_ALARM)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags)
    }
}
