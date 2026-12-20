package com.novera.app.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Kebijakan migrasi Novera:
 * - Setiap perubahan schema WAJIB menaikkan version dan menambah Migration eksplisit + tes.
 * - DILARANG memakai fallbackToDestructiveMigration/OnDowngrade. Data naskah tidak boleh hilang.
 * - v1 adalah baseline awal.
 * - v1 -> v2 (v0.9.23): tabel `trash_entry` untuk Tempat Sampah. Hanya MENAMBAH tabel
 *   dan indeks; tidak ada kolom lama yang diubah atau dihapus.
 */
object Migrations {

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `trash_entry` (" +
                    "`id` TEXT NOT NULL, " +
                    "`kind` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`subtitle` TEXT NOT NULL, " +
                    "`volumeId` TEXT, " +
                    "`seasonId` TEXT, " +
                    "`arcId` TEXT, " +
                    "`chapterKind` TEXT, " +
                    "`chapterNumber` INTEGER, " +
                    "`content` TEXT NOT NULL, " +
                    "`status` TEXT NOT NULL, " +
                    "`synopsis` TEXT NOT NULL, " +
                    "`wordCount` INTEGER NOT NULL, " +
                    "`deletedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_trash_entry_deletedAt` " +
                    "ON `trash_entry` (`deletedAt`)"
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}
