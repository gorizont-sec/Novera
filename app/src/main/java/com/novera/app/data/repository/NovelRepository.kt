package com.novera.app.data.repository

import com.novera.app.data.ChKind
import com.novera.app.data.db.entity.ArcEntity
import com.novera.app.data.db.entity.ChapterEntity
import com.novera.app.data.db.entity.CharacterAppearanceEntity
import com.novera.app.data.db.entity.CharacterEntity
import com.novera.app.data.db.entity.CrossRefEntity
import com.novera.app.data.db.entity.NoteEntity
import com.novera.app.data.db.entity.SeasonEntity
import com.novera.app.data.db.entity.SeriesEntity
import com.novera.app.data.db.entity.TimelineEventEntity
import com.novera.app.data.db.entity.TrashEntryEntity
import com.novera.app.data.db.entity.VolumeEntity
import com.novera.app.data.db.entity.WorldEntryEntity
import com.novera.app.data.db.relation.CharacterWithAppearances
import com.novera.app.data.db.relation.RosterRow
import com.novera.app.data.db.relation.SeriesWithVolumes
import com.novera.app.data.db.relation.VolumeWithStructure
import kotlinx.coroutines.flow.Flow

/**
 * Kontrak data novel produksi. UI lama BELUM di-wire pada M1; wiring layar dilakukan M3+.
 * Demo/MockData tetap terpisah dan tidak boleh menulis ke implementasi Room ini.
 */
interface NovelRepository {

    // ------------------------------------------------------------- Observasi
    fun observeSeries(ownerId: String = "local"): Flow<List<SeriesEntity>>
    fun observeSeriesWithVolumes(seriesId: String): Flow<SeriesWithVolumes?>
    fun observeVolumeStructure(volumeId: String): Flow<VolumeWithStructure?>
    fun observeCharacters(seriesId: String): Flow<List<CharacterEntity>>
    fun observeCharacterWithAppearances(characterId: String): Flow<CharacterWithAppearances?>
    fun observeRoster(volumeId: String): Flow<List<RosterRow>>
    fun observeWorldEntries(seriesId: String): Flow<List<WorldEntryEntity>>
    fun observeTimeline(seriesId: String): Flow<List<TimelineEventEntity>>
    fun observeNotes(ownerId: String = "local"): Flow<List<NoteEntity>>
    fun observeCrossReferences(ownerType: String, ownerId: String): Flow<List<CrossRefEntity>>

    // ----------------------------------------------------------------- Series
    suspend fun createSeries(
        title: String,
        description: String = "",
        ownerId: String = "local"
    ): SeriesEntity

    suspend fun updateSeries(series: SeriesEntity)
    suspend fun deleteSeries(seriesId: String)

    // ---------------------------------------------------------------- Volume
    suspend fun createVolume(
        seriesId: String,
        title: String,
        number: Int,
        useSeason: Boolean = false,
        sortOrder: Int = 0
    ): VolumeEntity

    suspend fun updateVolume(volume: VolumeEntity)
    suspend fun deleteVolume(volumeId: String)

    // ---------------------------------------------------------------- Season
    suspend fun createSeason(
        volumeId: String,
        title: String,
        number: Int,
        sortOrder: Int = 0
    ): SeasonEntity

    suspend fun updateSeason(season: SeasonEntity)

    /** Hapus Season; Arc/Chapter TIDAK dihapus (dilepas ke level Volume). */
    suspend fun deleteSeasonSafely(seasonId: String)

    // ------------------------------------------------------------------- Arc
    suspend fun createArc(
        volumeId: String,
        seasonId: String?,
        title: String,
        number: Int,
        sortOrder: Int = 0
    ): ArcEntity

    suspend fun updateArc(arc: ArcEntity)

    /** Hapus Arc; Bab TIDAK dihapus (arcId menjadi null). */
    suspend fun deleteArcSafely(arcId: String)

    // --------------------------------------------------------------- Chapter
    suspend fun createChapter(
        volumeId: String,
        seasonId: String?,
        arcId: String?,
        kind: ChKind,
        number: Int?,
        title: String,
        content: String = ""
    ): ChapterEntity

    suspend fun updateChapter(chapter: ChapterEntity)
    suspend fun deleteChapter(chapterId: String)
    suspend fun moveChapter(chapterId: String, volumeId: String, seasonId: String?, arcId: String?)

    // ------------------------------------------------------------- Characters
    suspend fun createCharacter(
        seriesId: String,
        name: String,
        alias: String = "",
        role: String = "",
        sortOrder: Int = 0
    ): CharacterEntity

