package com.novera.app.data

/**
 * Model domain Novera (prototype UI).
 * HIERARKI: Series -> Volume -> Season (opsional) -> Prolog / Arc -> Bab / Epilog.
 * Catatan integrasi (Claude): model ini akan dipetakan ke entitas database offline-first.
 */
enum class ChKind { PROLOG, BAB, EPILOG }

data class Series(
    val id: String, var title: String, var genre: List<String>, var tags: List<String>,
    var desc: String, var status: String, var lang: String,
    var created: String, var updated: String,
    var volOrder: MutableList<String>, var cover: Int
)

data class Volume(
    val id: String, val seriesId: String, var no: Int, var title: String,
    var synopsis: String, var status: String, var useSeason: Boolean,
    var seasonOrder: MutableList<String>, var cover: Int,
    var created: String, var updated: String
)

data class Season(
    val id: String, val volId: String, var no: Int, var title: String,
    var summary: String, var status: String, var arcOrder: MutableList<String>
)

data class Arc(
    val id: String, val seasonId: String?, var no: Int, var title: String,
    var summary: String, var goal: String, var period: String, var status: String,
    val chars: List<String>, val locs: List<String>, var notes: String,
    /** Volume pemilik Arc. Null hanya pada data demo lama; data Room selalu terisi. */
    val volumeId: String? = null
)

data class Chapter(
    val id: String, val volId: String, var seasonId: String?, var arcId: String?,
    val kind: ChKind, var no: Int?, var title: String, var synopsis: String,
    var status: String, var words: Int, var created: String, var updated: String,
    var notes: String, var content: String
)

data class CharVersion(val id: String, val label: String, val age: Int, val appearance: String, val notes: String)

data class Character(
    val id: String, val seriesId: String, var name: String, var alias: String,
    var role: String, var status: String, var age: Int, var origin: String, var job: String,
    var appearance: String, var personality: String, var background: String,
    var goals: String, var skills: String,
    val relations: List<Pair<String, String>>, var notes: String,
    var portrait: Int, val versions: MutableList<CharVersion>
)

data class VolumeChar(val volId: String, val chId: String, var roleInVol: String, val verId: String?)

data class WorldEntry(
    val id: String, val cat: String, var name: String, var desc: String,
    val rel: List<String>, var notes: String
)

data class TimelineEvent(val id: String, val period: String, var name: String, var desc: String, val rel: List<String>)

data class Note(
    val id: String, var title: String, var body: String, val labels: List<String>,
    var pinned: Boolean, val rel: List<String>, var updated: String
)

data class ActivityItem(val icon: String, val text: String, val time: String, var unread: Boolean)

/** Riwayat (v0.9.23): satu baris perubahan nyata dari Room. */
data class HistoryItem(
    val id: String,
    val kind: String,      // chapter | note | series
    val title: String,
    val subtitle: String,
    val updatedAt: Long
)

/** Tempat Sampah (v0.9.23, +Catatan v0.9.24): satu Bab atau Catatan terhapus. */
data class TrashItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val deletedAt: Long,
    val kind: String = "chapter"
)
data class BackupEntry(val whenStr: String, val size: String, val type: String)

/** Penanda keadaan prototype — semua fitur nyata menunggu tahap engineering. */
object Flags {
    var freshMode = false      // mode pengguna baru (empty states)
    var offline = false        // simulasi offline
    var failLoad = false       // simulasi gagal memuat data demo
    var consentAccepted = false
    var loggedIn = false
    var theme = "dark"         // dark | light | system
}

/** Status backup (SIMULASI — Google Drive belum terintegrasi). */
object BackupState {
    var connected = false
    var auto = true
    var freqIdx = 0
    var wifiOnly = true
    var last = "4 Des 2026 · 21.10 (Simulasi)"
    var size = "4,2 MB (Simulasi)"
    val history = mutableListOf(
        BackupEntry("4 Des 2026 · 21.10", "4,2 MB", "Manual"),
        BackupEntry("3 Des 2026 · 21.10", "4,1 MB", "Otomatis (Simulasi)"),
        BackupEntry("2 Des 2026 · 21.10", "4,0 MB", "Otomatis (Simulasi)")
    )
}
