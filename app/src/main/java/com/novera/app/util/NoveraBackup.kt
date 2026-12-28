package com.novera.app.util

import com.novera.app.data.db.entity.ArcEntity
import com.novera.app.data.db.entity.ChapterEntity
import com.novera.app.data.db.entity.CharacterEntity
import com.novera.app.data.db.entity.NoteEntity
import com.novera.app.data.db.entity.SeasonEntity
import com.novera.app.data.db.entity.SeriesEntity
import com.novera.app.data.db.entity.TimelineEventEntity
import com.novera.app.data.db.entity.VolumeEntity
import com.novera.app.data.db.entity.VolumeRosterEntity
import com.novera.app.data.db.entity.WorldEntryEntity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * NoveraBackup (v0.9.35) — format arsip cadangan ZIP Novera yang lossless,
 * rapi dibaca manusia (ZArchiver / penjelajah PC), dan 100% bisa dipulihkan.
 *
 * Nama berkas: `NoveraBackup_YYYYMMDD_HHmmss_auto.zip` / `..._manual.zip`.
 * Struktur dalam ZIP:
 * ```
 * novera_manifest.json
 * Series_01_<Judul>/
 *   Sampul.jpg · Genre.txt · Pendahuluan.txt
 *   INFO_KARAKTER/<Nama>.txt (+ .jpg)
 *   WORLDBUILDING/<Kategori>/<Entri>.txt
 *   TIMELINE/timeline.json · NOTES/<Judul>.txt
 *   Vol_01_<Judul>/Season_01_<Judul>/Arc_01_<Judul>/01_<Bab>.txt
 * Catatan_Cepat/<Catatan>.txt
 * ```
 *
 * Seluruh logika di sini MURNI Kotlin (tanpa Android API) supaya bisa diuji di
 * JVM: penamaan, manifest JSON, susunan entri ZIP, dan pemulihan (dengan
 * fallback impor arsip lama bila `novera_manifest.json` tidak ada).
 */
object NoveraBackup {

    const val MANIFEST_NAME = "novera_manifest.json"
    const val ZIP_PREFIX = "NoveraBackup_"
    const val SCHEMA = 1

    // ------------------------------------------------------------- penamaan

    /** Format stempel waktu nama berkas — SELALU UTC supaya nama deterministik di perangkat zona waktu mana pun. */
    private fun stampFormat(): SimpleDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    /** Nama ZIP: `NoveraBackup_20261228_112530_manual.zip`. */
    fun backupName(epochMs: Long, mode: BackupPrefs.BackupMode): String {
        val stamp = stampFormat().format(Date(epochMs))
        val tag = if (mode == BackupPrefs.BackupMode.AUTO) "auto" else "manual"
        return "${ZIP_PREFIX}${stamp}_${tag}.zip"
    }

    /** Mode dari nama berkas; null bila bukan pola `NoveraBackup_*`. */
    fun modeOf(fileName: String): BackupPrefs.BackupMode? {
        if (!fileName.startsWith(ZIP_PREFIX) || !fileName.endsWith(".zip")) return null
        return when {
            fileName.endsWith("_auto.zip") -> BackupPrefs.BackupMode.AUTO
            fileName.endsWith("_manual.zip") -> BackupPrefs.BackupMode.MANUAL
            else -> null
        }
    }

    /** Epoch dari nama berkas; null bila pola waktu tidak cocok. Dibaca sebagai UTC (pasangan [backupName]). */
    fun epochOf(fileName: String): Long? {
        if (!fileName.startsWith(ZIP_PREFIX) || fileName.length < ZIP_PREFIX.length + 15) return null
        val stamp = fileName.substring(ZIP_PREFIX.length, ZIP_PREFIX.length + 15)
        return runCatching {
            stampFormat().apply { isLenient = false }.parse(stamp)?.time
        }.getOrNull()
    }

    /** Segmen nama berkas aman (Unicode dipertahankan; karakter ilegal dibuang). */
    fun clean(raw: String, fallback: String = NovelArchive.FALLBACK): String =
        NovelArchive.clean(raw, fallback)

    private fun n2(v: Int): String = String.format(Locale.ROOT, "%02d", v)