    suspend fun updateCharacter(character: CharacterEntity)
    suspend fun deleteCharacter(characterId: String)

    suspend fun createAppearance(
        characterId: String,
        volumeId: String?,
        label: String,
        age: Int = 0,
        appearance: String = "",
        sortOrder: Int = 0
    ): CharacterAppearanceEntity

    suspend fun updateAppearance(appearance: CharacterAppearanceEntity)
    suspend fun deleteAppearance(appearanceId: String)

    suspend fun addRoster(
        volumeId: String,
        characterId: String,
        roleInVolume: String = "",
        appearanceId: String? = null,
        sortOrder: Int = 0
    )

    /** Menghapus tautan roster saja; Character global tetap ada. */
    suspend fun removeRoster(volumeId: String, characterId: String)

    // ------------------------------------------------------------- World/Timeline
    suspend fun createWorldEntry(
        seriesId: String,
        category: String,
        name: String,
        description: String = "",
        notes: String = ""
    ): WorldEntryEntity

    suspend fun updateWorldEntry(entry: WorldEntryEntity)
    suspend fun deleteWorldEntry(entryId: String)

    suspend fun createTimelineEvent(
        seriesId: String,
        period: String,
        name: String,
        description: String = ""
    ): TimelineEventEntity

    suspend fun updateTimelineEvent(event: TimelineEventEntity)
    suspend fun deleteTimelineEvent(eventId: String)

    // ------------------------------------------------------------------- Note
    suspend fun createNote(
        title: String,
        body: String = "",
        ownerId: String = "local",
        seriesId: String? = null,
        pinned: Boolean = false
    ): NoteEntity

    suspend fun updateNote(note: NoteEntity)
    suspend fun deleteNote(noteId: String)

    /** Catatan tunggal (v0.9.24): dipakai saat memindahkan catatan ke Tempat Sampah. */
    suspend fun note(noteId: String): NoteEntity?

    // ------------------------------------------------- Riwayat (v0.9.23)
    suspend fun recentSeries(ownerId: String = "local", limit: Int = 20): List<SeriesEntity>
    suspend fun recentChapters(limit: Int = 40): List<ChapterEntity>
    suspend fun recentNotes(ownerId: String = "local", limit: Int = 20): List<NoteEntity>

    // -------------------------------------------- Tempat Sampah (v0.9.23)
    fun observeTrash(): Flow<List<TrashEntryEntity>>
    suspend fun addTrash(entry: TrashEntryEntity)
    suspend fun trashEntry(entryId: String): TrashEntryEntity?
    suspend fun deleteTrash(entryId: String)
    suspend fun clearTrash()

    /** Pemulihan hanya boleh ke Volume yang masih ada (FK). */
    suspend fun volumeExists(volumeId: String): Boolean

    // ------------------------------------------------------------ Cross refs
    suspend fun addCrossRef(
        ownerType: String,
        ownerId: String,
        targetType: String,
        targetId: String,
        label: String = "",
        sortOrder: Int = 0
    ): CrossRefEntity

    suspend fun deleteCrossRef(refId: String)
    suspend fun deleteCrossRefsForOwner(ownerType: String, ownerId: String)

    // --------------------------------- Upsert eksplisit ber-ID (v0.9.35)
    // NovelStore kini menetapkan SATU ID untuk cache domain dan baris Room sejak
    // awal (tidak ada lagi dual-ID yang membuat simpanan bab terbuang senyap).
    // Entity dilewatkan apa adanya (createdAt/updatedAt diatur pemanggil) supaya
    // pemulihan cadangan bisa mempertahankan stempel waktu asli.
    suspend fun upsertSeries(series: SeriesEntity)
    suspend fun upsertVolume(volume: VolumeEntity)
    suspend fun upsertSeason(season: SeasonEntity)
    suspend fun upsertArc(arc: ArcEntity)
    suspend fun upsertChapter(chapter: ChapterEntity)
    suspend fun upsertCharacter(character: CharacterEntity)
    suspend fun upsertWorldEntry(entry: WorldEntryEntity)
    suspend fun upsertTimelineEvent(event: TimelineEventEntity)

    /** Cari entity berdasarkan ID tanpa perlu Flow.first() — dipakai saveContent untuk memastikan baris ada. */
    suspend fun chapterEntity(chapterId: String): ChapterEntity?
    suspend fun volumeEntity(volumeId: String): VolumeEntity?
    suspend fun seasonEntity(seasonId: String): SeasonEntity?
    suspend fun arcEntity(arcId: String): ArcEntity?
}
