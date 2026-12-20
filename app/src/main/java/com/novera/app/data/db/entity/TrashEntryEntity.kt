package com.novera.app.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Tempat Sampah (v0.9.23) — schema v2.
 *
 * Isi baris ini adalah SALINAN lengkap Bab yang dihapus, supaya bab bisa dibuat
 * kembali tanpa kehilangan naskah. Tidak ada ForeignKey: Volume asal boleh saja
 * sudah tidak ada; saat itu terjadi pemulihan ditolak dengan pesan jujur.
 */
@Entity(
    tableName = "trash_entry",
    indices = [Index("deletedAt")]
)
data class TrashEntryEntity(
    @PrimaryKey val id: String,
    val kind: String = "CHAPTER",
    val title: String = "",
    val subtitle: String = "",
    val volumeId: String? = null,
    val seasonId: String? = null,
    val arcId: String? = null,
    val chapterKind: String? = null,
    val chapterNumber: Int? = null,
    val content: String = "",
    val status: String = "draft",
    val synopsis: String = "",
    val wordCount: Int = 0,
    val deletedAt: Long = 0L
)
