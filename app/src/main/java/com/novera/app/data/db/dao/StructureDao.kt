package com.novera.app.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.novera.app.data.db.entity.ArcEntity
import com.novera.app.data.db.entity.ChapterEntity
import com.novera.app.data.db.entity.SeasonEntity
import com.novera.app.data.db.entity.VolumeEntity
import com.novera.app.data.db.relation.VolumeWithStructure
import kotlinx.coroutines.flow.Flow

@Dao
abstract class StructureDao {

    // ---------------------------------------------------------------- Volume
    @Query("SELECT * FROM volume WHERE seriesId = :seriesId ORDER BY sortOrder ASC, number ASC")
    abstract fun observeVolumes(seriesId: String): Flow<List<VolumeEntity>>

    @Query("SELECT * FROM volume WHERE id = :id")
    abstract fun observeVolume(id: String): Flow<VolumeEntity?>

    @Transaction
    @Query("SELECT * FROM volume WHERE id = :id")
    abstract fun observeStructure(id: String): Flow<VolumeWithStructure?>

    @Query("SELECT * FROM volume WHERE id = :id")
    abstract suspend fun getVolume(id: String): VolumeEntity?

    @Upsert
    abstract suspend fun upsertVolume(volume: VolumeEntity)

    @Query("DELETE FROM volume WHERE id = :id")
    abstract suspend fun deleteVolume(id: String)

    // ---------------------------------------------------------------- Season
    @Query("SELECT * FROM season WHERE volumeId = :volumeId ORDER BY sortOrder ASC, number ASC")
    abstract fun observeSeasons(volumeId: String): Flow<List<SeasonEntity>>

    @Query("SELECT * FROM season WHERE id = :id")
    abstract suspend fun getSeason(id: String): SeasonEntity?

    @Upsert
    abstract suspend fun upsertSeason(season: SeasonEntity)

    @Query("DELETE FROM season WHERE id = :id")
    abstract suspend fun deleteSeason(id: String)

    @Query("UPDATE chapter SET seasonId = NULL WHERE seasonId = :seasonId")
    abstract suspend fun detachChaptersFromSeason(seasonId: String)

    @Query("UPDATE arc SET seasonId = NULL WHERE seasonId = :seasonId")
    abstract suspend fun detachArcsFromSeason(seasonId: String)

    /** Hapus Season tanpa menghapus Arc/Chapter; keduanya dilepas ke level Volume. */
    @Transaction
    open suspend fun deleteSeasonSafely(seasonId: String) {
        detachChaptersFromSeason(seasonId)
        detachArcsFromSeason(seasonId)
        deleteSeason(seasonId)
    }

    // ------------------------------------------------------------------- Arc
    @Query("SELECT * FROM arc WHERE volumeId = :volumeId ORDER BY sortOrder ASC, number ASC")
    abstract fun observeArcs(volumeId: String): Flow<List<ArcEntity>>

    @Query("SELECT * FROM arc WHERE seasonId = :seasonId ORDER BY sortOrder ASC, number ASC")
    abstract fun observeArcsOfSeason(seasonId: String): Flow<List<ArcEntity>>

    @Query("SELECT * FROM arc WHERE id = :id")
    abstract suspend fun getArc(id: String): ArcEntity?

    @Upsert
    abstract suspend fun upsertArc(arc: ArcEntity)

    @Query("DELETE FROM arc WHERE id = :id")
    abstract suspend fun deleteArc(id: String)

    @Query("UPDATE chapter SET arcId = NULL WHERE arcId = :arcId")
    abstract suspend fun detachChaptersFromArc(arcId: String)

    /** Hapus Arc tanpa menghapus Bab; Bab dilepas ke level Volume/Season. */
    @Transaction
    open suspend fun deleteArcSafely(arcId: String) {
        detachChaptersFromArc(arcId)
        deleteArc(arcId)
    }

    // --------------------------------------------------------------- Chapter
    @Query("SELECT * FROM chapter WHERE volumeId = :volumeId ORDER BY sortOrder ASC, number ASC")
    abstract fun observeChapters(volumeId: String): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapter WHERE id = :id")
    abstract fun observeChapter(id: String): Flow<ChapterEntity?>

    @Query("SELECT * FROM chapter WHERE id = :id")
    abstract suspend fun getChapter(id: String): ChapterEntity?

    /** Riwayat (v0.9.23): bab yang terakhir diperbarui di seluruh proyek. */
    @Query("SELECT * FROM chapter ORDER BY updatedAt DESC LIMIT :limit")
    abstract suspend fun recentChapters(limit: Int): List<ChapterEntity>

    @Query("SELECT * FROM chapter WHERE arcId = :arcId ORDER BY number ASC")
    abstract suspend fun getChaptersOfArc(arcId: String): List<ChapterEntity>

    @Query("SELECT * FROM chapter WHERE seasonId = :seasonId ORDER BY sortOrder ASC, number ASC")
    abstract suspend fun getChaptersOfSeason(seasonId: String): List<ChapterEntity>

    @Upsert
    abstract suspend fun upsertChapter(chapter: ChapterEntity)

    @Query("DELETE FROM chapter WHERE id = :id")
    abstract suspend fun deleteChapter(id: String)

    @Query("UPDATE chapter SET volumeId = :volumeId, seasonId = :seasonId, arcId = :arcId WHERE id = :chapterId")
    abstract suspend fun moveChapter(chapterId: String, volumeId: String, seasonId: String?, arcId: String?)
}