    fun seriesDir(index: Int, title: String): String = "Series_${n2(index)}_${clean(title)}"
    fun volumeDir(no: Int, title: String): String = "Vol_${n2(no)}_${clean(title)}"
    fun seasonDir(no: Int, title: String): String = "Season_${n2(no)}_${clean(title)}"
    fun arcDir(no: Int, title: String): String = "Arc_${n2(no)}_${clean(title)}"
    fun chapterFile(chapter: ChapterEntity): String = when (chapter.kind) {
        "PROLOG" -> "Prolog.txt"
        "EPILOG" -> "Epilog.txt"
        else -> {
            val no = chapter.number ?: 0
            if (no > 0) "${n2(no)}_${clean(chapter.title, "Bab ${n2(no)}")}.txt"
            else "${clean(chapter.title, "Bab")}.txt"
        }
    }

    // -------------------------------------------------------------- manifest

    data class Manifest(
        val createdAtMs: Long,
        val appVersion: String,
        val mode: String,
        val series: List<SeriesEntity>,
        val volumes: List<VolumeEntity>,
        val seasons: List<SeasonEntity>,
        val arcs: List<ArcEntity>,
        val chapters: List<ChapterEntity>,
        val characters: List<CharacterEntity>,
        val roster: List<VolumeRosterEntity>,
        val world: List<WorldEntryEntity>,
        val timeline: List<TimelineEventEntity>,
        val notes: List<NoteEntity>
    ) {
        fun counts(): Map<String, Int> = mapOf(
            "series" to series.size, "volumes" to volumes.size,
            "seasons" to seasons.size, "arcs" to arcs.size,
            "chapters" to chapters.size, "characters" to characters.size,
            "world" to world.size, "timeline" to timeline.size,
            "notes" to notes.size
        )

        val totalWords: Int get() = chapters.sumOf { it.wordCount }
    }

