package com.novera.app.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * BootAndUpdateReceiver (v0.9.39) — membuat notifikasi tetap hidup tanpa membuka Novera:
 * BOOT_COMPLETED (HP restart), MY_PACKAGE_REPLACED (aplikasi baru diperbarui),
 * TIMEZONE_CHANGED & TIME_SET (tanggal/zona berubah) → jadwalkan ulang seluruh alarm
 * (alarm lama dibatalkan lebih dulu oleh AlarmScheduler) + pastikan GreetingWorker aktif.
 */
class BootAndUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED -> {
                val ctx = context.applicationContext
                runCatching { AlarmScheduler.scheduleNext(ctx) }
                runCatching { GreetingScheduler.ensure(ctx) }
            }
        }
    }
}
