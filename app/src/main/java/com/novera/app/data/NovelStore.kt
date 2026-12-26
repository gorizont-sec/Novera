package com.novera.app.data

import android.content.Context
import com.novera.app.data.db.NoveraDatabase
import com.novera.app.data.db.StringListCodec
import com.novera.app.data.db.entity.ArcEntity
import com.novera.app.data.db.entity.ChapterEntity
import com.novera.app.data.db.entity.CharacterEntity
import com.novera.app.data.db.Ids
import com.novera.app.data.db.entity.NoteEntity
import com.novera.app.data.db.entity.SeasonEntity
import com.novera.app.data.db.entity.SeriesEntity
import com.novera.app.data.db.entity.TimelineEventEntity
import com.novera.app.data.db.entity.TrashEntryEntity
import com.novera.app.data.db.entity.VolumeEntity
import com.novera.app.data.db.entity.WorldEntryEntity
import com.novera.app.data.db.relation.RosterRow
import com.novera.app.data.repository.NovelRepository
import com.novera.app.data.repository.RoomNovelRepository
import com.novera.app.util.WordCountEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * NovelStore — jembatan tunggal antara UI novel dan Room (`RoomNovelRepository`).
 *
 * Kenapa bentuknya seperti ini:
 * - Layar novel lama membaca model domain (`Series`, `Volume`, `Chapter`, ...) secara langsung.
 *   Store memuat model domain itu DARI Room, jadi tidak ada lagi `MockData.world` di layar.
 * - Semua tulis (buat/ubah/hapus) masuk lewat repository Room: id UUID, `ownerId = "local"`,
 *   timestamp epoch. Tidak ada auto-seed demo; basis data kosong berarti empty state yang jujur.
 * - Model domain di memori adalah cache tampilan. Setelah tulis berhasil, cache diperbarui.
 *
 * Aturan hapus mengikuti M1 (dijaga ForeignKey):
 * Arc/Season dihapus TIDAK menghapus Chapter; roster hanya tautan; Series/Volume cascade.
 */
object NovelStore {

    private const val OWNER = "local"

    val series = mutableListOf<Series>()
    val volumes = mutableListOf<Volume>()
    val seasons = mutableListOf<Season>()
    val arcs = mutableListOf<Arc>()
    val chapters = mutableListOf<Chapter>()
    val characters = mutableListOf<Character>()
    val volChars = mutableListOf<VolumeChar>()
    val world = mutableListOf<WorldEntry>()
    val timeline = mutableListOf<TimelineEvent>()
    val notes = mutableListOf<Note>()
    /**
     * Riwayat nyata (v0.9.23): dibangun dari `updatedAt` bab, catatan, dan Series di Room.
     * Bukan feed demo — kosong berarti memang belum ada perubahan tersimpan.
     */
    val activity = mutableListOf<ActivityItem>()
    val history = mutableListOf<HistoryItem>()
    /** Tempat Sampah: bab yang dihapus, salinan lengkapnya ada di tabel `trash_entry`. */
    val trash = mutableListOf<TrashItem>()

    /** Profil ditampilkan masih placeholder sampai autentikasi M8. */
    val user: World.User get() = MockData.world.user

    private lateinit var repo: NovelRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /**
     * Handler main thread dibuat malas: tes JVM (tanpa Looper) hanya memakai fungsi hitung
     * kata, jadi objek ini tidak boleh disentuh saat inisialisasi kelas.
     */
    private val main: android.os.Handler by lazy {
        android.os.Handler(android.os.Looper.getMainLooper())
    }

    @Volatile
    var isReady: Boolean = false
        private set

    /** Dipanggil sekali dari `NoveraApp.onCreate` sebelum activity pertama. */
    fun start(context: Context) {
        if (isReady) return
        val app = context.applicationContext as? com.novera.app.NoveraApp
        repo = app?.container?.novelRepository ?: RoomNovelRepository(NoveraDatabase.get(context))
        loadBlocking()
        isReady = true
        // v0.9.33: tanam titik awal riwayat harian dari bab yang SUDAH ada (tanggal
        // ubah nyata dari Room, dihitung WordCountEngine — sekali saja via penanda).
        if (!StatsHistoryStore.isSeeded()) {
            val seriesOfVol = volumes.associate { it.id to it.seriesId }
            StatsHistoryStore.seedFromChapters(chapters.map { ch ->
                StatsHistoryStore.SeedChapter(
                    chapterId = ch.id,
                    seriesId = seriesOfVol[ch.volId],
                    updatedAtMs = parseUpdatedEpoch(ch.updated),
                    content = ch.content
                )
            })
        }
    }

    /** Parsed "d MMM yyyy" (format yang sama dengan [formatDate]) kembali ke epoch; null bila gagal. */
    private fun parseUpdatedEpoch(text: String): Long = runCatching {
        SimpleDateFormat("d MMM yyyy", Locale("in", "ID")).parse(text)?.time ?: 0L
    }.getOrDefault(0L)

