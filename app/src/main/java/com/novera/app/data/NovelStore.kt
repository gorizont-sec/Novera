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
import com.novera.app.util.StoreBus
import com.novera.app.util.WordCountEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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

    /**
     * Profil pengguna. Nama tampilan kini nyata (v0.9.37): bila pengguna mengeditnya di layar
     * Profil, tersimpan di [com.novera.app.util.ProfilePrefs] dan dipakai di seluruh layar.
     * Email/akun Google tetap jujur sebagai akun lokal sampai autentikasi M8.
     */
    val user: World.User get() {
        val base = MockData.world.user
        val custom = appContextHolder?.let { com.novera.app.util.ProfilePrefs.displayName(it) }
        return if (custom.isNullOrBlank()) base else base.copy(
            name = custom,
            initials = com.novera.app.util.Ext.initials(custom).ifBlank { base.initials }
        )
    }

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
        bindContext(context)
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
        // v0.9.35: setiap muat ulang penuh diberitakan ke seluruh layar —
        // tidak ada lagi snapshot basi yang menggantung di Beranda/Library.
        StoreBus.bump()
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

    /**
     * v0.9.35 — pembuatan SEKARANG SINKRON penuh:
     * 1. objek domain dibuat dengan SATU ID yang juga dipakai baris Room (upsert);
     * 2. cache in-memory ditambah + `StoreBus.bump()` — semua layar yang mengoleksi
     *    `StoreBus.changes` menggambar item baru < 1 frame, TANPA menunggu disk;
     * 3. tulis Room berjalan di coroutine aplikasi (tetap selesai walau dialog ditutup).
     * Sebelumnya ID domain ≠ ID Room (dual-ID) dan beberapa layar tidak pernah
     * diberi tahu ada item baru → terlihat "lambat" atau hilang sampai refresh.
     */
    fun createSeries(
        title: String,
        genres: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        description: String = "",
        status: String = "ide",
        language: String = "Indonesia",
        cover: Int = 0,
        coverImagePath: String? = null
    ): Series {
        val timestamp = System.currentTimeMillis()
        val variant = cover
        val item = Series(
            id = newId(), title = title, genre = genres, tags = tags, desc = description,
            status = status, lang = language, created = formatDate(timestamp), updated = formatDate(timestamp),
            volOrder = mutableListOf(), cover = variant, coverPath = coverImagePath
        )
        series += item
        StoreBus.bump(timestamp)
        persist {
            repo.upsertSeries(
                SeriesEntity(
                    id = item.id, ownerId = OWNER, title = title.trim(), description = description,
                    status = status, language = language, coverPath = coverImagePath,
                    genresJson = StringListCodec.encode(genres), tagsJson = StringListCodec.encode(tags),
                    createdAt = timestamp, updatedAt = timestamp
                )
            )
        }
        return item
    }

    fun update(item: Series) {
        val existing = series.find { it.id == item.id } ?: return
        // Segerakan cache domain (pemanggil lama mengubah objek dulu; kini store
        // menyalin field ke objek cache yang benar supaya id tidak pernah berubah).
        existing.title = item.title; existing.genre = item.genre; existing.tags = item.tags
        existing.desc = item.desc; existing.status = item.status; existing.lang = item.lang
        // v0.9.37: gambar sampul nyata ikut tersimpan (dulu field ini tidak pernah ditulis saat edit).
        existing.coverPath = item.coverPath
        StoreBus.bump()
        persist {
            val base = repo.observeSeries(OWNER).first().find { it.id == existing.id }
            if (base != null) {
                repo.upsertSeries(
                    base.copy(
                        title = item.title.trim(), description = item.desc, status = item.status,
                        language = item.lang, genresJson = StringListCodec.encode(item.genre),
                        tagsJson = StringListCodec.encode(item.tags), coverPath = item.coverPath,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun deleteSeries(id: String) {
        val volIds = volumes.filter { it.seriesId == id }.map { it.id }.toSet()
        // v0.9.37: bersihkan berkas gambar sampul milik Series/Volume/Character yang dihapus.
        series.find { it.id == id }?.let { com.novera.app.util.CoverImages.delete(it.coverPath) }
        volumes.filter { it.seriesId == id }.forEach { com.novera.app.util.CoverImages.delete(it.coverPath) }
        characters.filter { it.seriesId == id }.forEach { com.novera.app.util.CoverImages.delete(it.portraitPath) }
        series.removeAll { it.id == id }
        volumes.removeAll { v -> v.seriesId == id }
        characters.removeAll { c -> c.seriesId == id }
        seasons.removeAll { it.volId in volIds }
        arcs.removeAll { it.volumeId in volIds }
        chapters.removeAll { it.volId in volIds }
        volChars.removeAll { it.volId in volIds }
        StoreBus.bump()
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
        useSeason: Boolean = false,
        coverImagePath: String? = null
    ): Volume {
        val timestamp = System.currentTimeMillis()
        val item = Volume(
            id = newId(), seriesId = seriesId, no = number, title = title, synopsis = synopsis,
            status = status, useSeason = useSeason, seasonOrder = mutableListOf(), cover = cover,
            created = formatDate(timestamp), updated = formatDate(timestamp), coverPath = coverImagePath
        )
        volumes += item
        StoreBus.bump(timestamp)
        persist {
            repo.upsertVolume(
                VolumeEntity(
                    id = item.id, seriesId = seriesId, number = number, title = title.trim(),
                    synopsis = synopsis, status = status, useSeason = useSeason, coverPath = coverImagePath,
                    createdAt = timestamp, updatedAt = timestamp, sortOrder = number - 1
                )
            )
        }
        return item
    }

    fun update(item: Volume) {
        val existing = volumes.find { it.id == item.id } ?: return
        existing.no = item.no; existing.title = item.title; existing.synopsis = item.synopsis
        existing.status = item.status; existing.useSeason = item.useSeason
        // v0.9.37: gambar sampul nyata ikut tersimpan.
        existing.coverPath = item.coverPath
        StoreBus.bump()
        persist {
            val base = repo.volumeEntity(existing.id) ?: return@persist
            repo.upsertVolume(
                base.copy(
                    number = item.no, title = item.title.trim(), synopsis = item.synopsis,
                    status = item.status, useSeason = item.useSeason, coverPath = item.coverPath,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteVolume(id: String) {
        volumes.find { it.id == id }?.let { com.novera.app.util.CoverImages.delete(it.coverPath) }
        volumes.removeAll { it.id == id }
        seasons.removeAll { it.volId == id }
        arcs.removeAll { it.volumeId == id }
        chapters.removeAll { it.volId == id }
        volChars.removeAll { it.volId == id }
        StoreBus.bump()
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
        val timestamp = System.currentTimeMillis()
        val item = Season(
            id = newId(), volId = volumeId, no = number, title = title, summary = summary,
            status = status, arcOrder = mutableListOf()
        )
        seasons += item
        StoreBus.bump(timestamp)
        persist {
            repo.upsertSeason(
                SeasonEntity(
                    id = item.id, volumeId = volumeId, number = number, title = title.trim(),
                    summary = summary, status = status,
                    createdAt = timestamp, updatedAt = timestamp, sortOrder = number - 1
                )
            )
        }
        return item
    }

    fun update(item: Season) {
        val existing = seasons.find { it.id == item.id } ?: return
        existing.no = item.no; existing.title = item.title
        existing.summary = item.summary; existing.status = item.status
        StoreBus.bump()
        persist {
            val base = repo.seasonEntity(existing.id) ?: return@persist
            repo.upsertSeason(
                base.copy(
                    number = item.no, title = item.title.trim(), summary = item.summary,
                    status = item.status, updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    /** Hapus Season: Bab tetap ada, hanya kehilangan `seasonId` (aturan M1). */
    fun deleteSeason(id: String) {
        seasons.removeAll { it.id == id }
        arcs.removeAll { it.seasonId == id }
        chapters.forEach { if (it.seasonId == id) it.seasonId = null }
        StoreBus.bump()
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
        val timestamp = System.currentTimeMillis()
        val ownerVolumeId = volumeId
        val item = Arc(
            id = newId(), seasonId = seasonId, no = number, title = title, summary = summary,
            goal = goal, period = period, status = status, chars = emptyList(), locs = emptyList(), notes = "",
            volumeId = ownerVolumeId
        )
        arcs += item
        StoreBus.bump(timestamp)
        persist {
            repo.upsertArc(
                ArcEntity(
                    id = item.id, volumeId = volumeId, seasonId = seasonId, number = number,
                    title = title.trim(), summary = summary, goal = goal, period = period,
                    status = status, notes = "",
                    createdAt = timestamp, updatedAt = timestamp, sortOrder = number - 1
                )
            )
        }
        return item
    }

    fun update(item: Arc) {
        val existing = arcs.find { it.id == item.id } ?: return
        val volumeId = existing.volumeId ?: volumeOfSeason(existing.seasonId)?.id ?: return
        existing.no = item.no; existing.title = item.title; existing.summary = item.summary
        existing.goal = item.goal; existing.period = item.period; existing.status = item.status
        existing.notes = item.notes
        StoreBus.bump()
        persist {
            val base = repo.arcEntity(existing.id) ?: return@persist
            repo.upsertArc(
                base.copy(
                    volumeId = volumeId, seasonId = existing.seasonId, number = item.no,
                    title = item.title.trim(), summary = item.summary, goal = item.goal,
                    period = item.period, status = item.status, notes = item.notes,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    /** Hapus Arc: Bab TETAP ADA dan menjadi bab tanpa Arc (`arcId` -> null). */
    fun deleteArc(id: String) {
        arcs.removeAll { it.id == id }
        chapters.forEach { if (it.arcId == id) it.arcId = null }
        StoreBus.bump()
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
        StoreBus.bump(timestamp)
        persist {
            repo.upsertChapter(
                ChapterEntity(
                    id = item.id, volumeId = volumeId, seasonId = seasonId, arcId = arcId,
                    kind = kind.name, number = number, title = title.trim(), synopsis = synopsis,
                    status = status, wordCount = words, content = body, contentFormatVersion = 1,
                    notes = "", createdAt = timestamp, updatedAt = timestamp
                )
            )
        }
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
        existing.title = item.title; existing.synopsis = item.synopsis; existing.status = item.status
        existing.seasonId = item.seasonId; existing.arcId = item.arcId; existing.no = item.no
        existing.notes = item.notes
        StoreBus.bump()
        persist {
            val base = repo.chapterEntity(existing.id) ?: return@persist
            repo.upsertChapter(
                base.copy(
                    title = item.title.trim(), synopsis = item.synopsis, status = item.status,
                    arcId = item.arcId, seasonId = item.seasonId, number = item.no,
                    notes = item.notes, wordCount = item.words, updatedAt = System.currentTimeMillis()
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
        StoreBus.bump()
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
        StoreBus.bump()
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
     * Simpan naskah (dipakai autosave editor).
     *
     * v0.9.35 — akar bug "teks hilang setelah keluar editor" ditutup total:
     * 1. SEBELUMNYA baris Room dicari lewat `observeVolumeStructure(...).first()` dan
     *    kalau bab baru belum sempat masuk Room (persist masih berjalan) simpanan
     *    DIBUANG SENYAP — teks hanya hidup di memori dan hilang setelah aplikasi ditutup.
     *    Kini baris dicari langsung per-ID (`chapterEntity`) dengan RETRY sampai 4 detik,
     *    jadi bab yang baru dibuat tetap tersimpan apa pun timing autosave-nya.
     * 2. Mengembalikan `Boolean` sukses; kegagalan TIDAK lagi dianggap tersimpan oleh
     *    `StoryAutosave` (dulu versi gagal pun ditandai "written").
     * 3. `before` dihitung dari ISI ROOM (bukan objek cache yang sudah diubah TextWatcher)
     *    supaya delta statistik harian tetap nyata.
     * 4. Hitungan kata SATU SUMBER KEBENARAN = [WordCountEngine]; delta per hari
     *    dicatat ke [StatsHistoryStore] untuk Statistik & Recap Otomatis.
     */
    suspend fun saveContent(chapterId: String, content: String, formatVersion: Int): Boolean {
        val cached = chapters.find { it.id == chapterId } ?: return false
        val nowMs = System.currentTimeMillis()
        if (!::repo.isInitialized) return false
        val beforeContent = runCatching { repo.chapterEntity(chapterId)?.content }.getOrNull()
            ?: cached.content
        val before = WordCountEngine.stats(beforeContent)
        val after = WordCountEngine.stats(content)
        val unchanged = beforeContent == content && cached.content == content
        cached.content = content
        cached.words = after.wordTokens
        cached.updated = formatDate(nowMs)
        StoreBus.bump()
        if (unchanged) return true
        StatsHistoryStore.recordSave(
            chapterId, volumes.find { it.id == cached.volId }?.seriesId,
            before, after, nowMs
        )
        // Baris Room wajib ada; bab baru bisa saja masih dalam proses persist — coba lagi.
        val deadline = nowMs + 4_000L
        var lastError: Throwable? = null
        while (true) {
            runCatching {
                val entity = repo.chapterEntity(chapterId)
                    ?: throw IllegalStateException("Baris bab belum ada di Room: $chapterId")
                repo.upsertChapter(
                    entity.copy(
                        content = content,
                        wordCount = after.wordTokens,
                        contentFormatVersion = formatVersion,
                        updatedAt = nowMs
                    )
                )
            }
                .onSuccess { return true }
                .onFailure { lastError = it }
            if (System.currentTimeMillis() >= deadline) break
            delay(120)
        }
        android.util.Log.w("NovelStore", "saveContent gagal setelah retry: ${lastError?.message}")
        return false
    }

    /**
     * v0.9.35: tanda tangan ringkas isi data — dipakai fitur "Backup hanya saat
     * berubah" supaya auto-backup tidak membuat ZIP duplikat tanpa perubahan.
     */
    fun dataSignature(): String {
        val payload = buildString {
            append(series.size); append('|'); append(volumes.size); append('|')
            append(seasons.size); append('|'); append(arcs.size); append('|')
            append(chapters.size); append('|')
            append(chapters.sumOf { it.content.length } + notes.sumOf { it.body.length })
            append('|'); append(world.size); append('|'); append(timeline.size); append('|')
            append(notes.size); append('|'); append(characters.size)
        }
        return Integer.toHexString(payload.hashCode())
    }

    // -------------------------------------------------- Pemulihan Cadangan ZIP

    /**
     * v0.9.40: pulihkan penuh isi cadangan ZIP (manifest + berkas naskah + gambar).
     *
     * AKAR BUG "restore berhasil tapi Beranda tetap kosong": seluruh proses dahulu
     * dibungkus SATU `runCatching`, dan `onProgress` (yang memperbarui dialog dari
     * thread latar) bisa melempar → `load()` di akhir TIDAK pernah jalan, padahal
     * sebagian data sudah tertulis di Room. Layar pun memegang cache lama sampai
     * aplikasi dibuka ulang.
     *
     * Kini:
     * 1. setiap langkah ditangani sendiri — satu entitas gagal ≠ seluruh restore batal;
     * 2. `load()` + `StoreBus.bump()` dijalankan di `finally`, APA PUN hasilnya, sehingga
     *    Beranda/Library/Manajemen Berkas/Statistik langsung menggambar data baru;
     * 3. gambar diverifikasi `exists() && length() > 0` sebelum jalurnya disimpan;
     * 4. hasil ringkas ([com.novera.app.util.NoveraBackup.RestoreResult]) dipakai
     *    dialog "Pemulihan selesai".
     *
     * ID asli dipertahankan (upsert) → pemulihan idempoten: mengulang restore yang
     * sama tidak menggandakan data. Urutan tulis mengikuti ForeignKey:
     * Series → Volume → Season → Arc → Bab → Karakter → Roster → World → Timeline → Catatan.
     * Gambar sampul/potret disalin ke `filesDir/covers/` dan jalurnya disimpan di
     * kolom `coverPath`/`portraitPath` yang memang sudah disediakan Room.
     */
    suspend fun restoreFull(
        payload: com.novera.app.util.NoveraBackup.RestorePayload,
        onProgress: suspend (String) -> Unit = {}
    ): com.novera.app.util.NoveraBackup.RestoreResult {
        val errors = mutableListOf<String>()
        var nSeries = 0
        var nVolumes = 0
        var nSeasons = 0
        var nArcs = 0
        var nChapters = 0
        var nCharacters = 0
        var nWorld = 0
        var nTimeline = 0
        var nNotes = 0
        var nRoster = 0
        var nImages = 0

        /** Progres tidak boleh bisa membatalkan restore — kegagalan UI diabaikan. */
        suspend fun say(msg: String) { runCatching { onProgress(msg) } }

        /** Satu langkah = satu tangkapan kegagalan; langkah lain tetap berjalan. */
        suspend fun step(label: String, block: suspend () -> Unit) {
            runCatching { block() }.onFailure {
                if (errors.size < 6) errors += "$label: ${it.message ?: it.javaClass.simpleName}"
            }
        }

        if (!::repo.isInitialized) {
            return com.novera.app.util.NoveraBackup.RestoreResult(
                errors = listOf("Penyimpanan belum siap — buka kembali aplikasi lalu ulangi.")
            )
        }
        try {
            val coversDir = java.io.File(contextOfRepo().filesDir, "covers").apply { mkdirs() }

            say("Memulihkan Series…")
            for (s in payload.series) {
                step("Series \"${s.title}\"") {
                    val path = payload.coverImages[s.id]?.let { bytes ->
                        storeCover(coversDir, "cover_${s.id}", bytes)?.also { nImages++ }
                    }
                    repo.upsertSeries(s.copy(coverPath = path))
                    nSeries++
                }
            }

            say("Memulihkan Volume…")
            for (v in payload.volumes) {
                step("Volume \"${v.title}\"") {
                    val path = payload.volumeCoverImages[v.id]?.let { bytes ->
                        storeCover(coversDir, "cover_${v.id}", bytes)?.also { nImages++ }
                    }
                    repo.upsertVolume(v.copy(coverPath = path))
                    nVolumes++
                }
            }

            say("Memulihkan Season & Arc…")
            for (se in payload.seasons) {
                step("Season \"${se.title}\"") { repo.upsertSeason(se); nSeasons++ }
            }
            for (a in payload.arcs) {
                step("Arc \"${a.title}\"") { repo.upsertArc(a); nArcs++ }
            }

            say("Memulihkan Bab…")
            for ((index, c) in payload.chapters.withIndex()) {
                step("Bab \"${c.title}\"") {
                    val content = payload.chapterContent[c.id] ?: c.content
                    repo.upsertChapter(c.copy(content = content, wordCount = WordCountEngine.count(content)))
                    nChapters++
                }
                if (index % 5 == 0) say("Memulihkan Bab ${index + 1}/${payload.chapters.size}…")
            }

            say("Memulihkan Karakter…")
            for (k in payload.characters) {
                step("Karakter \"${k.name}\"") {
                    val path = payload.portraitImages[k.id]?.let { bytes ->
                        storeCover(coversDir, "portrait_${k.id}", bytes)?.also { nImages++ }
                    }
                    repo.upsertCharacter(k.copy(portraitPath = path))
                    nCharacters++
                }
            }

            say("Memulihkan Roster, Dunia, Timeline, Catatan…")
            for (r in payload.roster) {
                step("Roster ${r.characterId}") {
                    repo.addRoster(r.volumeId, r.characterId, r.roleInVolume, r.appearanceId, r.sortOrder)
                    nRoster++
                }
            }
            for (w in payload.world) {
                step("Entri dunia \"${w.name}\"") { repo.upsertWorldEntry(w); nWorld++ }
            }
            for (t in payload.timeline) {
                step("Timeline \"${t.name}\"") { repo.upsertTimelineEvent(t); nTimeline++ }
            }
            for (n in payload.notes) {
                step("Catatan \"${n.title}\"") { repo.updateNote(n); nNotes++ }
            }

            say("Menyegarkan tampilan…")
        } finally {
            // WAJIB jalan apa pun hasilnya: tanpa ini layar memegang cache kosong
            // sampai aplikasi dibuka ulang (bug asli yang dilaporkan pengguna).
            runCatching { load() }
            StoreBus.bump()
            runCatching { com.novera.app.util.CoverImages.clearCaches(contextOfRepo()) }
        }
        return com.novera.app.util.NoveraBackup.RestoreResult(
            series = nSeries, volumes = nVolumes, seasons = nSeasons, arcs = nArcs,
            chapters = nChapters, characters = nCharacters, world = nWorld,
            timeline = nTimeline, notes = nNotes, roster = nRoster, images = nImages,
            errors = errors
        )
    }

    private fun storeCover(dir: java.io.File, base: String, bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        return runCatching {
            val file = java.io.File(dir, "$base.jpg")
            file.writeBytes(bytes)
            // v0.9.40: verifikasi nyata — hanya pakai jalur yang benar-benar terisi.
            if (file.exists() && file.length() > 0) file.absolutePath else null
        }.getOrNull()
    }

    /** Konteks aplikasi dari repo (dipakai restore untuk menulis folder gambar). */
    private fun contextOfRepo(): android.content.Context =
        appContextHolder ?: throw IllegalStateException("Konteks belum diikat")

    /** v0.9.35: konteks diikat saat `start()` untuk kebutuhan pemulihan gambar. */
    @Volatile
    private var appContextHolder: android.content.Context? = null

    /** Panggil dari `start()`; aman dipanggil berulang. */
    internal fun bindContext(context: Context) {
        if (appContextHolder == null) appContextHolder = context.applicationContext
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
        portrait: Int,
        portraitImagePath: String? = null
    ): Character {
        val timestamp = System.currentTimeMillis()
        val item = Character(
            id = newId(), seriesId = seriesId, name = name, alias = alias, role = role,
            status = status, age = age, origin = origin, job = job, appearance = appearance,
            personality = personality, background = background, goals = goals, skills = skills,
            relations = emptyList(), notes = notes, portrait = portrait, versions = mutableListOf(),
            portraitPath = portraitImagePath
        )
        characters += item
        StoreBus.bump(timestamp)
        persist {
            repo.upsertCharacter(
                CharacterEntity(
                    id = item.id, seriesId = seriesId, name = name.trim(), alias = alias,
                    role = role, status = status, age = age, origin = origin, job = job,
                    appearance = appearance, personality = personality, background = background,
                    goals = goals, skills = skills, notes = notes, portraitPath = portraitImagePath,
                    createdAt = timestamp, updatedAt = timestamp, sortOrder = characters.size - 1
                )
            )
        }
        return item
    }

    fun update(item: Character) {
        val existing = characters.find { it.id == item.id } ?: return
        existing.name = item.name; existing.alias = item.alias; existing.role = item.role
        existing.status = item.status; existing.age = item.age; existing.origin = item.origin
        existing.job = item.job; existing.appearance = item.appearance
        existing.personality = item.personality; existing.background = item.background
        existing.goals = item.goals; existing.skills = item.skills; existing.notes = item.notes
        // v0.9.37: foto karakter nyata ikut tersimpan.
        existing.portraitPath = item.portraitPath
        StoreBus.bump()
        persist {
            val base = repo.observeCharacters(existing.seriesId).first().find { it.id == existing.id }
                ?: return@persist
            repo.upsertCharacter(
                base.copy(
                    name = item.name, alias = item.alias, role = item.role, status = item.status,
                    age = item.age, origin = item.origin, job = item.job, appearance = item.appearance,
                    personality = item.personality, background = item.background, goals = item.goals,
                    skills = item.skills, notes = item.notes, portraitPath = item.portraitPath,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteCharacter(id: String) {
        characters.find { it.id == id }?.let { com.novera.app.util.CoverImages.delete(it.portraitPath) }
        characters.removeAll { it.id == id }
        volChars.removeAll { it.chId == id }
        StoreBus.bump()
        persist { repo.deleteCharacter(id) }
    }

    // ----------------------------------------------------------------- Roster

    fun addToRoster(volumeId: String, characterId: String, role: String = "Pendukung") {
        if (volChars.any { it.volId == volumeId && it.chId == characterId }) return
        volChars += VolumeChar(volumeId, characterId, role, null)
        StoreBus.bump()
        persist { repo.addRoster(volumeId, characterId, role, null, volChars.count { it.volId == volumeId }) }
    }

    /** Lepas dari roster: profil karakter global TIDAK dihapus. */
    fun removeFromRoster(volumeId: String, characterId: String) {
        volChars.removeAll { it.volId == volumeId && it.chId == characterId }
        StoreBus.bump()
        persist { repo.removeRoster(volumeId, characterId) }
    }

    // ------------------------------------------------------------------ World

    fun addWorldEntry(category: String, name: String, description: String, notes: String) {
        val seriesId = series.firstOrNull()?.id ?: return
        val timestamp = System.currentTimeMillis()
        val item = WorldEntry(newId(), category, name, description, emptyList(), notes)
        world += item
        StoreBus.bump(timestamp)
        persist {
            repo.upsertWorldEntry(
                WorldEntryEntity(
                    id = item.id, seriesId = seriesId, category = category, name = name.trim(),
                    description = description, notes = notes,
                    createdAt = timestamp, updatedAt = timestamp
                )
            )
        }
    }

    fun update(item: WorldEntry) {
        val existing = world.find { it.id == item.id } ?: return
        existing.name = item.name; existing.desc = item.desc; existing.notes = item.notes
        StoreBus.bump()
        persist {
            val base = repo.observeWorldEntries(series.firstOrNull()?.id ?: return@persist)
                .first().find { it.id == existing.id } ?: return@persist
            repo.upsertWorldEntry(
                base.copy(name = item.name, description = item.desc, notes = item.notes, updatedAt = System.currentTimeMillis())
            )
        }
    }

    fun deleteWorldEntry(id: String) {
        world.removeAll { it.id == id }
        StoreBus.bump()
        persist { repo.deleteWorldEntry(id) }
    }

    // --------------------------------------------------------------- Timeline

    fun addTimelineEvent(period: String, name: String, description: String) {
        val seriesId = series.firstOrNull()?.id ?: return
        val timestamp = System.currentTimeMillis()
        val item = TimelineEvent(newId(), period, name, description, emptyList())
        timeline += item
        StoreBus.bump(timestamp)
        persist {
            repo.upsertTimelineEvent(
                TimelineEventEntity(
                    id = item.id, seriesId = seriesId, period = period, name = name.trim(),
                    description = description,
                    createdAt = timestamp, updatedAt = timestamp
                )
            )
        }
    }

    fun update(item: TimelineEvent) {
        val existing = timeline.find { it.id == item.id } ?: return
        existing.period = item.period; existing.name = item.name; existing.desc = item.desc
        StoreBus.bump()
        persist {
            val base = repo.observeTimeline(series.firstOrNull()?.id ?: return@persist)
                .first().find { it.id == existing.id } ?: return@persist
            repo.upsertTimelineEvent(
                base.copy(period = item.period, name = item.name, description = item.desc, updatedAt = System.currentTimeMillis())
            )
        }
    }

    fun deleteTimelineEvent(id: String) {
        timeline.removeAll { it.id == id }
        StoreBus.bump()
        persist { repo.deleteTimelineEvent(id) }
    }

    // ------------------------------------------------------------------ Notes

    fun addNote(title: String, body: String, pinned: Boolean = false, labels: List<String> = listOf("Ide")): Note {
        val timestamp = System.currentTimeMillis()
        val item = Note(newId(), title, body, labels, pinned, emptyList(), formatDate(timestamp))
        notes.add(0, item)
        StoreBus.bump(timestamp)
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
        existing.title = item.title; existing.body = item.body; existing.pinned = item.pinned
        StoreBus.bump()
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
        StoreBus.bump()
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

    /**
     * v0.9.35: pemetaan entity → domain kini mempertahankan `coverPath` (gambar
     * sampul nyata hasil pemulihan cadangan) selain varian gradien bawaan.
     */
    private fun SeriesEntity.toDomain(): Series {
        val coverFile: String? = coverPath
        return Series(
            id = id, title = title, genre = StringListCodec.decode(genresJson),
            tags = StringListCodec.decode(tagsJson), desc = description, status = status,
            lang = language, created = formatDate(createdAt), updated = formatDate(updatedAt),
            volOrder = mutableListOf(), cover = coverFor(id), coverPath = coverFile
        )
    }

    private fun VolumeEntity.toDomain(): Volume {
        val coverFile: String? = coverPath
        return Volume(
            id = id, seriesId = seriesId, no = number, title = title, synopsis = synopsis,
            status = status, useSeason = useSeason, seasonOrder = mutableListOf(),
            cover = coverFor(id), created = formatDate(createdAt), updated = formatDate(updatedAt),
            coverPath = coverFile
        )
    }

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

    private fun CharacterEntity.toDomain(): Character {
        val portraitFile: String? = portraitPath
        return Character(
            id = id, seriesId = seriesId, name = name, alias = alias, role = role, status = status,
            age = age, origin = origin, job = job, appearance = appearance, personality = personality,
            background = background, goals = goals, skills = skills, relations = emptyList(),
            notes = notes, portrait = abs(id.hashCode()) % 5, versions = mutableListOf(),
            portraitPath = portraitFile
        )
    }

    private fun RosterRow.toVolumeChar(): VolumeChar =
        VolumeChar(volumeId, characterId, roleInVolume, appearanceId)

    private fun WorldEntryEntity.toDomain(): WorldEntry =
        WorldEntry(id, category, name, description, emptyList(), notes)

    private fun TimelineEventEntity.toDomain(): TimelineEvent =
        TimelineEvent(id, period, name, description, emptyList())

    private fun NoteEntity.toDomain(): Note =
        Note(id, title, body, emptyList(), pinned, emptyList(), formatDate(updatedAt))
}
