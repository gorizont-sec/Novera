package com.novera.app.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.novera.app.data.db.entity.NoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {

    @Query("SELECT * FROM note WHERE ownerId = :ownerId ORDER BY pinned DESC, updatedAt DESC")
    fun observeByOwner(ownerId: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM note WHERE id = :id")
    fun observeById(id: String): Flow<NoteEntity?>

    @Query("SELECT * FROM note WHERE id = :id")
    suspend fun getById(id: String): NoteEntity?

    /** Riwayat (v0.9.23): catatan yang terakhir diperbarui. */
    @Query("SELECT * FROM note WHERE ownerId = :ownerId ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun recentNotes(ownerId: String, limit: Int): List<NoteEntity>

    @Upsert
    suspend fun upsert(note: NoteEntity)

    @Query("DELETE FROM note WHERE id = :id")
    suspend fun deleteById(id: String)
}
