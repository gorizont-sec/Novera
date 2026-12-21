package com.novera.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.novera.app.data.db.dao.CharacterDao
import com.novera.app.data.db.dao.CrossRefDao
import com.novera.app.data.db.dao.MusicDao
import com.novera.app.data.db.dao.NoteDao
import com.novera.app.data.db.dao.SeriesDao
import com.novera.app.data.db.dao.StructureDao
import com.novera.app.data.db.dao.TrashDao
import com.novera.app.data.db.dao.WorldDao
import com.novera.app.data.db.entity.ArcEntity
import com.novera.app.data.db.entity.ChapterEntity
import com.novera.app.data.db.entity.CharacterAppearanceEntity
import com.novera.app.data.db.entity.CharacterEntity
import com.novera.app.data.db.entity.CrossRefEntity
import com.novera.app.data.db.entity.MusicFavoriteEntity
import com.novera.app.data.db.entity.MusicPlaylistEntity
import com.novera.app.data.db.entity.MusicPlaylistTrackEntity
import com.novera.app.data.db.entity.MusicQueueItemEntity
import com.novera.app.data.db.entity.MusicQueueStateEntity
import com.novera.app.data.db.entity.MusicRecentEntity
import com.novera.app.data.db.entity.NoteEntity
import com.novera.app.data.db.entity.SeasonEntity
import com.novera.app.data.db.entity.SeriesEntity
import com.novera.app.data.db.entity.TimelineEventEntity
import com.novera.app.data.db.entity.TrashEntryEntity
import com.novera.app.data.db.entity.VolumeEntity
import com.novera.app.data.db.entity.VolumeRosterEntity
import com.novera.app.data.db.entity.WorldEntryEntity

/**
 * Database offline-first Novera — schema v3.
 * v0.9.23 menambah tabel `trash_entry`; v0.9.24 menambah kolom Catatan di tabel itu.
 *
 * CATATAN KEAMANAN DATA:
 * - exportSchema = true; schema JSON dihasilkan KSP ke `app/schemas` dan diunggah CI.
 * - Tidak ada fallbackToDestructiveMigration di builder ini (dijaga tools/check_room_safety.py).
 */
@Database(
    entities = [
        SeriesEntity::class,
        VolumeEntity::class,
        SeasonEntity::class,
        ArcEntity::class,
        ChapterEntity::class,
        CharacterEntity::class,
        CharacterAppearanceEntity::class,
        VolumeRosterEntity::class,
        WorldEntryEntity::class,
        TimelineEventEntity::class,
        NoteEntity::class,
        CrossRefEntity::class,
        MusicPlaylistEntity::class,
        MusicPlaylistTrackEntity::class,
        MusicFavoriteEntity::class,
        MusicRecentEntity::class,
        MusicQueueStateEntity::class,
        MusicQueueItemEntity::class,
        TrashEntryEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class NoveraDatabase : RoomDatabase() {

    abstract fun seriesDao(): SeriesDao
    abstract fun structureDao(): StructureDao
    abstract fun characterDao(): CharacterDao
    abstract fun worldDao(): WorldDao
    abstract fun noteDao(): NoteDao
    abstract fun crossRefDao(): CrossRefDao
    abstract fun musicDao(): MusicDao
    abstract fun trashDao(): TrashDao

    companion object {
        const val DB_NAME = "novera.db"

        @Volatile
        private var instance: NoveraDatabase? = null

        /** Instance produksi (lazy; tidak membuka DB di main thread sampai benar-benar dipakai). */
        fun get(context: Context): NoveraDatabase =
            instance ?: synchronized(this) {
                instance ?: build(context.applicationContext).also { instance = it }
            }

        /** Builder eksplisit untuk DI dan test. Tidak ada fallback destruktif. */
        fun build(context: Context): NoveraDatabase =
            Room.databaseBuilder(context.applicationContext, NoveraDatabase::class.java, DB_NAME)
                .addMigrations(*Migrations.ALL)
                .build()
    }
}
