package com.novera.app.util

import android.content.Context
import android.content.SharedPreferences

/**
 * BackupPrefs (v0.9.35) — pengaturan & status cadangan ZIP yang BENAR-BENAR
 * tersimpan (SharedPreferences), menggantikan `BackupState` simulasi.
 *
 * Semua pilihan di layar Cadangan (Pengaturan) dan Manajemen Berkas membaca /
 * menulis lewat objek ini:
 * - Auto-backup ON/OFF + frekuensi (15 mnt / 30 mnt / 1 jam / 6 jam / 12 jam /
 *   Harian / Mingguan / Manual saja) — setiap perubahan MENYUSUN ULANG
 *   `WorkManager` lewat `BackupScheduler.schedule(context)` (lihat `save`).
 * - Retensi otomatis (5/10/20/30/Tanpa batas) — pemangkasan HANYA menyentuh
 *   `*_auto.zip`; `*_manual.zip` tidak pernah dihapus otomatis.
 * - "Backup hanya saat berubah" (signature data via `NovelStore.dataSignature`).
 * - Backup cepat saat menulis (setiap 5/10/15 menit selama Editor aktif).
 * - Status cadangan terakhir: epoch, nama berkas, ukuran, hash data.
 *
 * Objek ini TIDAK diimpor langsung dari `ui/` lewat jalur terlarang — ada di
 * `util/` (pola sama seperti `MusicPrefs`).
 */
object BackupPrefs {

    enum class BackupMode { AUTO, MANUAL }

    enum class Freq(val minutes: Long, val label: String) {
        M15(15L, "Setiap 15 menit"),
        M30(30L, "Setiap 30 menit"),
        H1(60L, "Setiap 1 jam"),
        H6(360L, "Setiap 6 jam"),
        H12(720L, "Setiap 12 jam"),
        DAILY(1440L, "Harian"),
        WEEKLY(10080L, "Mingguan"),
        MANUAL(0L, "Manual saja");

        companion object {
            fun from(name: String?, fallback: Freq = MANUAL): Freq =
                entries.firstOrNull { it.name == name } ?: fallback
        }
    }

    /** Satu snapshot pengaturan yang mudah dibaca UI. */
    data class Snapshot(
        val autoEnabled: Boolean,
        val freq: Freq,
        val retentionCount: Int,          // 5/10/20/30, 0 = tanpa batas
        val onlyWhenChanged: Boolean,
        val editQuickBackup: Boolean,
        val editBackupMinutes: Int,       // 5/10/15; 0 = nonaktif
        val lastBackupEpochMs: Long,
        val lastBackupName: String,
        val lastBackupSizeBytes: Long,
        val lastDataHash: String
    )

    private const val PREFS = "novera_backup"
    private const val KEY_AUTO = "auto_enabled"
    private const val KEY_FREQ = "freq"
    private const val KEY_RETENTION = "retention_count"
    private const val KEY_ONLY_CHANGED = "only_when_changed"
    private const val KEY_EDIT_QUICK = "edit_quick_backup"
    private const val KEY_EDIT_MINUTES = "edit_backup_minutes"
    private const val KEY_LAST_EPOCH = "last_backup_epoch"
    private const val KEY_LAST_NAME = "last_backup_name"
    private const val KEY_LAST_SIZE = "last_backup_size"
    private const val KEY_LAST_HASH = "last_data_hash"

    @Volatile
    private var prefs: SharedPreferences? = null

    fun bind(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    prefs = context.applicationContext
                        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                }
            }
        }
    }

    private fun sp(context: Context? = null): SharedPreferences =
        prefs ?: run {
            bind(context ?: throw IllegalStateException("BackupPrefs belum diikat (bind)"))
            prefs!!
        }

    fun get(context: Context? = null): Snapshot {
        val p = sp(context)
        return Snapshot(
            autoEnabled = p.getBoolean(KEY_AUTO, false),
            freq = Freq.from(p.getString(KEY_FREQ, null)),
            retentionCount = p.getInt(KEY_RETENTION, 10),
            onlyWhenChanged = p.getBoolean(KEY_ONLY_CHANGED, true),
            editQuickBackup = p.getBoolean(KEY_EDIT_QUICK, false),
            editBackupMinutes = p.getInt(KEY_EDIT_MINUTES, 0),
            lastBackupEpochMs = p.getLong(KEY_LAST_EPOCH, 0L),
            lastBackupName = p.getString(KEY_LAST_NAME, "") ?: "",
            lastBackupSizeBytes = p.getLong(KEY_LAST_SIZE, 0L),
            lastDataHash = p.getString(KEY_LAST_HASH, "") ?: ""
        )
    }

    /** Simpan pengaturan; bila frekuensi berubah, penjadwal ikut disusun ulang. */
    fun save(
        context: Context,
        autoEnabled: Boolean? = null,
        freq: Freq? = null,
        retentionCount: Int? = null,
        onlyWhenChanged: Boolean? = null,
        editQuickBackup: Boolean? = null,
        editBackupMinutes: Int? = null
    ): Snapshot {
        val p = sp(context)
        val before = get(context)
        val editor = p.edit()
        autoEnabled?.let { editor.putBoolean(KEY_AUTO, it) }
        freq?.let { editor.putString(KEY_FREQ, it.name) }
        retentionCount?.let { editor.putInt(KEY_RETENTION, it) }
        onlyWhenChanged?.let { editor.putBoolean(KEY_ONLY_CHANGED, it) }
        editQuickBackup?.let { editor.putBoolean(KEY_EDIT_QUICK, it) }
        editBackupMinutes?.let { editor.putInt(KEY_EDIT_MINUTES, it) }
        editor.apply()
        val next = get(context)
        // Penjadwalan disusun ulang SETIAP perubahan auto/frekuensi — pilihan
        // langsung aktif tanpa restart (dulu: jadwal tidak pernah berubah).
        if (before.autoEnabled != next.autoEnabled || before.freq != next.freq) {
            runCatching { BackupScheduler.schedule(context) }
        }
        return next
    }

    /** Catat hasil backup berhasil (dipanggil BackupRunner setelah ZIP sah tersimpan). */
    fun markBackupDone(context: Context, mode: BackupMode, name: String, sizeBytes: Long) {
        sp(context).edit()
            .putLong(KEY_LAST_EPOCH, System.currentTimeMillis())
            .putString(KEY_LAST_NAME, name)
            .putLong(KEY_LAST_SIZE, sizeBytes)
            .putString(KEY_LAST_HASH, com.novera.app.data.NovelStore.dataSignature())
            .putString(KEY_LAST_MODE, mode.name)
            .apply()
    }

    private const val KEY_LAST_MODE = "last_backup_mode"

    /** Mode cadangan terakhir (AUTO/MANUAL) untuk kartu status. */
    fun lastBackupMode(context: Context? = null): BackupMode =
        runCatching { BackupMode.valueOf(sp(context).getString(KEY_LAST_MODE, null) ?: "") }
            .getOrDefault(BackupMode.MANUAL)
}
