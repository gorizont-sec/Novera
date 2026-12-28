package com.novera.app.data.repository

import androidx.room.withTransaction
import com.novera.app.data.ChKind
import com.novera.app.data.db.Ids
import com.novera.app.data.db.NoveraDatabase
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
import com.novera.app.data.db.entity.VolumeRosterEntity
import com.novera.app.data.db.entity.WorldEntryEntity
import com.novera.app.data.db.relation.CharacterWithAppearances
import com.novera.app.data.db.relation.RosterRow
import com.novera.app.data.db.relation.SeriesWithVolumes
import com.novera.app.data.db.relation.VolumeWithStructure
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Implementasi Room produksi. Semua operasi tulis dijalankan di dispatcher IO.
 * ID dibuat dengan UUID; tidak ada lagi "s" + size.
 */
class RoomNovelRepository(
    private val db: NoveraDatabase,
    private val io: CoroutineDispatcher = Dispatchers.IO
) : NovelRepository {

    private val seriesDao = db.seriesDao()
    private val structureDao = db.structureDao()
    private val characterDao = db.characterDao()
    private val worldDao = db.worldDao()
    private val noteDao = db.noteDao()
    private val crossRefDao = db.crossRefDao()
    private val trashDao = db.trashDao()

    private fun now(): Long = System.currentTimeMillis()

    // ------------------------------------------------------------- Observasi
    override fun observeSeries(ownerId: String): Flow<List<SeriesEntity>> =
        seriesDao.observeByOwner(ownerId)

    override fun observeSeriesWithVolumes(seriesId: String): Flow<SeriesWithVolumes?> =
        seriesDao.observeWithVolumes(seriesId)

    override fun observeVolumeStructure(volumeId: String): Flow<VolumeWithStructure?> =
        structureDao.observeStructure(volumeId)

    override fun observeCharacters(seriesId: String): Flow<List<CharacterEntity>> =
        characterDao.observeCharacters(seriesId)

    override fun observeCharacterWithAppearances(characterId: String): Flow<CharacterWithAppearances?> =
        characterDao.observeWithAppearances(characterId)

    override fun observeRoster(volumeId: String): Flow<List<RosterRow>> =
        characterDao.observeRoster(volumeId)

    override fun observeWorldEntries(seriesId: String): Flow<List<WorldEntryEntity>> =
        worldDao.observeEntries(seriesId)

    override fun observeTimeline(seriesId: String): Flow<List<TimelineEventEntity>> =
        worldDao.observeTimeline(seriesId)

    override fun observeNotes(ownerId: String): Flow<List<NoteEntity>> =
        noteDao.observeByOwner(ownerId)

    override fun observeCrossReferences(ownerType: String, ownerId: String): Flow<List<CrossRefEntity>> =
        crossRefDao.observeByOwner(ownerType, ownerId)

    // ----------------------------------------------------------------- Series
    override suspend fun createSeries(
        title: String,
        description: String,
        ownerId: String
    ): SeriesEntity = withContext(io) {
        require(title.isNotBlank()) { "Judul Series tidak boleh kosong" }
        val timestamp = now()
        val entity = SeriesEntity(
            id = Ids.newId(),
            ownerId = ownerId,
            title = title.trim(),
            description = description,
            createdAt = timestamp,
            updatedAt = timestamp
        )
        seriesDao.upsert(entity)
        entity
    }

    override suspend fun updateSeries(series: SeriesEntity) = withContext(io) {
        seriesDao.upsert(series.copy(updatedAt = now()))
    }

    override suspend fun deleteSeries(seriesId: String) = withContext(io) {
        db.withTransaction {
            crossRefDao.deleteByOwner("SERIES", seriesId)
            seriesDao.deleteById(seriesId)
        }
    }

    // ---------------------------------------------------------------- Volume
    override suspend fun createVolume(
        seriesId: String,
        title: String,
        number: Int,
        useSeason: Boolean,
        sortOrder: Int
    ): VolumeEntity = withContext(io) {
        require(title.isNotBlank()) { "Judul Volume tidak boleh kosong" }
        val timestamp = now()
        val order = sortOrder
        val entity = VolumeEntity(
            id = Ids.newId(),
            seriesId = seriesId,
            number = number,
            title = title.trim(),
            useSeason = useSeason,
            createdAt = timestamp,
            updatedAt = timestamp,
            sortOrder = order
        )
        structureDao.upsertVolume(entity)
        entity
    }

    override suspend fun updateVolume(volume: VolumeEntity) = withContext(io) {
        structureDao.upsertVolume(volume.copy(updatedAt = now()))
    }

    override suspend fun deleteVolume(volumeId: String) = withContext(io) {
        db.withTransaction {
            crossRefDao.deleteByOwner("VOLUME", volumeId)
            structureDao.deleteVolume(volumeId)
        }
    }

    // ---------------------------------------------------------------- Season
    override suspend fun createSeason(
        volumeId: String,
        title: String,
        number: Int,
        sortOrder: Int
    ): SeasonEntity = withContext(io) {
        require(title.isNotBlank()) { "Judul Season tidak boleh kosong" }
        val timestamp = now()
        val order = sortOrder
        val entity = SeasonEntity(
            id = Ids.newId(),
            volumeId = volumeId,
            number = number,
            title = title.trim(),
            createdAt = timestamp,
            updatedAt = timestamp,
            sortOrder = order
        )
        structureDao.upsertSeason(entity)
        entity
    }

    override suspend fun updateSeason(season: SeasonEntity) = withContext(io) {
        structureDao.upsertSeason(season.copy(updatedAt = now()))
    }

    override suspend fun deleteSeasonSafely(seasonId: String) = withContext(io) {
        structureDao.deleteSeasonSafely(seasonId)
        crossRefDao.deleteByOwner("SEASON", seasonId)
    }

    // ------------------------------------------------------------------- Arc
    override suspend fun createArc(
        volumeId: String,
        seasonId: String?,
        title: String,
        number: Int,
        sortOrder: Int
    ): ArcEntity = withContext(io) {
        require(title.isNotBlank()) { "Judul Arc tidak boleh kosong" }
        val timestamp = now()
        val order = sortOrder
        val entity = ArcEntity(
            id = Ids.newId(),
            volumeId = volumeId,
            seasonId = seasonId,
            number = number,
            title = title.trim(),
            createdAt = timestamp,
            updatedAt = timestamp,
            sortOrder = order
        )
        structureDao.upsertArc(entity)
        entity
    }

    override suspend fun updateArc(arc: ArcEntity) = withContext(io) {
        structureDao.upsertArc(arc.copy(updatedAt = now()))
    }

    override suspend fun deleteArcSafely(arcId: String) = withContext(io) {
        structureDao.deleteArcSafely(arcId)
        crossRefDao.deleteByOwner("ARC", arcId)
    }

    // --------------------------------------------------------------- Chapter
    override suspend fun createChapter(
        volumeId: String,
        seasonId: String?,
        arcId: String?,
        kind: ChKind,
        number: Int?,
        title: String,
        content: String
    ): ChapterEntity = withContext(io) {
        val timestamp = now()
        val entity = ChapterEntity(
            id = Ids.newId(),
            volumeId = volumeId,
            seasonId = seasonId,
            arcId = arcId,
            kind = kind.name,
            number = number,
            title = title,
            content = content,
            createdAt = timestamp,
            updatedAt = timestamp
        )
        structureDao.upsertChapter(entity)
        entity
    }

    override suspend fun updateChapter(chapter: ChapterEntity) = withContext(io) {
        structureDao.upsertChapter(chapter.copy(updatedAt = now()))
    }

    override suspend fun deleteChapter(chapterId: String) = withContext(io) {
        db.withTransaction {
            crossRefDao.deleteByOwner("CHAPTER", chapterId)
            structureDao.deleteChapter(chapterId)
        }
    }

    override suspend fun moveChapter(
        chapterId: String,
        volumeId: String,
        seasonId: String?,
        arcId: String?
    ) {
        withContext(io) {
            structureDao.moveChapter(chapterId, volumeId, seasonId, arcId)
            structureDao.getChapter(chapterId)?.let {
                structureDao.upsertChapter(it.copy(updatedAt = now()))
            }
        }
    }

    // ------------------------------------------------------------- Characters
    override suspend fun createCharacter(
        seriesId: String,
        name: String,
        alias: String,
        role: String,
        sortOrder: Int
    ): CharacterEntity = withContext(io) {
        require(name.isNotBlank()) { "Nama karakter tidak boleh kosong" }
        val timestamp = now()
        val order = sortOrder
        val entity = CharacterEntity(
            id = Ids.newId(),
            seriesId = seriesId,
            name = name.trim(),
            alias = alias,
            role = role,
            createdAt = timestamp,
            updatedAt = timestamp,
            sortOrder = order
        )
        characterDao.upsertCharacter(entity)
        entity
    }

    override suspend fun updateCharacter(character: CharacterEntity) = withContext(io) {
        characterDao.upsertCharacter(character.copy(updatedAt = now()))
    }

    override suspend fun deleteCharacter(characterId: String) = withContext(io) {
        db.withTransaction {
            crossRefDao.deleteByOwner("CHARACTER", characterId)
            characterDao.deleteCharacter(characterId)
        }
    }

    override suspend fun createAppearance(
        characterId: String,
        volumeId: String?,
        label: String,
        age: Int,
        appearance: String,
        sortOrder: Int
    ): CharacterAppearanceEntity = withContext(io) {
        val timestamp = now()
        val order = sortOrder
        val entity = CharacterAppearanceEntity(
            id = Ids.newId(),
            characterId = characterId,
            volumeId = volumeId,
            label = label,
            age = age,
            appearance = appearance,
            createdAt = timestamp,
            updatedAt = timestamp,
            sortOrder = order
        )
        characterDao.upsertAppearance(entity)
        entity
    }

    override suspend fun updateAppearance(appearance: CharacterAppearanceEntity) = withContext(io) {
        characterDao.upsertAppearance(appearance.copy(updatedAt = now()))
    }

    override suspend fun deleteAppearance(appearanceId: String) = withContext(io) {
        characterDao.deleteAppearance(appearanceId)
    }

    override suspend fun addRoster(
        volumeId: String,
        characterId: String,
        roleInVolume: String,
        appearanceId: String?,
        sortOrder: Int
    ) = withContext(io) {
        val order = sortOrder
        characterDao.upsertRoster(
            VolumeRosterEntity(
                volumeId = volumeId,
                characterId = characterId,
                roleInVolume = roleInVolume,
                appearanceId = appearanceId,
                sortOrder = order
            )
        )
    }

    override suspend fun removeRoster(volumeId: String, characterId: String) = withContext(io) {
        characterDao.deleteRoster(volumeId, characterId)
    }

    // ------------------------------------------------------------ World/Timeline
    override suspend fun createWorldEntry(
        seriesId: String,
        category: String,
        name: String,
        description: String,
        notes: String
    ): WorldEntryEntity = withContext(io) {
        require(name.isNotBlank()) { "Nama entri dunia tidak boleh kosong" }
        val timestamp = now()
        val entity = WorldEntryEntity(
            id = Ids.newId(),
            seriesId = seriesId,
            category = category,
            name = name.trim(),
            description = description,
            notes = notes,
            createdAt = timestamp,
            updatedAt = timestamp
        )
        worldDao.upsertEntry(entity)
        entity
    }

    override suspend fun updateWorldEntry(entry: WorldEntryEntity) = withContext(io) {
        worldDao.upsertEntry(entry.copy(updatedAt = now()))
    }

    override suspend fun deleteWorldEntry(entryId: String) = withContext(io) {
        db.withTransaction {
            crossRefDao.deleteByOwner("WORLD_ENTRY", entryId)
            worldDao.deleteEntry(entryId)
        }
    }

    override suspend fun createTimelineEvent(
        seriesId: String,
        period: String,
        name: String,
        description: String
    ): TimelineEventEntity = withContext(io) {
        require(name.isNotBlank()) { "Nama event timeline tidak boleh kosong" }
        val timestamp = now()
        val entity = TimelineEventEntity(
            id = Ids.newId(),
            seriesId = seriesId,
            period = period,
            name = name.trim(),
            description = description,
            createdAt = timestamp,
            updatedAt = timestamp
        )
        worldDao.upsertTimelineEvent(entity)
        entity
    }

    override suspend fun updateTimelineEvent(event: TimelineEventEntity) = withContext(io) {
        worldDao.upsertTimelineEvent(event.copy(updatedAt = now()))
    }

    override suspend fun deleteTimelineEvent(eventId: String) = withContext(io) {
        db.withTransaction {
            crossRefDao.deleteByOwner("TIMELINE_EVENT", eventId)
            worldDao.deleteTimelineEvent(eventId)
        }
    }

    // ------------------------------------------------------------------- Note
    override suspend fun createNote(
        title: String,
        body: String,
        ownerId: String,
        seriesId: String?,
        pinned: Boolean
    ): NoteEntity = withContext(io) {
        val timestamp = now()
        val entity = NoteEntity(
            id = Ids.newId(),
            ownerId = ownerId,
            seriesId = seriesId,
            title = title,
            body = body,
            pinned = pinned,
            createdAt = timestamp,
            updatedAt = timestamp
        )
        noteDao.upsert(entity)
        entity
    }

    override suspend fun updateNote(note: NoteEntity) = withContext(io) {
        noteDao.upsert(note.copy(updatedAt = now()))
    }

    override suspend fun deleteNote(noteId: String) = withContext(io) {
        db.withTransaction {
            crossRefDao.deleteByOwner("NOTE", noteId)
            noteDao.deleteById(noteId)
        }
    }

    override suspend fun note(noteId: String): NoteEntity? =
        withContext(io) { noteDao.getById(noteId) }

    // ------------------------------------------------- Riwayat (v0.9.23)
    override suspend fun recentSeries(ownerId: String, limit: Int): List<SeriesEntity> =
        withContext(io) { seriesDao.recentSeries(ownerId, limit) }

    override suspend fun recentChapters(limit: Int): List<ChapterEntity> =
        withContext(io) { structureDao.recentChapters(limit) }

    override suspend fun recentNotes(ownerId: String, limit: Int): List<NoteEntity> =
        withContext(io) { noteDao.recentNotes(ownerId, limit) }

    // -------------------------------------------- Tempat Sampah (v0.9.23)
    override fun observeTrash(): Flow<List<TrashEntryEntity>> = trashDao.observeAll()

    override suspend fun addTrash(entry: TrashEntryEntity) = withContext(io) {
        trashDao.upsert(entry)
    }

    override suspend fun trashEntry(entryId: String): TrashEntryEntity? =
        withContext(io) { trashDao.getById(entryId) }

    override suspend fun deleteTrash(entryId: String) = withContext(io) {
        trashDao.deleteById(entryId)
    }

    override suspend fun clearTrash() = withContext(io) {
        trashDao.clear()
    }

    override suspend fun volumeExists(volumeId: String): Boolean =
        withContext(io) { structureDao.getVolume(volumeId) != null }

    // ------------------------------------------------------------ Cross refs
    override suspend fun addCrossRef(
        ownerType: String,
        ownerId: String,
        targetType: String,
        targetId: String,
        label: String,
        sortOrder: Int
    ): CrossRefEntity = withContext(io) {
        val order = sortOrder
        val entity = CrossRefEntity(
            id = Ids.newId(),
            ownerType = ownerType,
            ownerId = ownerId,
            targetType = targetType,
            targetId = targetId,
            label = label,
            createdAt = now(),
            sortOrder = order
        )
        crossRefDao.upsert(entity)
        entity
    }

    override suspend fun deleteCrossRef(refId: String) = withContext(io) {
        crossRefDao.deleteById(refId)
    }

    override suspend fun deleteCrossRefsForOwner(ownerType: String, ownerId: String) = withContext(io) {
        crossRefDao.deleteByOwner(ownerType, ownerId)
    }

    // --------------------------------- Upsert eksplisit ber-ID (v0.9.35)
    // Entity ditulis apa adanya (tanpa menimpa stempel waktu) supaya ID cache
    // domain = ID baris Room sejak awal, dan pemulihan cadangan mempertahankan
    // tanggal asli buatan pengguna.
    override suspend fun upsertSeries(series: SeriesEntity) = withContext(io) {
        seriesDao.upsert(series)
    }

    override suspend fun upsertVolume(volume: VolumeEntity) = withContext(io) {
        structureDao.upsertVolume(volume)
    }

    override suspend fun upsertSeason(season: SeasonEntity) = withContext(io) {
        structureDao.upsertSeason(season)
    }

    override suspend fun upsertArc(arc: ArcEntity) = withContext(io) {
        structureDao.upsertArc(arc)
    }

    override suspend fun upsertChapter(chapter: ChapterEntity) = withContext(io) {
        structureDao.upsertChapter(chapter)
    }

    override suspend fun upsertCharacter(character: CharacterEntity) = withContext(io) {
        characterDao.upsertCharacter(character)
    }

    override suspend fun upsertWorldEntry(entry: WorldEntryEntity) = withContext(io) {
        worldDao.upsertEntry(entry)
    }

    override suspend fun upsertTimelineEvent(event: TimelineEventEntity) = withContext(io) {
        worldDao.upsertTimelineEvent(event)
    }

    override suspend fun chapterEntity(chapterId: String): ChapterEntity? = withContext(io) {
        structureDao.getChapter(chapterId)
    }

    override suspend fun volumeEntity(volumeId: String): VolumeEntity? = withContext(io) {
        structureDao.getVolume(volumeId)
    }

    override suspend fun seasonEntity(seasonId: String): SeasonEntity? = withContext(io) {
        structureDao.getSeason(seasonId)
    }

    override suspend fun arcEntity(arcId: String): ArcEntity? = withContext(io) {
        structureDao.getArc(arcId)
    }
}