    fun loadBlocking() = runBlocking { load() }

    /** Muat ulang seluruh data dari Room (dipakai start + setelah operasi besar). */
    suspend fun load() {
        val s = mutableListOf<Series>()
        val v = mutableListOf<Volume>()
        val se = mutableListOf<Season>()
        val ar = mutableListOf<Arc>()
        val ch = mutableListOf<Chapter>()
        val c = mutableListOf<Character>()
        val rc = mutableListOf<VolumeChar>()
        val w = mutableListOf<WorldEntry>()
        val t = mutableListOf<TimelineEvent>()
        val n = mutableListOf<Note>()

        val seriesEntities = repo.observeSeries(OWNER).first()
        for (e in seriesEntities) {
            s += e.toDomain()
            repo.observeCharacters(e.id).first().forEach { c += it.toDomain() }
            repo.observeWorldEntries(e.id).first().forEach { w += it.toDomain() }
            repo.observeTimeline(e.id).first().forEach { t += it.toDomain() }
            val withVolumes = repo.observeSeriesWithVolumes(e.id).first()
            withVolumes?.volumes?.sortedBy { it.number }?.forEach { v += it.toDomain() }
        }
        for (vol in v) {
            val structure = repo.observeVolumeStructure(vol.id).first() ?: continue
            structure.seasons.sortedBy { it.number }.forEach { se += it.toDomain() }
            structure.arcs.sortedBy { it.number }.forEach { ar += it.toDomain() }
            structure.chapters.forEach { ch += it.toDomain() }
            repo.observeRoster(vol.id).first().forEach { rc += it.toVolumeChar() }
        }
        repo.observeNotes(OWNER).first().forEach { n += it.toDomain() }

        // Riwayat: judul Volume dipakai sebagai keterangan baris bab.
        val volLabel = HashMap<String, String>()
        for (volume in v) {
            val seriesTitle = s.find { it.id == volume.seriesId }?.title
            volLabel[volume.id] = if (seriesTitle.isNullOrBlank()) {
                "Volume ${volume.no}"
            } else {
                "$seriesTitle · Volume ${volume.no}"
            }
        }
        val h = mutableListOf<HistoryItem>()
        repo.recentSeries(OWNER, 20).forEach { e ->
            h += HistoryItem(e.id, KIND_SERIES, e.title, "Series", e.updatedAt)
        }
        repo.recentChapters(40).forEach { e ->
            h += HistoryItem(
                e.id, KIND_CHAPTER, e.title.ifBlank { "Bab tanpa judul" },
                volLabel[e.volumeId] ?: "Volume", e.updatedAt
            )
        }
        repo.recentNotes(OWNER, 20).forEach { e ->
            h += HistoryItem(
                e.id, KIND_NOTE, e.title.ifBlank { "Catatan tanpa judul" },
                "Catatan", e.updatedAt
            )
        }
        val tr = repo.observeTrash().first().map {
            val isNote = it.kind.equals(KIND_NOTE, ignoreCase = true)
            val fallback = if (isNote) "Catatan tanpa judul" else "Bab tanpa judul"
            TrashItem(it.id, it.title.ifBlank { fallback }, it.subtitle, it.deletedAt, it.kind)
        }

        synchronized(this) {
            series.clear(); series.addAll(s)
            volumes.clear(); volumes.addAll(v)
            seasons.clear(); seasons.addAll(se)
            arcs.clear(); arcs.addAll(ar)
            chapters.clear(); chapters.addAll(ch)
            characters.clear(); characters.addAll(c)
            volChars.clear(); volChars.addAll(rc)
            world.clear(); world.addAll(w)
            timeline.clear(); timeline.addAll(t)
            notes.clear(); notes.addAll(n)
            history.clear(); history.addAll(h.sortedByDescending { it.updatedAt }.take(60))
            trash.clear(); trash.addAll(tr)
        }
    }

    private fun persist(block: suspend (NovelRepository) -> Unit) {
        if (!::repo.isInitialized) return
        scope.launch {
            runCatching { block(repo) }
                .onSuccess { load() }
                .onFailure { /* tulis gagal: cache tetap, layar bisa memuat ulang */ }
        }
    }

    // ---------------------------------------------------------------- Series

    fun createSeries(
        title: String,
        genres: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        description: String = "",
        status: String = "ide",
        language: String = "Indonesia",
        cover: Int = 0
    ): Series {
        val timestamp = System.currentTimeMillis()
        val variant = cover
        val item = Series(
            id = newId(), title = title, genre = genres, tags = tags, desc = description,
            status = status, lang = language, created = formatDate(timestamp), updated = formatDate(timestamp),
            volOrder = mutableListOf(), cover = variant
        )
        series += item
        persist { repo.createSeries(title, description) }
        return item
    }

