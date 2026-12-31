package com.novera.app.util

/**
 * NotificationDedupeStore (v0.9.39) — satu sumber kebenaran dedupe & anti-spam
 * untuk KETIGA jalur notifikasi (WorkManager, AlarmManager, FCM).
 *
 * Kunci terstruktur (lihat [DedupeKeys]):
 * - `holiday:<key>:<year>`   perayaan tahunan — sekali per tahun
 * - `ramadan:<phase>:<date>`  per hari per fase (puasa / buka)
 * - `miss_you:<bucket>:<day>` sekali per bucket per "hari terakhir dibuka"
 * - `update:<version_tag>`    sekali per versi rilis
 * - `fcm:<notif_id>`          sekali per id pesan FCM
 * - `tip:<date>`              tips menulis, sekali per hari
 *
 * Anti-spam: [canSendAuto] membatasi notifikasi OTOMATIS (bukan FCM) menjadi
 * satu per [AUTO_WINDOW_MS] (6 jam) — kecuali dipanggil dengan `force=true`
 * untuk perayaan prioritas tertinggi (Idul Fitri/Adha) yang tidak boleh hilang.
 *
 * Implementasi Android: [PrefDedupeStore] (SharedPreferences). Implementasi tes:
 * [InMemoryDedupeStore]. Berkas pref sengaja sama dengan `GreetingPrefs` lama
 * (`novera_greetings` / `sent_keys`) supaya riwayat dedupe v0.9.38 tetap dihormati.
 */
interface DedupeStore {
    fun isSent(key: String): Boolean
    fun markSent(key: String)
    fun lastAutoSentMs(): Long
    fun markAutoSent(nowMs: Long)
}

/** Murni: bentuk kunci dedupe dari domain Novera. */
object DedupeKeys {
    const val HOLIDAY = "holiday"; const val RAMADAN = "ramadan"; const val MISS = "miss_you"
    const val UPDATE = "update"; const val FCM = "fcm"; const val TIP = "tip"

    fun holiday(key: String, year: Int) = "$HOLIDAY:$key:$year"
    fun ramadan(phase: String, isoDate: String) = "$RAMADAN:$phase:$isoDate"
    fun missYou(bucket: Int, lastOpenDay: Long) = "$MISS:$bucket:$lastOpenDay"
    fun update(versionTag: String) = "$UPDATE:${versionTag.trim().removePrefix("v")}"
    fun fcm(notifId: String) = "$FCM:$notifId"
    fun tip(isoDate: String) = "$TIP:$isoDate"

    /** Kunci dedupe untuk sebuah [Greeting] (mengikuti aturan di atas). */
    fun forGreeting(g: Greeting, year: Int, lastOpenDay: Long): String = when {
        g.key.startsWith("miss-") -> {
            val bucket = g.key.removePrefix("miss-").toIntOrNull() ?: 0
            missYou(bucket, lastOpenDay)
        }
        g.key.startsWith("ramadan-puasa-") -> ramadan("puasa", g.key.removePrefix("ramadan-puasa-"))
        g.key.startsWith("ramadan-buka-") -> ramadan("buka", g.key.removePrefix("ramadan-buka-"))
        g.key.startsWith("tip-") -> tip(g.key.removePrefix("tip-"))
        else -> holiday(g.key, year)
    }
}

/** Implementasi SharedPreferences (Android). */
class PrefDedupeStore(private val ctx: android.content.Context) : DedupeStore {
    private val sp get() = ctx.applicationContext.getSharedPreferences("novera_greetings", android.content.Context.MODE_PRIVATE)
    @Synchronized override fun isSent(key: String): Boolean =
        sp.getStringSet("sent_keys", emptySet())!!.contains(key)
    @Synchronized override fun markSent(key: String) {
        val set = (sp.getStringSet("sent_keys", emptySet()) ?: emptySet()).toMutableSet()
        set.add(key)
        sp.edit().putStringSet("sent_keys", set.toList().takeLast(300).toSet()).apply()
    }
    override fun lastAutoSentMs(): Long = sp.getLong("last_auto_ms", 0L)
    override fun markAutoSent(nowMs: Long) { sp.edit().putLong("last_auto_ms", nowMs).apply() }
}

/** Implementasi memori untuk tes. */
class InMemoryDedupeStore : DedupeStore {
    val sent = mutableSetOf<String>()
    var lastAuto = 0L
    override fun isSent(key: String) = key in sent
    override fun markSent(key: String) { sent += key }
    override fun lastAutoSentMs() = lastAuto
    override fun markAutoSent(nowMs: Long) { lastAuto = nowMs }
}

/** Akses rate-limit bersama dari jalur yang sudah memegang Context (dipakai GreetingPrefsFacade). */
object NotificationDedupeStoreBridge {
    fun lastAutoSentMs(ctx: android.content.Context): Long = PrefDedupeStore(ctx).lastAutoSentMs()
    fun markAutoSent(ctx: android.content.Context, nowMs: Long) = PrefDedupeStore(ctx).markAutoSent(nowMs)
}

/** Aturan rate-limit & prioritas (murni). */
object NotificationPolicy {
    const val AUTO_WINDOW_MS = 6L * 60L * 60L * 1000L

    /** Peringkat prioritas: Idul Fitri > Idul Adha > Ramadan > Hari Besar Lain > Update > Kerinduan > Tips. */
    fun rank(key: String): Int = when {
        key.startsWith("eidfitr-") -> 100
        key.startsWith("eidadha-") -> 90
        key.startsWith("ramadan-") -> 80
        key.startsWith("miss-") -> 50
        key.startsWith("tip-") -> 40
        key.startsWith("update-") -> 60
        else -> 70
    }

    /** Perayaan yang tetap dikirim walau rate-limit tercapai (tidak boleh hilang). */
    fun isCritical(key: String) = rank(key) >= 90

    /** Dari kandidat yang masih boleh dikirim, ambil peringkat tertinggi (satu saja per sesi). */
    fun <T> pickHighest(candidates: List<T>, keyOf: (T) -> String): T? =
        candidates.maxByOrNull { rank(keyOf(it)) }
}
