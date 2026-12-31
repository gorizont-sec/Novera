package com.novera.app.push

import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.novera.app.util.FcmPayloadParser
import com.novera.app.util.NotificationDispatcher

/**
 * NoveraFirebaseMessagingService (v0.9.39) — lapis 3: FCM Topics.
 * Hanya menerima data/notification message; SEMUA notifikasi dibangun oleh
 * [NotificationDispatcher] milik Novera (ikon vektor, warna, kanal, dedupe, quiet hours)
 * — bukan oleh payload FCM otomatis. Aman bila Firebase belum dikonfigurasi
 * (layanan ini tidak pernah dipanggil tanpa google-services.json).
 */
class NoveraFirebaseMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        val n = remoteMessage.notification
        val payload = FcmPayloadParser.parse(
            remoteMessage.data,
            n?.title, n?.body
        ) ?: return
        runCatching { NotificationDispatcher.dispatchFcm(applicationContext, payload, System.currentTimeMillis()) }
    }

    override fun onNewToken(token: String) {
        // Topic tidak butuh token tersimpan; cukup sinkronkan ulang langganan.
        runCatching { TopicSubscriber.sync(applicationContext) }
    }
}

/**
 * TopicSubscriber — langganan topic FCM mengikuti saklar Pengaturan Notifikasi.
 * Topic: `novera_all` (pengumuman umum), `novera_updates` (rilis), `novera_greetings`
 * (penetapan resmi/sidang isbat & sapaan mendadak). Tanpa Firebase → diam-diam no-op.
 */
object TopicSubscriber {
    const val TOPIC_ALL = "novera_all"
    const val TOPIC_UPDATES = "novera_updates"
    const val TOPIC_GREETINGS = "novera_greetings"

    /** true bila Firebase terkonfigurasi pada build & runtime ini (google-services.json ada saat build). */
    fun isFirebaseAvailable(context: android.content.Context): Boolean =
        runCatching { FirebaseMessaging.getInstance(); true }.getOrDefault(false)

    fun sync(context: android.content.Context): Boolean {
        val app = context.applicationContext
        val fm = try {
            FirebaseMessaging.getInstance()
        } catch (e: Throwable) {
            return false   // Firebase belum dikonfigurasi (fork tanpa google-services.json)
        }
        val n = com.novera.app.util.NoveraNotifications
        runCatching {
            if (n.announcementsEnabled(app)) fm.subscribeToTopic(TOPIC_ALL) else fm.unsubscribeFromTopic(TOPIC_ALL)
            if (n.updatesEnabled(app)) fm.subscribeToTopic(TOPIC_UPDATES) else fm.unsubscribeFromTopic(TOPIC_UPDATES)
            if (n.greetingsEnabled(app)) fm.subscribeToTopic(TOPIC_GREETINGS) else fm.unsubscribeFromTopic(TOPIC_GREETINGS)
        }.onFailure { return false }
        return true
    }
}
