package com.novera.app.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.novera.app.data.db.entity.TrashEntryEntity
import kotlinx.coroutines.flow.Flow

/** Tempat Sampah (v0.9.23): daftar bab terhapus, urut dari yang paling baru. */
@Dao
interface TrashDao {

    @Query("SELECT * FROM trash_entry ORDER BY deletedAt DESC")
    fun observeAll(): Flow<List<TrashEntryEntity>>

    @Query("SELECT * FROM trash_entry WHERE id = :id")
    suspend fun getById(id: String): TrashEntryEntity?

    @Upsert
    suspend fun upsert(entry: TrashEntryEntity)

    @Query("DELETE FROM trash_entry WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM trash_entry")
    suspend fun clear()
}