    fun update(item: Series) {
        val existing = series.find { it.id == item.id } ?: return
        persist {
            val base = repo.observeSeries(OWNER).first().find { it.id == existing.id }
            if (base != null) {
                repo.updateSeries(
                    base.copy(
                        title = item.title, description = item.desc, status = item.status,
                        language = item.lang, genresJson = StringListCodec.encode(item.genre),
                        tagsJson = StringListCodec.encode(item.tags)
                    )
                )
            }
        }
    }

    fun deleteSeries(id: String) {
        val volIds = volumes.filter { it.seriesId == id }.map { it.id }.toSet()
        series.removeAll { it.id == id }
        volumes.removeAll { v -> v.seriesId == id }
        characters.removeAll { c -> c.seriesId == id }
        seasons.removeAll { it.volId in volIds }
        arcs.removeAll { it.volumeId in volIds }
        chapters.removeAll { it.volId in volIds }
        volChars.removeAll { it.volId in volIds }
        persist { repo.deleteSeries(id) }
    }

    // ---------------------------------------------------------------- Volume

    fun createVolume(
        seriesId: String,
        number: Int,
        title: String,
        synopsis: String = "",
        status: String = "ide",
        cover: Int = 0,
        useSeason: Boolean = false
    ): Volume {
        val timestamp = System.currentTimeMillis()
        val item = Volume(
            id = newId(), seriesId = seriesId, no = number, title = title, synopsis = synopsis,
            status = status, useSeason = useSeason, seasonOrder = mutableListOf(), cover = cover,
            created = formatDate(timestamp), updated = formatDate(timestamp)
        )
        volumes += item
        persist { repo.createVolume(seriesId, title, number, useSeason, number - 1) }
        return item
    }

    fun update(item: Volume) {
        val existing = volumes.find { it.id == item.id } ?: return
        persist {
            val structure = repo.observeVolumeStructure(existing.id).first() ?: return@persist
            repo.updateVolume(
                structure.volume.copy(
                    number = item.no, title = item.title, synopsis = item.synopsis,
                    status = item.status, useSeason = item.useSeason
                )
            )
        }
    }

    fun deleteVolume(id: String) {
        volumes.removeAll { it.id == id }
        seasons.removeAll { it.volId == id }
        arcs.removeAll { it.volumeId == id }
        chapters.removeAll { it.volId == id }
        volChars.removeAll { it.volId == id }
        persist { repo.deleteVolume(id) }
    }

    // ---------------------------------------------------------------- Season

    fun createSeason(
        volumeId: String,
        number: Int,
        title: String,
        summary: String = "",
        status: String = "draft"
    ): Season {
        val item = Season(
            id = newId(), volId = volumeId, no = number, title = title, summary = summary,
            status = status, arcOrder = mutableListOf()
        )
        seasons += item
        persist { repo.createSeason(volumeId, title, number, number - 1) }
        return item
    }

    fun update(item: Season) {
        val existing = seasons.find { it.id == item.id } ?: return
        persist {
            repo.updateSeason(
                SeasonEntity(
                    id = existing.id, volumeId = existing.volId, number = item.no,
                    title = item.title, summary = item.summary, status = item.status,
                    sortOrder = item.no - 1
                )
            )
        }
    }

    /** Hapus Season: Bab tetap ada, hanya kehilangan `seasonId` (aturan M1). */
    fun deleteSeason(id: String) {
        seasons.removeAll { it.id == id }
        arcs.removeAll { it.seasonId == id }
        chapters.forEach { if (it.seasonId == id) it.seasonId = null }
        persist { repo.deleteSeasonSafely(id) }
    }

    // ------------------------------------------------------------------- Arc

    fun createArc(
        volumeId: String,
        seasonId: String?,
        number: Int,
        title: String,
        summary: String = "",
        goal: String = "",
        period: String = "",
        status: String = "direncanakan"
    ): Arc {
        val item = Arc(
            id = newId(), seasonId = seasonId, no = number, title = title, summary = summary,
            goal = goal, period = period, status = status, chars = emptyList(), locs = emptyList(), notes = ""
        )
        arcs += item
        persist { repo.createArc(volumeId, seasonId, title, number, number - 1) }
        return item
    }

    fun update(item: Arc) {
        val existing = arcs.find { it.id == item.id } ?: return
        val volumeId = existing.volumeId ?: volumeOfSeason(existing.seasonId)?.id ?: return
        persist {
            repo.updateArc(
                ArcEntity(
                    id = existing.id, volumeId = volumeId, seasonId = existing.seasonId,
                    number = item.no, title = item.title, summary = item.summary, goal = item.goal,
                    period = item.period, status = item.status, notes = item.notes,
                    sortOrder = item.no - 1
                )
            )
        }
    }

    /** Hapus Arc: Bab TETAP ADA dan menjadi bab tanpa Arc (`arcId` -> null). */
    fun deleteArc(id: String) {
        arcs.removeAll { it.id == id }
        chapters.forEach { if (it.arcId == id) it.arcId = null }
        persist { repo.deleteArcSafely(id) }
    }

