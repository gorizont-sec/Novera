package com.novera.app.util

/**
 * FcmPayload (v0.9.39) — hasil parser payload FCM (murni, tidak pernah melempar).
 * Field opsional dari data message: `notif_id`, `category`, `title`, `body`,
 * `icon_key`, `version_tag`, `deep_link`, `silent_if_same_version`, `urgent`.
 */
data class FcmPayload(
    val notifId: String,
    val category: String,
    val title: String,
    val body: String,
    val icon: GreetingIcon,
    val versionTag: String,
    val deepLink: String,
    val silentIfSameVersion: Boolean,
    val urgent: Boolean
) {
    val isUpdate: Boolean get() = category.equals("update", ignoreCase = true)
}

object FcmPayloadParser {
    const val CATEGORY_UPDATE = "update"
    const val CATEGORY_GREETING = "greeting"
    const val CATEGORY_ANNOUNCEMENT = "announcement"
    const val CATEGORY_REMINDER = "reminder"

    /**
     * Parse peta data (boleh null/kosong) + fallback judul/isi dari notification message.
     * Mengembalikan `null` bila tidak ada judul DAN isi sama sekali (tidak ada yang bisa ditampilkan).
     */
    fun parse(data: Map<String, String>?, fallbackTitle: String? = null, fallbackBody: String? = null): FcmPayload? {
        val d = data ?: emptyMap()
        fun s(k: String) = d[k]?.trim().orEmpty()
        val title = s("title").ifEmpty { fallbackTitle?.trim().orEmpty() }
        val body = s("body").ifEmpty { fallbackBody?.trim().orEmpty() }
        if (title.isEmpty() && body.isEmpty()) return null
        val category = s("category").ifEmpty { if (s("version_tag").isNotEmpty()) CATEGORY_UPDATE else CATEGORY_ANNOUNCEMENT }
        return FcmPayload(
            notifId = s("notif_id").ifEmpty { "auto-${(title + body).hashCode().toUInt()}" },
            category = category,
            title = title,
            body = body,
            icon = parseIcon(s("icon_key")),
            versionTag = UpdateNotificationFilter.normalizeTag(s("version_tag")),
            deepLink = s("deep_link"),
            silentIfSameVersion = s("silent_if_same_version").equals("true", ignoreCase = true),
            urgent = s("urgent").equals("true", ignoreCase = true)
        )
    }

    fun parseIcon(key: String): GreetingIcon = when (key.lowercase()) {
        "party" -> GreetingIcon.PARTY
        "tree", "christmas" -> GreetingIcon.TREE
        "crescent", "ramadan" -> GreetingIcon.CRESCENT
        "mosque", "eid" -> GreetingIcon.MOSQUE
        "flag" -> GreetingIcon.FLAG
        "star" -> GreetingIcon.STAR
        "heart" -> GreetingIcon.HEART
        "book" -> GreetingIcon.BOOK
        "spark", "" -> GreetingIcon.SPARK
        else -> GreetingIcon.SPARK
    }

    /** Pesan update basi (versi ≤ terpasang) tidak boleh ditampilkan bila silent_if_same_version. */
    fun shouldShow(p: FcmPayload, currentVersion: String): Boolean {
        if (p.isUpdate && p.silentIfSameVersion && p.versionTag.isNotEmpty()) {
            return UpdateVersions.isNewer(currentVersion, p.versionTag)
        }
        return true
    }
}