    private fun JSONArray?.stringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it).takeIf { v -> v.isNotBlank() } }
    }

    private fun listToJson(values: List<String>): JSONArray =
        JSONArray().apply { values.forEach { put(it) } }

    // ------------------------------------------------------ plan (isi ZIP)

    /** Satu berkas keluaran ZIP: isi teks ATAU gambar (bytes). */
    data class OutEntry(val path: String, val text: String? = null, val bytes: ByteArray? = null)

    /**
     * Susun SELURUH isi ZIP dari manifest + konten bab + gambar.
     * Murni fungsi — diuji di JVM (hierarki folder, .txt, .jpg, manifest).
     */
    fun planEntries(
        manifest: Manifest,
        chapterContent: Map<String, String>,
        coverImages: Map<String, ByteArray>,
        volumeCoverImages: Map<String, ByteArray>,
        portraitImages: Map<String, ByteArray>
    ): List<OutEntry> {
        val out = mutableListOf<OutEntry>()
        out += OutEntry(MANIFEST_NAME, text = buildManifestJson(manifest))

        val orderedSeries = manifest.series.sortedBy { clean(it.title).lowercase(Locale.ROOT) }
        orderedSeries.forEachIndexed { index, s ->
            val sDir = seriesDir(index + 1, s.title)
            coverImages[s.id]?.let { out += OutEntry("$sDir/Sampul.jpg", bytes = it) }
            out += OutEntry("$sDir/Genre.txt", text = genreText(s))
            out += OutEntry("$sDir/Pendahuluan.txt", text = s.description)

            // INFO_KARAKTER
            manifest.characters.filter { it.seriesId == s.id }.forEach { k ->
                out += OutEntry("$sDir/INFO_KARAKTER/${clean(k.name, "Karakter")}.txt", text = characterText(k))
                portraitImages[k.id]?.let {
                    out += OutEntry("$sDir/INFO_KARAKTER/${clean(k.name, "Karakter")}.jpg", bytes = it)
                }
            }

            // WORLDBUILDING — dikelompokkan per kategori
            manifest.world.filter { it.seriesId == s.id }.forEach { w ->
                val cat = clean(w.category.ifBlank { "Lainnya" }, "Lainnya")
                out += OutEntry("$sDir/WORLDBUILDING/$cat/${clean(w.name, "Entri")}.txt", text = worldText(w))
            }

            // TIMELINE
            val events = manifest.timeline.filter { it.seriesId == s.id }
            if (events.isNotEmpty()) {
                val arr = JSONArray()
                events.forEach { e ->
                    arr.put(JSONObject()
                        .put("period", e.period)
                        .put("name", e.name)
                        .put("description", e.description))
                }
                out += OutEntry("$sDir/TIMELINE/timeline.json", text = JSONObject().put("events", arr).toString(2))
            }

            // NOTES — catatan milik Series ini
            manifest.notes.filter { it.seriesId == s.id }.forEach { note ->
                out += OutEntry("$sDir/NOTES/${clean(note.title.ifBlank { "Catatan" }, "Catatan")}.txt", text = note.body)
            }

            // Vol → Season → Arc → Bab
            val volumes = manifest.volumes.filter { it.seriesId == s.id }.sortedBy { it.number }
            volumes.forEach { v ->
                val vDir = "$sDir/${volumeDir(v.number, v.title)}"
                volumeCoverImages[v.id]?.let { out += OutEntry("$vDir/Sampul.jpg", bytes = it) }

                val volChapters = manifest.chapters.filter { it.volumeId == v.id }
                val volArcs = manifest.arcs.filter { it.volumeId == v.id && it.seasonId == null }
                emitOrdered(out, volChapters.filter { it.seasonId == null }, volArcs, vDir)

                manifest.seasons.filter { it.volumeId == v.id }.sortedBy { it.number }.forEach { se ->
                    val seDir = "$vDir/${seasonDir(se.number, se.title)}"
                    // v0.9.35 (fix): kirim SEMUA bab Season ini (termasuk anggota Arc) —
                    // emitOrdered sendiri yang memilah bab lepas vs bab di dalam Arc.
                    val seChapters = volChapters.filter { it.seasonId == se.id }
                    val seArcs = manifest.arcs.filter { it.seasonId == se.id }
                    emitOrdered(out, seChapters, seArcs, seDir)
                }
            }
        }

        // Catatan_Cepat — catatan tanpa Series (ide cepat global)
        manifest.notes.filter { it.seriesId == null }.forEach { note ->
            out += OutEntry(
                "Catatan_Cepat/${clean(note.title.ifBlank { "Catatan" }, "Catatan")}.txt",
                text = note.body
            )
        }
        return out
    }

    /** Urutan baca: Prolog → Arc (berkas bab di dalamnya) → bab lepas → Epilog. */
    private fun emitOrdered(
        out: MutableList<OutEntry>,
        levelChapters: List<ChapterEntity>,
        arcs: List<ArcEntity>,
        dir: String
    ) {
        val order = { c: ChapterEntity -> when (c.kind) {
            "PROLOG" -> -1; "EPILOG" -> 9_999_999; else -> c.number ?: 0
        } }
        val loose = levelChapters.filter { it.arcId == null }
        loose.filter { it.kind != "EPILOG" }.sortedBy(order)
            .forEach { out += OutEntry("$dir/${chapterFile(it)}", text = it.content) }
        arcs.sortedBy { it.number }.forEach { a ->
            val aDir = "$dir/${arcDir(a.number, a.title)}"
            out += OutEntry("$aDir/INFO_ARC.txt", text = arcText(a))
            levelChapters.filter { it.arcId == a.id }.sortedBy(order)
                .forEach { out += OutEntry("$aDir/${chapterFile(it)}", text = it.content) }
        }
        loose.filter { it.kind == "EPILOG" }.sortedBy(order)
            .forEach { out += OutEntry("$dir/${chapterFile(it)}", text = it.content) }
    }

    private fun arcText(a: ArcEntity): String = buildString {
        append("Arc ${a.number} — ${a.title}\n")
        if (a.summary.isNotBlank()) append("\nRingkasan\n").append(a.summary).append('\n')
        if (a.goal.isNotBlank()) append("\nTujuan\n").append(a.goal).append('\n')
        if (a.period.isNotBlank()) append("\nPeriode\n").append(a.period).append('\n')
        if (a.status.isNotBlank()) append("\nStatus\n").append(a.status).append('\n')
        if (a.notes.isNotBlank()) append("\nCatatan\n").append(a.notes).append('\n')
    }

    // Fungsi util teks kecil
    private fun genreText(s: SeriesEntity): String = buildString {
        append("Genre: ").append(s.genresJson.let { decodeList(it).joinToString(", ").ifBlank { "-" } }).append('\n')
        append("Tag: ").append(s.tagsJson.let { decodeList(it).joinToString(", ").ifBlank { "-" } }).append('\n')
        append("Status: ").append(s.status).append('\n')
        append("Bahasa: ").append(s.language).append('\n')
    }

    private fun characterText(k: CharacterEntity): String = buildString {
        append("Nama: ").append(k.name).append('\n')
        if (k.alias.isNotBlank()) append("Alias: ").append(k.alias).append('\n')
        append("Peran: ").append(k.role).append('\n')
        append("Status: ").append(k.status).append('\n')
        if (k.age > 0) append("Usia: ").append(k.age).append('\n')
        if (k.origin.isNotBlank()) append("Asal: ").append(k.origin).append('\n')
        if (k.job.isNotBlank()) append("Pekerjaan: ").append(k.job).append('\n')
        if (k.appearance.isNotBlank()) append("\nPenampilan\n").append(k.appearance).append('\n')
        if (k.personality.isNotBlank()) append("\nKepribadian\n").append(k.personality).append('\n')
        if (k.background.isNotBlank()) append("\nLatar Belakang\n").append(k.background).append('\n')
        if (k.goals.isNotBlank()) append("\nTujuan\n").append(k.goals).append('\n')
        if (k.skills.isNotBlank()) append("\nKemampuan\n").append(k.skills).append('\n')
        if (k.notes.isNotBlank()) append("\nCatatan\n").append(k.notes).append('\n')
    }

    private fun worldText(w: WorldEntryEntity): String = buildString {
        append(w.description)
        if (w.notes.isNotBlank()) append("\n\nCatatan:\n").append(w.notes)
    }

    private fun decodeList(json: String): List<String> = runCatching {
        JSONArray(json).stringList()
    }.getOrDefault(emptyList())

    // -------------------------------------------------- manifest JSON (baca/tulis)

    fun buildManifestJson(m: Manifest): String {
        val root = JSONObject()
            .put("schema", SCHEMA)
            .put("appVersion", m.appVersion)
            .put("createdAt", m.createdAtMs)
            .put("mode", m.mode)

        val counts = JSONObject()
        m.counts().forEach { (k, v) -> counts.put(k, v) }
        root.put("counts", counts)
        root.put("totalWords", m.totalWords)

        root.put("series", JSONArray().apply {
            m.series.forEach { s ->
                put(JSONObject()
                    .put("id", s.id).put("ownerId", s.ownerId).put("title", s.title)
                    .put("description", s.description).put("status", s.status)
                    .put("language", s.language)
                    .put("genres", safeArray(s.genresJson))
                    .put("tags", safeArray(s.tagsJson))
                    .put("createdAt", s.createdAt).put("updatedAt", s.updatedAt))
            }
        })
        root.put("volumes", JSONArray().apply {
            m.volumes.forEach { v ->
                put(JSONObject()
                    .put("id", v.id).put("seriesId", v.seriesId).put("number", v.number)
                    .put("title", v.title).put("synopsis", v.synopsis).put("status", v.status)
                    .put("useSeason", v.useSeason)
                    .put("createdAt", v.createdAt).put("updatedAt", v.updatedAt))
            }
        })
        root.put("seasons", JSONArray().apply {
            m.seasons.forEach { s ->
                put(JSONObject()
                    .put("id", s.id).put("volumeId", s.volumeId).put("number", s.number)
                    .put("title", s.title).put("summary", s.summary).put("status", s.status))
            }
        })
        root.put("arcs", JSONArray().apply {
            m.arcs.forEach { a ->
                put(JSONObject()
                    .put("id", a.id).put("volumeId", a.volumeId).put("seasonId", a.seasonId ?: JSONObject.NULL)
                    .put("number", a.number).put("title", a.title).put("summary", a.summary)
                    .put("goal", a.goal).put("period", a.period).put("status", a.status)
                    .put("notes", a.notes))
            }
        })
        root.put("chapters", JSONArray().apply {
            m.chapters.forEach { c ->
                put(JSONObject()
                    .put("id", c.id).put("volumeId", c.volumeId)
                    .put("seasonId", c.seasonId ?: JSONObject.NULL)
                    .put("arcId", c.arcId ?: JSONObject.NULL)
                    .put("kind", c.kind).put("number", c.number ?: JSONObject.NULL)
                    .put("title", c.title).put("synopsis", c.synopsis).put("status", c.status)
                    .put("wordCount", c.wordCount).put("contentFormatVersion", c.contentFormatVersion)
                    .put("notes", c.notes)
                    .put("createdAt", c.createdAt).put("updatedAt", c.updatedAt))
            }
        })
        root.put("characters", JSONArray().apply {
            m.characters.forEach { k ->
                put(JSONObject()
                    .put("id", k.id).put("seriesId", k.seriesId).put("name", k.name)
                    .put("alias", k.alias).put("role", k.role).put("status", k.status)
                    .put("age", k.age).put("origin", k.origin).put("job", k.job)
                    .put("appearance", k.appearance).put("personality", k.personality)
                    .put("background", k.background).put("goals", k.goals)
                    .put("skills", k.skills).put("notes", k.notes))
            }
        })
        root.put("roster", JSONArray().apply {
            m.roster.forEach { r ->
                put(JSONObject()
                    .put("volumeId", r.volumeId).put("characterId", r.characterId)
                    .put("roleInVolume", r.roleInVolume))
            }
        })
        root.put("world", JSONArray().apply {
            m.world.forEach { w ->
                put(JSONObject()
                    .put("id", w.id).put("seriesId", w.seriesId).put("category", w.category)
                    .put("name", w.name).put("description", w.description).put("notes", w.notes))
            }
        })
        root.put("timeline", JSONArray().apply {
            m.timeline.forEach { t ->
                put(JSONObject()
                    .put("id", t.id).put("seriesId", t.seriesId).put("period", t.period)
                    .put("name", t.name).put("description", t.description))
            }
        })
        root.put("notes", JSONArray().apply {
            m.notes.forEach { n ->
                put(JSONObject()
                    .put("id", n.id).put("seriesId", n.seriesId ?: JSONObject.NULL)
                    .put("title", n.title).put("body", n.body).put("pinned", n.pinned)
                    .put("createdAt", n.createdAt).put("updatedAt", n.updatedAt))
            }
        })
        return root.toString(2)
    }

    private fun safeArray(json: String): JSONArray = runCatching { JSONArray(json) }.getOrDefault(JSONArray())

    // ------------------------------------------------------------- pemulihan

    /**
     * Hasil parsing cadangan untuk dipulihkan ke `NovelStore.restoreFull`.
     */
    data class RestorePayload(
        val series: List<SeriesEntity>,
        val volumes: List<VolumeEntity>,
        val seasons: List<SeasonEntity>,
        val arcs: List<ArcEntity>,
        val chapters: List<ChapterEntity>,
        val characters: List<CharacterEntity>,
        val roster: List<VolumeRosterEntity>,
        val world: List<WorldEntryEntity>,
        val timeline: List<TimelineEventEntity>,
        val notes: List<NoteEntity>,
        val chapterContent: Map<String, String>,
        val coverImages: Map<String, ByteArray>,
        val volumeCoverImages: Map<String, ByteArray>,
        val portraitImages: Map<String, ByteArray>,
        val fromManifest: Boolean
    ) {
        val itemCount: Int
            get() = series.size + volumes.size + seasons.size + arcs.size +
                chapters.size + characters.size + world.size + timeline.size + notes.size
    }

    /**
     * Baca seluruh entri ZIP (peta jalur → bytes) menjadi payload pemulihan.
     * Bila `novera_manifest.json` ada → jalur lossless penuh.
     * Bila TIDAK ada → fallback impor arsip lama (walk direktori, pola NovelArchive).
     * Entri rusak dibiarkan terlewat — pemulihan tidak pernah crash.
     */
    fun restorePayloadFrom(entries: Map<String, ByteArray>): RestorePayload? {
        val manifestBytes = entries.entries.firstOrNull {
            it.key.trimStart('/').equals(MANIFEST_NAME, ignoreCase = true)
        }?.value
        if (manifestBytes != null) {
            val payload = runCatching {
                manifestPayload(String(manifestBytes, Charsets.UTF_8), entries)
            }.getOrNull()
            if (payload != null) return payload
        }
        return legacyPayload(entries)
    }

    private fun textOf(entries: Map<String, ByteArray>, path: String): String? =
        entries[path]?.let { String(it, Charsets.UTF_8) }

    private fun manifestPayload(json: String, entries: Map<String, ByteArray>): RestorePayload? {
        val root = JSONObject(json)
        val series = mutableListOf<SeriesEntity>()
        val volumes = mutableListOf<VolumeEntity>()
        val seasons = mutableListOf<SeasonEntity>()
        val arcs = mutableListOf<ArcEntity>()
        val chapters = mutableListOf<ChapterEntity>()
        val characters = mutableListOf<CharacterEntity>()
        val roster = mutableListOf<VolumeRosterEntity>()
        val world = mutableListOf<WorldEntryEntity>()
        val timeline = mutableListOf<TimelineEventEntity>()
        val notes = mutableListOf<NoteEntity>()
        val chapterContent = HashMap<String, String>()
        val coverImages = HashMap<String, ByteArray>()
        val volumeCoverImages = HashMap<String, ByteArray>()
        val portraitImages = HashMap<String, ByteArray>()

        val seriesDirOf = HashMap<String, String>()  // id → dir
        val chapterDirOf = HashMap<String, String>() // id → dir file bab (tanpa nama berkas)

        root.optJSONArray("series")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = SeriesEntity(
                    id = id, ownerId = o.optString("ownerId", "local"),
                    title = o.optString("title", "Series ${i + 1}"),
                    description = o.optString("description"),
                    status = o.optString("status", "ide"),
                    language = o.optString("language", "Indonesia"),
                    genresJson = safeArrayToString(o.optJSONArray("genres")),
                    tagsJson = safeArrayToString(o.optJSONArray("tags")),
                    createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt"),
                    sortOrder = i
                )
                series += entity
                seriesDirOf[id] = seriesDir(i + 1, entity.title)
            }
        }
        root.optJSONArray("volumes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = VolumeEntity(
                    id = id, seriesId = o.optString("seriesId"),
                    number = o.optInt("number", 1), title = o.optString("title", "Volume"),
                    synopsis = o.optString("synopsis"), status = o.optString("status", "ide"),
                    useSeason = o.optBoolean("useSeason"),
                    createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt"),
                    sortOrder = o.optInt("number", 1) - 1
                )
                volumes += entity
                seriesDirOf[entity.seriesId]?.let { sDir ->
                    chapterDirOf[id] = "$sDir/${volumeDir(entity.number, entity.title)}"
                }
            }
        }
        root.optJSONArray("seasons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = SeasonEntity(
                    id = id, volumeId = o.optString("volumeId"),
                    number = o.optInt("number", 1), title = o.optString("title", "Season"),
                    summary = o.optString("summary"), status = o.optString("status", "ide")
                )
                seasons += entity
                chapterDirOf[entity.volumeId]?.let { vDir ->
                    chapterDirOf[id] = "$vDir/${seasonDir(entity.number, entity.title)}"
                }
            }
        }
        root.optJSONArray("arcs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = ArcEntity(
                    id = id, volumeId = o.optString("volumeId"),
                    seasonId = optStringOrNull(o, "seasonId"),
                    number = o.optInt("number", 1), title = o.optString("title", "Arc"),
                    summary = o.optString("summary"), goal = o.optString("goal"),
                    period = o.optString("period"), status = o.optString("status", "direncanakan"),
                    notes = o.optString("notes")
                )
                arcs += entity
                val parentDir = entity.seasonId?.let { chapterDirOf[it] } ?: chapterDirOf[entity.volumeId]
                parentDir?.let { chapterDirOf[id] = "$it/${arcDir(entity.number, entity.title)}" }
            }
        }
        root.optJSONArray("chapters")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = ChapterEntity(
                    id = id, volumeId = o.optString("volumeId"),
                    seasonId = optStringOrNull(o, "seasonId"),
                    arcId = optStringOrNull(o, "arcId"),
                    kind = o.optString("kind", "BAB"),
                    number = optIntOrNull(o, "number"),
                    title = o.optString("title", "Bab"),
                    synopsis = o.optString("synopsis"), status = o.optString("status", "ide"),
                    wordCount = o.optInt("wordCount"), contentFormatVersion = o.optInt("contentFormatVersion", 1),
                    notes = o.optString("notes"),
                    createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt")
                )
                chapters += entity
                // Isi naskah dibaca dari berkas .txt di dalam ZIP (lossless)
                val parentDir = entity.arcId?.let { chapterDirOf[it] }
                    ?: entity.seasonId?.let { chapterDirOf[it] }
                    ?: chapterDirOf[entity.volumeId]
                if (parentDir != null) {
                    val path = "$parentDir/${chapterFile(entity)}"
                    textOf(entries, path)?.let { chapterContent[id] = it }
                    // Fallback: cari satu-satunya berkas dengan akhiran sama (ZIP diganti nama)
                    if (!chapterContent.containsKey(id)) {
                        val suffix = "/${chapterFile(entity)}"
                        entries.entries.firstOrNull { it.key.endsWith(suffix) }
                            ?.let { chapterContent[id] = String(it.value, Charsets.UTF_8) }
                    }
                }
            }
        }
        root.optJSONArray("characters")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = CharacterEntity(
                    id = id, seriesId = o.optString("seriesId"),
                    name = o.optString("name", "Karakter"),
                    alias = o.optString("alias"), role = o.optString("role"),
                    status = o.optString("status", "aktif"), age = o.optInt("age"),
                    origin = o.optString("origin"), job = o.optString("job"),
                    appearance = o.optString("appearance"), personality = o.optString("personality"),
                    background = o.optString("background"), goals = o.optString("goals"),
                    skills = o.optString("skills"), notes = o.optString("notes")
                )
                characters += entity
                seriesDirOf[entity.seriesId]?.let { sDir ->
                    val name = clean(entity.name, "Karakter")
                    entries["$sDir/INFO_KARAKTER/$name.jpg"]?.let { portraitImages[id] = it }
                }
            }
        }
        root.optJSONArray("roster")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                roster += VolumeRosterEntity(
                    volumeId = o.optString("volumeId"),
                    characterId = o.optString("characterId"),
                    roleInVolume = o.optString("roleInVolume")
                )
            }
        }
        root.optJSONArray("world")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                world += WorldEntryEntity(
                    id = o.optString("id"), seriesId = o.optString("seriesId"),
                    category = o.optString("category"), name = o.optString("name"),
                    description = o.optString("description"), notes = o.optString("notes")
                )
            }
        }
        root.optJSONArray("timeline")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                timeline += TimelineEventEntity(
                    id = o.optString("id"), seriesId = o.optString("seriesId"),
                    period = o.optString("period"), name = o.optString("name"),
                    description = o.optString("description")
                )
            }
        }
        root.optJSONArray("notes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                notes += NoteEntity(
                    id = o.optString("id"), ownerId = "local",
                    seriesId = optStringOrNull(o, "seriesId"),
                    title = o.optString("title"), body = o.optString("body"),
                    pinned = o.optBoolean("pinned"),
                    createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt")
                )
            }
        }
        // Gambar sampul Series (Sampul.jpg di folder Series)
        entries.forEach { (path, bytes) ->
            if (bytes.isEmpty()) return@forEach
            val seg = path.split('/')
            if (seg.size == 2 && seg[1].equals("Sampul.jpg", ignoreCase = true)) {
                seriesDirOf.entries.firstOrNull { it.value == seg[0] }?.let { coverImages[it.key] = bytes }
            }
            if (seg.size >= 2 && seg.last().equals("Sampul.jpg", ignoreCase = true) && seg.size > 2) {
                val volDir = seg.take(2).joinToString("/")
                chapterDirOf.entries.firstOrNull { it.value == volDir }?.let { volumeCoverImages[it.key] = bytes }
            }
        }
        if (series.isEmpty() && chapters.isEmpty()) return null
        return RestorePayload(
            series = series, volumes = volumes, seasons = seasons, arcs = arcs,
            chapters = chapters, characters = characters, roster = roster,
            world = world, timeline = timeline, notes = notes,
            chapterContent = chapterContent, coverImages = coverImages,
            volumeCoverImages = volumeCoverImages, portraitImages = portraitImages,
            fromManifest = true
        )
    }

    private fun optStringOrNull(o: JSONObject, key: String): String? =
        if (o.isNull(key) || o.optString(key).isBlank()) null else o.optString(key)

    private fun optIntOrNull(o: JSONObject, key: String): Int? =
        if (o.isNull(key)) null else o.optInt(key, -1).takeIf { it >= 0 }

    private fun safeArrayToString(array: JSONArray?): String = array?.toString() ?: "[]"

    /**
     * Fallback untuk arsip lama tanpa manifest: walk direktori memakai pola
     * NovelArchive (`01 - Judul Series/Vol 01 - .../01 - Bab.txt`).
     */
    fun legacyPayload(entries: Map<String, ByteArray>): RestorePayload? {
        val textEntries = entries.map { (path, bytes) ->
            path to String(bytes, Charsets.UTF_8)
        }.filter { (path, body) ->
            path.endsWith(".txt", true) && body.isNotEmpty() &&
                !path.equals(MANIFEST_NAME, true) && !path.endsWith("timeline.json", true)
        }
        val rows = NovelArchive.parse(textEntries)
        if (rows.isEmpty()) return null
        val series = mutableListOf<SeriesEntity>()
        val volumes = mutableListOf<VolumeEntity>()
        val seasons = mutableListOf<SeasonEntity>()
        val arcs = mutableListOf<ArcEntity>()
        val chapters = mutableListOf<ChapterEntity>()
        val chapterContent = HashMap<String, String>()
        var now = System.currentTimeMillis()
        val seriesIds = HashMap<String, String>()
        val volumeIds = HashMap<String, String>()
        val seasonIds = HashMap<String, String>()
        val arcIds = HashMap<String, String>()
        val seriesIndex = HashMap<String, Int>()
        rows.forEach { row ->
            val sid = seriesIds.getOrPut(row.series) {
                val idx = seriesIds.size + 1
                seriesIndex[row.series] = idx
                val id = "restore_series_$idx"
                series += SeriesEntity(
                    id = id, ownerId = "local", title = row.series,
                    createdAt = now, updatedAt = now, sortOrder = idx - 1
                )
                id
            }
            val vid = volumeIds.getOrPut("${sid}|${row.volumeNo}|${row.volume}") {
                val id = "restore_vol_${volumeIds.size + 1}"
                volumes += VolumeEntity(
                    id = id, seriesId = sid, number = row.volumeNo, title = row.volume,
                    useSeason = row.season != null, createdAt = now, updatedAt = now,
                    sortOrder = row.volumeNo - 1
                )
                id
            }
            var seasonId: String? = null
            row.season?.let { title ->
                val no = row.seasonNo ?: 1
                seasonId = seasonIds.getOrPut("$vid|$no|$title") {
                    val id = "restore_season_${seasonIds.size + 1}"
                    seasons += SeasonEntity(
                        id = id, volumeId = vid, number = no, title = title,
                        createdAt = now, updatedAt = now, sortOrder = no - 1
                    )
                    id
                }
            }
            var arcId: String? = null
            row.arc?.let { title ->
                val no = row.arcNo ?: 1
                val owner = seasonId ?: vid
                arcId = arcIds.getOrPut("$owner|$no|$title") {
                    val id = "restore_arc_${arcIds.size + 1}"
                    arcs += ArcEntity(
                        id = id, volumeId = vid, seasonId = seasonId, number = no,
                        title = title, createdAt = now, updatedAt = now, sortOrder = no - 1
                    )
                    id
                }
            }
            val cid = "restore_ch_${chapters.size + 1}"
            val content = row.text
            chapters += ChapterEntity(
                id = cid, volumeId = vid, seasonId = seasonId, arcId = arcId,
                kind = row.kind.name, number = row.number, title = row.title,
                status = "ide", wordCount = WordCountEngine.count(content),
                createdAt = now, updatedAt = now
            )
            chapterContent[cid] = content
            now += 1000L
        }
        return RestorePayload(
            series = series, volumes = volumes, seasons = seasons, arcs = arcs,
            chapters = chapters, characters = emptyList(), roster = emptyList(),
            world = emptyList(), timeline = emptyList(), notes = emptyList(),
            chapterContent = chapterContent, coverImages = emptyMap(),
            volumeCoverImages = emptyMap(), portraitImages = emptyMap(),
            fromManifest = false
        )
    }

    // -------------------------------------------------- daftar & pemangkasan

    /** Satu berkas cadangan di folder SAF. */
    data class BackupFile(
        val name: String,
        val epochMs: Long,
        val mode: BackupPrefs.BackupMode,
        val sizeBytes: Long
    )

    /**
     * Rencana pemangkasan retensi: hanya `*_auto.zip` yang boleh dipangkas,
     * terlama dulu, menyisakan [retention] terbaru. 0 = tanpa batas.
     * `*_manual.zip` TIDAK PERNAH disentuh otomatis.
     */
    fun prunePlan(files: List<BackupFile>, retention: Int): List<BackupFile> {
        if (retention <= 0) return emptyList()
        val autos = files
            .filter { it.mode == BackupPrefs.BackupMode.AUTO }
            .sortedByDescending { it.epochMs }
        return autos.drop(retention)
    }

    /** Ringkasan satu baris untuk dialog temuan cadangan: "3 Series · 42 Bab". */
    fun summaryLine(counts: Map<String, Int>): String = buildString {
        val parts = mutableListOf<String>()
        counts["series"]?.takeIf { it > 0 }?.let { parts.add("$it Series") }
        counts["chapters"]?.takeIf { it > 0 }?.let { parts.add("$it Bab") }
        counts["characters"]?.takeIf { it > 0 }?.let { parts.add("$it Karakter") }
        counts["notes"]?.takeIf { it > 0 }?.let { parts.add("$it Catatan") }
        append(parts.joinToString(" · ").ifBlank { "Arsip" })
    }
}