    // --------------------------------------------------------------- Chapter

    fun createChapter(
        volumeId: String,
        seasonId: String?,
        arcId: String?,
        kind: ChKind,
        number: Int?,
        title: String,
        synopsis: String = "",
        status: String = "ide",
        content: String = ""
    ): Chapter {
        val timestamp = System.currentTimeMillis()
        val body = content
        val words = countWords(body)
        val item = Chapter(
            id = newId(), volId = volumeId, seasonId = seasonId, arcId = arcId, kind = kind,
            no = number, title = title, synopsis = synopsis, status = status,
            words = words, created = formatDate(timestamp), updated = formatDate(timestamp),
            notes = "", content = body
        )
        chapters += item
        persist { repo.createChapter(volumeId, seasonId, arcId, kind, number, title, body) }
        // v0.9.33: pembuatan bab berisi naskah juga masuk snapshot harian (data nyata).
        if (words > 0) {
            scope.launch {
                StatsHistoryStore.recordSave(
                    item.id, volumes.find { it.id == volumeId }?.seriesId,
                    WordCountEngine.Stats(), WordCountEngine.stats(body), timestamp
                )
            }
        }
        return item
    }

    fun update(item: Chapter) {
        val existing = chapters.find { it.id == item.id } ?: return
        persist {
            val entity = repo.observeVolumeStructure(existing.volId).first()
                ?.chapters?.find { it.id == existing.id } ?: return@persist
            repo.updateChapter(
                entity.copy(
                    title = item.title, synopsis = item.synopsis, status = item.status,
                    arcId = item.arcId, seasonId = item.seasonId, number = item.no,
                    notes = item.notes, content = item.content, wordCount = item.words
                )
            )
        }
    }

    /**
     * v0.9.23: hapus Bab = PINDAH ke Tempat Sampah, bukan hapus permanen.
     * Salinan lengkap (termasuk naskah) ditulis ke `trash_entry` lebih dulu, baru
     * baris `chapter` dihapus. Pemulihan ada di [restoreTrash].
     */
    fun deleteChapter(id: String) {
        val c = chapters.find { it.id == id } ?: return
        val label = when (c.kind) {
            ChKind.PROLOG -> "Prolog"
            ChKind.EPILOG -> "Epilog"
            else -> "Bab ${(c.no ?: 0).toString().padStart(2, '0')}"
        }
        val volumeTitle = volumes.find { it.id == c.volId }?.title
        val subtitle = buildString {
            append(label)
            if (!volumeTitle.isNullOrBlank()) append(" · ").append(volumeTitle)
            if (c.words > 0) append(" · ").append(c.words).append(" kata")
        }
        chapters.removeAll { it.id == id }
        persist {
            repo.addTrash(
                TrashEntryEntity(
                    id = newId(),
                    kind = KIND_CHAPTER,
                    title = c.title,
                    subtitle = subtitle,
                    volumeId = c.volId,
                    seasonId = c.seasonId,
                    arcId = c.arcId,
                    chapterKind = c.kind.name,
                    chapterNumber = c.no,
                    content = c.content,
                    status = c.status,
                    synopsis = c.synopsis,
                    wordCount = c.words,
                    deletedAt = System.currentTimeMillis()
                )
            )
            repo.deleteChapter(id)
        }
    }

    /**
     * Pulihkan Bab atau Catatan dari Tempat Sampah. Memakai ID baru (bukan ID lama).
     * Bab ditolak bila Volume asal sudah tidak ada; Catatan dipulihkan tanpa Series
     * bila Series asalnya sudah dihapus. [onDone] dipanggil di main thread.
     */
    fun restoreTrash(entryId: String, onDone: (Boolean) -> Unit = {}) {
        if (!::repo.isInitialized) {
            onDone(false)
            return
        }
        scope.launch {
            val ok = runCatching {
                val e = repo.trashEntry(entryId) ?: return@runCatching false
                val restored = if (e.kind.equals(KIND_NOTE, ignoreCase = true)) {
                    restoreNote(e)
                } else {
                    restoreChapter(e)
                }
                if (!restored) return@runCatching false
                repo.deleteTrash(entryId)
                load()
                true
            }.getOrDefault(false)
            main.post { onDone(ok) }
        }
    }

    /** Buat ulang Bab di Volume asal; Season/Arc asal dilepas bila sudah hilang. */
    private suspend fun restoreChapter(e: TrashEntryEntity): Boolean {
        val volumeId = e.volumeId ?: return false
        if (!repo.volumeExists(volumeId)) return false
        val kind = runCatching { ChKind.valueOf(e.chapterKind ?: ChKind.BAB.name) }
            .getOrDefault(ChKind.BAB)
        val restored = runCatching {
            repo.createChapter(volumeId, e.seasonId, e.arcId, kind, e.chapterNumber, e.title, e.content)
        }.getOrNull() ?: runCatching {
            repo.createChapter(volumeId, null, null, kind, e.chapterNumber, e.title, e.content)
        }.getOrNull() ?: return false
        repo.updateChapter(
            restored.copy(
                status = e.status,
                synopsis = e.synopsis,
                wordCount = e.wordCount,
                updatedAt = System.currentTimeMillis()
            )
        )
        return true
    }

