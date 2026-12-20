package com.novera.app.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.novera.app.data.db.entity.SeriesEntity
import com.novera.app.data.db.relation.SeriesWithVolumes
import kotlinx.coroutines.flow.Flow

@Dao
interface SeriesDao {

    @Query("SELECT * FROM series WHERE ownerId = :ownerId ORDER BY sortOrder ASC, updatedAt DESC")
    fun observeByOwner(ownerId: String): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE id = :id")
    fun observeById(id: String): Flow<SeriesEntity?>

    @Transaction
    @Query("SELECT * FROM series WHERE id = :id")
    fun observeWithVolumes(id: String): Flow<SeriesWithVolumes?>

    @Query("SELECT * FROM series WHERE id = :id")
    suspend fun getById(id: String): SeriesEntity?

    @Query("SELECT * FROM series WHERE ownerId = :ownerId ORDER BY sortOrder ASC, updatedAt DESC")
    suspend fun getByOwner(ownerId: String): List<SeriesEntity>

    @Query("SELECT COUNT(*) FROM series WHERE ownerId = :ownerId")
    suspend fun countByOwner(ownerId: String): Int

    /** Riwayat (v0.9.23): Series yang terakhir diperbarui. */
    @Query("SELECT * FROM series WHERE ownerId = :ownerId ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun recentSeries(ownerId: String, limit: Int): List<SeriesEntity>

    @Upsert
    suspend fun upsert(series: SeriesEntity)

    @Query("DELETE FROM series WHERE id = :id")
    suspend fun deleteById(id: String)
}