    /** Buat ulang Catatan; Series asal dilepas bila sudah dihapus (FK note.seriesId). */
    private suspend fun restoreNote(e: TrashEntryEntity): Boolean {
        val timestamp = System.currentTimeMillis()
        fun entity(seriesId: String?) = NoteEntity(
            id = Ids.newId(), ownerId = e.ownerId ?: OWNER, seriesId = seriesId,
            title = e.title, body = e.content, pinned = e.pinned,
            createdAt = timestamp, updatedAt = timestamp
        )
        runCatching { repo.updateNote(entity(e.seriesId)) }.getOrNull()
            ?: runCatching { repo.updateNote(entity(null)) }.getOrNull()
            ?: return false
        return true
    }

    /** Hapus satu isi Tempat Sampah secara permanen. */
    fun purgeTrash(entryId: String, onDone: () -> Unit = {}) {
        if (!::repo.isInitialized) return
        scope.launch {
            runCatching {
                repo.deleteTrash(entryId)
                load()
            }
            main.post { onDone() }
        }
    }

    /** Kosongkan seluruh Tempat Sampah. */
    fun emptyTrash(onDone: () -> Unit = {}) {
        if (!::repo.isInitialized) return
        scope.launch {
            runCatching {
                repo.clearTrash()
                load()
            }
            main.post { onDone() }
        }
    }

    /**
     * v0.9.21: pindahkan Bab ke Volume/Season/Arc lain.
     * Season dan Arc wajib milik Volume tujuan, jadi pemanggil mengirim null bila pindah Volume.
     */
    fun moveChapter(chapterId: String, volumeId: String, seasonId: String?, arcId: String?) {
        val cached = chapters.find { it.id == chapterId } ?: return
        chapters.removeAll { it.id == chapterId }
        cached.let {
            chapters += Chapter(
                id = it.id, volId = volumeId, seasonId = seasonId, arcId = arcId, kind = it.kind,
                no = it.no, title = it.title, synopsis = it.synopsis, status = it.status,
                words = it.words, created = it.created, updated = it.updated, notes = it.notes,
                content = it.content
            )
        }
        persist { repo.moveChapter(chapterId, volumeId, seasonId, arcId) }
    }

    /**
     * v0.9.21: impor arsip ZIP (satu bab = satu berkas .txt).
     * Ditulis berurutan langsung ke repository supaya ForeignKey Series/Volume terpenuhi;
     * cache layar dimuat ulang setelah selesai. Mengembalikan jumlah bab yang dibuat.
     */
    suspend fun importRows(rows: List<com.novera.app.util.NovelArchive.ImportRow>): Int {
        if (!::repo.isInitialized || rows.isEmpty()) return 0
        var count = 0
        val seriesIds = HashMap<String, String>()
        val volumeIds = HashMap<String, String>()
        val seasonIds = HashMap<String, String>()
        val arcIds = HashMap<String, String>()
        runCatching {
            for (row in rows) {
                val seriesId = seriesIds.getOrPut(row.series) {
                    repo.createSeries(row.series).id
                }
                val volumeKey = "$seriesId|${row.volumeNo}|${row.volume}"
                val volumeId = volumeIds.getOrPut(volumeKey) {
                    repo.createVolume(seriesId, row.volume, row.volumeNo, row.season != null, row.volumeNo - 1).id
                }
                var seasonId: String? = null
                val seasonTitle = row.season
                if (seasonTitle != null) {
                    val no = row.seasonNo ?: 1
                    seasonId = seasonIds.getOrPut("$volumeId|$no|$seasonTitle") {
                        repo.createSeason(volumeId, seasonTitle, no, no - 1).id
                    }
                }
                var arcId: String? = null
                val arcTitle = row.arc
                if (arcTitle != null) {
                    val no = row.arcNo ?: 1
                    val owner = seasonId ?: volumeId
                    arcId = arcIds.getOrPut("$owner|$no|$arcTitle") {
                        repo.createArc(volumeId, seasonId, arcTitle, no, no - 1).id
                    }
                }
                repo.createChapter(volumeId, seasonId, arcId, row.kind, row.number, row.title, row.text)
                count++
            }
            load()
        }
        return count
    }

    /**
     * Simpan naskah (dipakai autosave editor). Cache langsung diperbarui.
     * v0.9.33: hitungan kata SATU SUMBER KEBENARAN = [WordCountEngine]; delta nyata
     * per hari dicatat ke [StatsHistoryStore] untuk Statistik & Recap Otomatis.
     */
    fun saveContent(chapterId: String, content: String, formatVersion: Int) {
        val cached = chapters.find { it.id == chapterId } ?: return
        val before = WordCountEngine.stats(cached.content)
        val after = WordCountEngine.stats(content)
        cached.content = content
        cached.words = after.wordTokens
        cached.updated = formatDate(System.currentTimeMillis())
        StatsHistoryStore.recordSave(
            chapterId, volumes.find { it.id == cached.volId }?.seriesId,
            before, after, System.currentTimeMillis()
        )
        if (!::repo.isInitialized) return
        scope.launch {
            runCatching {
                val entity = repo.observeVolumeStructure(cached.volId).first()
                    ?.chapters?.find { it.id == chapterId } ?: return@launch
                repo.updateChapter(
                    entity.copy(
                        content = content,
                        wordCount = after.wordTokens,
                        contentFormatVersion = formatVersion,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    // ------------------------------------------------------------- Characters

    fun createCharacter(
        seriesId: String,
        name: String,
        alias: String,
        role: String,
        status: String,
        age: Int,
        origin: String,
        job: String,
        appearance: String,
        personality: String,
        background: String,
        goals: String,
        skills: String,
        notes: String,
        portrait: Int
    ): Character {
        val timestamp = System.currentTimeMillis()
        val item = Character(
            id = newId(), seriesId = seriesId, name = name, alias = alias, role = role,
            status = status, age = age, origin = origin, job = job, appearance = appearance,
            personality = personality, background = background, goals = goals, skills = skills,
            relations = emptyList(), notes = notes, portrait = portrait, versions = mutableListOf()
        )
        characters += item
        persist {
            val created = repo.createCharacter(seriesId, name, alias, role, characters.size - 1)
            repo.updateCharacter(
                created.copy(
                    status = status, age = age, origin = origin, job = job,
                    appearance = appearance, personality = personality, background = background,
                    goals = goals, skills = skills, notes = notes, updatedAt = timestamp
                )
            )
        }
        return item
    }

    fun update(item: Character) {
        val existing = characters.find { it.id == item.id } ?: return
        persist {
            val row = repo.observeCharacters(existing.seriesId).first().find { it.id == existing.id }
                ?: return@persist
            repo.updateCharacter(
                row.copy(
                    name = item.name, alias = item.alias, role = item.role, status = item.status,
                    age = item.age, origin = item.origin, job = item.job, appearance = item.appearance,
                    personality = item.personality, background = item.background, goals = item.goals,
                    skills = item.skills, notes = item.notes
                )
            )
        }
    }

    fun deleteCharacter(id: String) {
        characters.removeAll { it.id == id }
        volChars.removeAll { it.chId == id }
        persist { repo.deleteCharacter(id) }
    }

    // ----------------------------------------------------------------- Roster

    fun addToRoster(volumeId: String, characterId: String, role: String = "Pendukung") {
        if (volChars.any { it.volId == volumeId && it.chId == characterId }) return
        volChars += VolumeChar(volumeId, characterId, role, null)
        persist { repo.addRoster(volumeId, characterId, role, null, volChars.count { it.volId == volumeId }) }
    }

    /** Lepas dari roster: profil karakter global TIDAK dihapus. */
    fun removeFromRoster(volumeId: String, characterId: String) {
        volChars.removeAll { it.volId == volumeId && it.chId == characterId }
        persist { repo.removeRoster(volumeId, characterId) }
    }

    // ------------------------------------------------------------------ World

    fun addWorldEntry(category: String, name: String, description: String, notes: String) {
        val seriesId = series.firstOrNull()?.id ?: return
        val item = WorldEntry(newId(), category, name, description, emptyList(), notes)
        world += item
        persist { repo.createWorldEntry(seriesId, category, name, description, notes) }
    }

    fun update(item: WorldEntry) {
        val existing = world.find { it.id == item.id } ?: return
        persist {
            val base = repo.observeWorldEntries(series.firstOrNull()?.id ?: return@persist)
                .first().find { it.id == existing.id } ?: return@persist
            repo.updateWorldEntry(
                base.copy(name = item.name, description = item.desc, notes = item.notes)
            )
        }
    }

    fun deleteWorldEntry(id: String) {
        world.removeAll { it.id == id }
        persist { repo.deleteWorldEntry(id) }
    }

    // --------------------------------------------------------------- Timeline

    fun addTimelineEvent(period: String, name: String, description: String) {
        val seriesId = series.firstOrNull()?.id ?: return
        timeline += TimelineEvent(newId(), period, name, description, emptyList())
        persist { repo.createTimelineEvent(seriesId, period, name, description) }
    }

    fun update(item: TimelineEvent) {
        val existing = timeline.find { it.id == item.id } ?: return
        persist {
            val base = repo.observeTimeline(series.firstOrNull()?.id ?: return@persist)
                .first().find { it.id == existing.id } ?: return@persist
            repo.updateTimelineEvent(
                base.copy(period = item.period, name = item.name, description = item.desc)
            )
        }
    }

    fun deleteTimelineEvent(id: String) {
        timeline.removeAll { it.id == id }
        persist { repo.deleteTimelineEvent(id) }
    }

    // ------------------------------------------------------------------ Notes

    fun addNote(title: String, body: String, pinned: Boolean = false, labels: List<String> = listOf("Ide")): Note {
        val timestamp = System.currentTimeMillis()
        val item = Note(newId(), title, body, labels, pinned, emptyList(), formatDate(timestamp))
        notes.add(0, item)
        // v0.9.24: baris Room memakai ID domain yang sama, supaya hapus/ubah catatan
        // benar-benar mengenai baris yang tampil di layar (sebelumnya repository
        // membuat ID sendiri dan tombol hapus tidak menemukan baris).
        persist {
            repo.updateNote(
                NoteEntity(
                    id = item.id, ownerId = OWNER, seriesId = series.firstOrNull()?.id,
                    title = title, body = body, pinned = pinned,
                    createdAt = timestamp, updatedAt = timestamp
                )
            )
        }
        return item
    }

    fun updateNote(item: Note) {
        val existing = notes.find { it.id == item.id } ?: return
        persist {
            val base = repo.observeNotes(OWNER).first().find { it.id == existing.id } ?: return@persist
            repo.updateNote(base.copy(title = item.title, body = item.body, pinned = item.pinned))
        }
    }

    /**
     * v0.9.24: hapus Catatan = PINDAH ke Tempat Sampah, sama seperti Bab.
     * Salinan lengkap (isi, Series asal, status pin) ditulis ke `trash_entry` lebih dulu.
     * Catatan yang masih kosong dibuang langsung: tidak ada gunanya dipulihkan.
     */
    fun deleteNote(id: String) {
        val n = notes.find { it.id == id } ?: return
        notes.removeAll { it.id == id }
        if (n.title.isBlank() && n.body.isBlank()) {
            persist { repo.deleteNote(id) }
            return
        }
        val preview = n.body.trim().lineSequence().firstOrNull()?.take(80).orEmpty()
        val subtitle = buildString {
            append("Catatan")
            if (preview.isNotBlank()) append(" · ").append(preview)
        }
        persist {
            val entity = repo.note(id)
            repo.addTrash(
                TrashEntryEntity(
                    id = newId(),
                    kind = KIND_NOTE,
                    title = n.title,
                    subtitle = subtitle,
                    ownerId = entity?.ownerId ?: OWNER,
                    seriesId = entity?.seriesId,
                    pinned = n.pinned,
                    content = n.body,
                    deletedAt = System.currentTimeMillis()
                )
            )
            repo.deleteNote(id)
        }
    }

    // ---------------------------------------------------------------- Helper

    fun seriesById(id: String): Series? = series.find { it.id == id }
    fun volume(id: String): Volume? = volumes.find { it.id == id }
    fun season(id: String?): Season? = id?.let { sid -> seasons.find { it.id == sid } }
    fun arc(id: String?): Arc? = id?.let { aid -> arcs.find { it.id == aid } }
    fun chapter(id: String): Chapter? = chapters.find { it.id == id }
    fun character(id: String): Character? = characters.find { it.id == id }

    fun volumeOfSeason(seasonId: String?): Volume? =
        seasonId?.let { sid -> seasons.find { it.id == sid }?.volId?.let { volume(it) } }

    fun visibleSeries(): List<Series> = series
    fun volOf(sid: String): List<Volume> = volumes.filter { it.seriesId == sid }.sortedBy { it.no }
    fun seasonsOf(vid: String): List<Season> = seasons.filter { it.volId == vid }.sortedBy { it.no }
    fun arcsOf(seasonId: String): List<Arc> = arcs.filter { it.seasonId == seasonId }.sortedBy { it.no }
    fun arcsOfVolume(volumeId: String): List<Arc> = arcs.filter { it.volumeId == volumeId }.sortedBy { it.no }
    fun chaptersOfVol(vid: String): List<Chapter> = chapters.filter { it.volId == vid }
    fun chaptersOfArc(aid: String): List<Chapter> =
        chapters.filter { it.arcId == aid && it.kind == ChKind.BAB }.sortedBy { it.no ?: 0 }
    fun looseChapters(vid: String): List<Chapter> =
        chapters.filter { it.volId == vid && it.arcId == null && it.kind == ChKind.BAB }.sortedBy { it.no ?: 0 }
    fun prologOf(seasonId: String): Chapter? =
        chapters.find { it.seasonId == seasonId && it.kind == ChKind.PROLOG }
    fun epilogOf(seasonId: String): Chapter? =
        chapters.find { it.seasonId == seasonId && it.kind == ChKind.EPILOG }
    fun rosterOf(vid: String): List<VolumeChar> = volChars.filter { it.volId == vid }
    fun docsOf(sid: String): List<Chapter> {
        val volIds = volOf(sid).map { it.id }.toSet()
        return chapters.filter { it.volId in volIds }
    }
    fun wordsOf(sid: String): Int = docsOf(sid).sumOf { it.words }
    fun doneOf(sid: String): Int = docsOf(sid).count { it.status == "selesai" }

    fun orderedDocs(vid: String): List<Chapter> = chaptersOfVol(vid).sortedBy {
        when (it.kind) { ChKind.PROLOG -> -1; ChKind.EPILOG -> 9_999_999; else -> it.no ?: 0 }
    }

    /** Nomor Volume berikutnya dalam satu Series. */
    fun nextNo(sid: String): Int = (volOf(sid).maxOfOrNull { it.no } ?: 0) + 1

    fun recentChapters(sid: String): List<Chapter> =
        docsOf(sid).filter { it.words > 0 && it.kind == ChKind.BAB }.takeLast(3).reversed()

    /** Bab untuk kartu "Lanjutkan menulis": hanya milik Series ini, null bila belum ada. */
    fun continueChapter(sid: String): Chapter? =
        recentChapters(sid).firstOrNull() ?: docsOf(sid).firstOrNull { it.kind == ChKind.BAB }

    fun wordSummary(sid: String): String {
        val w = wordsOf(sid)
        return if (w >= 1000) String.format(Locale.ROOT, "%.1f ribu", w / 1000.0) else w.toString()
    }

    /**
     * v0.9.33 — SATU SUMBER KEBENARAN hitungan kata: seluruh aplikasi (database,
     * Editor `tvWordCount`, layar Statistik, Recap) kini memakai [WordCountEngine]
     * mode Kata-kata. Teks CJK, emoji, angka, dan tanda baca dihitung konsisten
     * per code point Unicode — bukan lagi `split(spasi)` yang menghitung "..."
     * atau "123" sebagai kata.
     */
    fun countWords(text: String): Int = WordCountEngine.count(text, WordCountEngine.Mode.WORDS)

    private fun newId(): String = com.novera.app.data.db.Ids.newId()

    const val KIND_CHAPTER = "chapter"
    const val KIND_NOTE = "note"
    const val KIND_SERIES = "series"

    private fun formatDate(epochMs: Long): String =
        SimpleDateFormat("d MMM yyyy", Locale("in", "ID")).format(Date(epochMs))

    private fun coverFor(id: String): Int = abs(id.hashCode()) % 5

    // --------------------------------------------------------------- Mapping

    private fun SeriesEntity.toDomain(): Series = Series(
        id = id, title = title, genre = StringListCodec.decode(genresJson),
        tags = StringListCodec.decode(tagsJson), desc = description, status = status,
        lang = language, created = formatDate(createdAt), updated = formatDate(updatedAt),
        volOrder = mutableListOf(), cover = coverFor(id)
    )

    private fun VolumeEntity.toDomain(): Volume = Volume(
        id = id, seriesId = seriesId, no = number, title = title, synopsis = synopsis,
        status = status, useSeason = useSeason, seasonOrder = mutableListOf(),
        cover = coverFor(id), created = formatDate(createdAt), updated = formatDate(updatedAt)
    )

    private fun SeasonEntity.toDomain(): Season = Season(
        id = id, volId = volumeId, no = number, title = title, summary = summary,
        status = status, arcOrder = mutableListOf()
    )

    private fun ArcEntity.toDomain(): Arc = Arc(
        id = id, seasonId = seasonId, no = number, title = title, summary = summary,
        goal = goal, period = period, status = status, chars = emptyList(), locs = emptyList(),
        notes = notes, volumeId = this.volumeId
    )

    private fun ChapterEntity.toDomain(): Chapter = Chapter(
        id = id, volId = volumeId, seasonId = seasonId, arcId = arcId,
        kind = runCatching { ChKind.valueOf(kind) }.getOrDefault(ChKind.BAB),
        no = number, title = title, synopsis = synopsis, status = status,
        words = wordCount, created = formatDate(createdAt), updated = formatDate(updatedAt),
        notes = notes, content = this.content
    )

    private fun CharacterEntity.toDomain(): Character = Character(
        id = id, seriesId = seriesId, name = name, alias = alias, role = role, status = status,
        age = age, origin = origin, job = job, appearance = appearance, personality = personality,
        background = background, goals = goals, skills = skills, relations = emptyList(),
        notes = notes, portrait = abs(id.hashCode()) % 5, versions = mutableListOf()
    )

    private fun RosterRow.toVolumeChar(): VolumeChar =
        VolumeChar(volumeId, characterId, roleInVolume, appearanceId)

    private fun WorldEntryEntity.toDomain(): WorldEntry =
        WorldEntry(id, category, name, description, emptyList(), notes)

    private fun TimelineEventEntity.toDomain(): TimelineEvent =
        TimelineEvent(id, period, name, description, emptyList())

    private fun NoteEntity.toDomain(): Note =
        Note(id, title, body, emptyList(), pinned, emptyList(), formatDate(updatedAt))
}
