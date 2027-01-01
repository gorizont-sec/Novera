package com.novera.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.TextView
import androidx.documentfile.provider.DocumentFile
import com.novera.app.R
import com.novera.app.data.ChKind
import com.novera.app.data.Character
import com.novera.app.data.NovelStore
import com.novera.app.data.Series
import com.novera.app.data.Season
import com.novera.app.data.Volume
import com.novera.app.data.db.entity.ArcEntity
import com.novera.app.data.db.entity.ChapterEntity
import com.novera.app.data.db.entity.CharacterEntity
import com.novera.app.data.db.entity.NoteEntity
import com.novera.app.data.db.entity.SeasonEntity
import com.novera.app.data.db.entity.SeriesEntity
import com.novera.app.data.db.entity.TimelineEventEntity
import com.novera.app.data.db.entity.VolumeEntity
import com.novera.app.data.db.entity.VolumeRosterEntity
import com.novera.app.data.db.entity.WorldEntryEntity
import com.novera.app.data.db.StringListCodec
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * BackupRunner (v0.9.40) — jembatan Android untuk sistem cadangan ZIP:
 * - tulis ZIP ATOMIK (cacheDir dulu → verifikasi → stream ke folder SAF), jadi
 *   crash di tengah jalan tidak pernah merusak arsip lama;
 * - daftar / hapus / bagikan berkas cadangan di folder SAF pilihan pengguna;
 * - pemulihan penuh (manifest + fallback arsip lama) dengan progres nyata,
 *   verifikasi checksum, dan ringkasan hasil.
 *
 * Seluruh fungsi I/O WAJIB dipanggil dari dispatcher background (Dispatchers.IO).
 */
object BackupRunner {

    private const val MAX_TOTAL_BYTES = 256L * 1024L * 1024L   // batas aman baca ZIP
    private const val MAX_ENTRIES = 20_000
    private const val COVER_W = 480
    private const val COVER_H = 720
    private const val PORTRAIT = 240

    // ------------------------------------------------------- folder & izin SAF

    /**
     * Validasi folder terikat: izin persisten baca+tulis masih hidup DAN
     * `DocumentFile` masih ada & bisa ditulis. Dipanggil SEBELUM setiap backup /
     * scan supaya izin dicabut terdeteksi (bukan gagal senyap).
     */
    fun folderValid(context: Context): Boolean {
        val uri = LibraryFolder.uri ?: return false
        return runCatching {
            val alive = context.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission && it.isWritePermission
            }
            if (!alive) return@runCatching false
            val df = DocumentFile.fromTreeUri(context, uri) ?: return@runCatching false
            df.exists() && df.canRead() && df.canWrite()
        }.getOrDefault(false)
    }

    private fun treeDoc(folder: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(
        folder, DocumentsContract.getTreeDocumentId(folder)
    )

    // ----------------------------------------------------------- daftar berkas

    /**
     * Daftar semua cadangan ZIP di folder pilihan: pola baru `NoveraBackup_*`
     * dan pola lama `Novera-backup-*` (dilindungi seperti MANUAL).
     */
    fun listBackups(context: Context, folder: Uri? = LibraryFolder.uri): List<NoveraBackup.BackupFile> {
        val tree = folder ?: return emptyList()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree, DocumentsContract.getTreeDocumentId(tree)
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE
        )
        val out = mutableListOf<NoveraBackup.BackupFile>()
        runCatching {
            context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1) ?: continue
                    val size = cursor.getLong(2)
                    val docId = cursor.getString(0)
                    val mode = when {
                        NoveraBackup.modeOf(name) != null -> NoveraBackup.modeOf(name)!!
                        name.startsWith("Novera-backup-") -> BackupPrefs.BackupMode.MANUAL
                        else -> continue
                    }
                    val epoch = NoveraBackup.epochOf(name)
                        ?: legacyEpochOf(name)
                        ?: 0L
                    out += NoveraBackup.BackupFile(
                        name = name,
                        epochMs = epoch,
                        mode = mode,
                        sizeBytes = size
                    )
                    // docId disimpan via peta terpisah saat aksi (lookup by name).
                    _docIds[name] = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
                }
            }
        }
        return out.sortedByDescending { it.epochMs }
    }

    private val _docIds = HashMap<String, Uri>()

    /** URI dokumen SAF untuk satu nama berkas cadangan (hasil [listBackups] terakhir). */
    fun documentUriOf(name: String): Uri? = _docIds[name]

    fun deleteBackup(context: Context, name: String): Boolean {
        val docUri = _docIds[name] ?: return false
        return runCatching { DocumentsContract.deleteDocument(context.contentResolver, docUri) }
            .getOrDefault(false)
    }

    private fun legacyEpochOf(name: String): Long? = runCatching {
        val m = Regex("Novera-backup-(\\d{8}-\\d{4})").find(name) ?: return@runCatching null
        SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).parse(m.groupValues[1])?.time
    }.getOrNull()

    // -------------------------------------------------------------- tulis ZIP

    /**
     * Jalankan backup SEKARANG. Langkah:
     * 1. validasi folder (izin dicabut → gagal jelas, bukan senyap);
     * 2. susun manifest + entri ZIP dari `NovelStore` (teks, gambar, JSON, checksum);
     * 3. tulis ke `cacheDir` dulu → verifikasi (entri > 0, ukuran > 0);
     * 4. stream ke folder SAF dengan nama `NoveraBackup_..._auto/manual.zip`;
     * 5. catat status di [BackupPrefs] + pangkas retensi `*_auto.zip`.
     * Mengembalikan `Result` berisi (nama berkas, ukuran byte).
     */
    fun runBackup(context: Context, mode: BackupPrefs.BackupMode): Result<Pair<String, Long>> = runCatching {
        val folder = LibraryFolder.uri
            ?: throw IllegalStateException("Folder penyimpanan belum dipilih")
        if (!folderValid(context)) throw IllegalStateException("Izin folder tidak berlaku — pilih ulang folder")

        val epoch = System.currentTimeMillis()
        val manifest = manifestFromStore(epoch, mode.name.lowercase(Locale.ROOT))
        val contentMap = NovelStore.chapters.associate { it.id to it.content }
        val coverImages = HashMap<String, ByteArray>()
        val volumeCoverImages = HashMap<String, ByteArray>()
        val portraitImages = HashMap<String, ByteArray>()
        NovelStore.series.forEach { s -> coverImages[s.id] = coverBytes(context, s) }
        NovelStore.volumes.forEach { v -> volumeCoverImages[v.id] = coverBytes(context, v.title, v.cover, v.coverPath) }
        NovelStore.characters.forEach { k -> portraitImages[k.id] = portraitBytes(context, k) }

        val entries = NoveraBackup.planEntries(
            manifest, contentMap, coverImages, volumeCoverImages, portraitImages,
            settingsJson(context)
        )
        if (entries.size < 2) throw IllegalStateException("Tidak ada data untuk dicadangkan")

        // 1) tulis dulu di cacheDir (atomic-staging)
        val staging = File(context.cacheDir, "backup_staging")
        staging.mkdirs()
        val tmp = File(staging, "pending.zip")
        val size: Long = ZipOutputStream(tmp.outputStream().buffered()).use { zip ->
            for (entry in entries) {
                zip.putNextEntry(ZipEntry(entry.path))
                if (entry.text != null) zip.write(entry.text.toByteArray(Charsets.UTF_8))
                else zip.write(entry.bytes ?: ByteArray(0))
                zip.closeEntry()
            }
            tmp.length()
        }
        if (size <= 0L) throw IllegalStateException("ZIP staging kosong")

        // 2) stream ke folder SAF (hapus nama sama dulu supaya tidak numpuk "(1)")
        val resolver = context.contentResolver
        val name = NoveraBackup.backupName(epoch, mode)
        val old = listBackups(context, folder).firstOrNull { it.name.equals(name, true) }
        if (old != null) deleteBackup(context, old.name)
        val created = DocumentsContract.createDocument(resolver, treeDoc(folder), "application/zip", name)
            ?: throw IllegalStateException("Folder menolak pembuatan berkas ZIP")
        resolver.openOutputStream(created, "w")?.use { out ->
            tmp.inputStream().use { it.copyTo(out) }
        } ?: throw IllegalStateException("Berkas ZIP tidak bisa dibuka untuk ditulis")
        tmp.delete()

        // 3) catat status + pangkas retensi otomatis
        BackupPrefs.markBackupDone(context, mode, name, size)
        val snapshot = BackupPrefs.get(context)
        val pruned = NoveraBackup.prunePlan(listBackups(context, folder), snapshot.retentionCount)
        pruned.forEach { deleteBackup(context, it.name) }
        // v0.9.37: auto-backup melaporkan dirinya lewat notifikasi sistem (logo Novera);
        // backup manual di layar sudah terlihat pengguna, jadi hanya dicatat ke aktivitas.
        val sizeLabel = LibraryArchive.sizeLabel(size)
        if (mode == BackupPrefs.BackupMode.AUTO) NoveraNotifications.backupDone(context, name, sizeLabel)
        else NoveraNotifications.log(
            context,
            context.getString(R.string.notif_backup_manual_title),
            context.getString(R.string.notif_backup_ok_body, name, sizeLabel)
        )
        name to size
    }

    /** Manifest penuh dari keadaan `NovelStore` saat ini (domain → entity). */
    fun manifestFromStore(epochMs: Long, mode: String): NoveraBackup.Manifest {
        val series = NovelStore.series.mapIndexed { i, s -> seriesEntity(s, i) }
        val volumes = NovelStore.volumes.mapIndexed { i, v -> volumeEntity(v, i) }
        val seasons = NovelStore.seasons.map { seasonEntity(it) }
        val arcs = NovelStore.arcs.map { arcEntity(it) }
        val chapters = NovelStore.chapters.map { chapterEntity(it) }
        val characters = NovelStore.characters.map { characterEntity(it) }
        val roster = NovelStore.volChars.map { VolumeRosterEntity(it.volId, it.chId, it.roleInVol, null, 0) }
        val world = NovelStore.world.map { worldEntity(it) }
        val timeline = NovelStore.timeline.map { timelineEntity(it) }
        val notesList = NovelStore.notes.map { noteEntity(it) }
        return NoveraBackup.Manifest(
            createdAtMs = epochMs, appVersion = currentVersion(), mode = mode,
            series = series, volumes = volumes, seasons = seasons, arcs = arcs,
            chapters = chapters, characters = characters, roster = roster,
            world = world, timeline = timeline, notes = notesList
        )
    }

    fun currentVersion(): String = runCatching {
        val info = Class.forName("com.novera.app.BuildConfig")
            .getField("VERSION_NAME").get(null) as String
        info
    }.getOrDefault("0.9.40")

    /**
     * v0.9.40: pengaturan non-rahasia untuk `PENGATURAN_NOVERA/pengaturan.json`.
     * TIDAK memuat token, kredensial, atau google-services.json.
     */
    private fun settingsJson(context: Context): String {
        val prefs = BackupPrefs.get(context)
        return org.json.JSONObject()
            .put("appVersion", currentVersion())
            .put("autoBackup", prefs.autoEnabled)
            .put("frekuensi", prefs.freq.label)
            .put("retensiAutoZip", if (prefs.retentionCount <= 0) "Tanpa batas" else "${prefs.retentionCount} terbaru")
            .put("backupSaatBerubah", prefs.onlyWhenChanged)
            .put("backupSaatMenulis", if (prefs.editBackupMinutes > 0) "${prefs.editBackupMinutes} menit" else "Nonaktif")
            .put("folderCadangan", LibraryFolder.name)
            .put("tema", com.novera.app.data.Flags.theme)
            .put("catatan", "Berkas ini tidak berisi kredensial, token, atau rahasia apa pun.")
            .toString(2)
    }

    // ------------------------------------------------------- mapping domain→entity

    private fun parseDate(text: String): Long = runCatching {
        SimpleDateFormat("d MMM yyyy", Locale("in", "ID")).parse(text)?.time ?: 0L
    }.getOrDefault(0L)

    private fun seriesEntity(s: Series, index: Int) = SeriesEntity(
        id = s.id, ownerId = "local", title = s.title, description = s.desc,
        status = s.status, language = s.lang,
        genresJson = StringListCodec.encode(s.genre), tagsJson = StringListCodec.encode(s.tags),
        coverPath = s.coverPath,
        createdAt = parseDate(s.created), updatedAt = parseDate(s.updated), sortOrder = index
    )

    private fun volumeEntity(v: Volume, index: Int) = VolumeEntity(
        id = v.id, seriesId = v.seriesId, number = v.no, title = v.title,
        synopsis = v.synopsis, status = v.status, useSeason = v.useSeason,
        coverPath = v.coverPath,
        createdAt = parseDate(v.created), updatedAt = parseDate(v.updated), sortOrder = index
    )

    private fun seasonEntity(s: Season) = SeasonEntity(
        id = s.id, volumeId = s.volId, number = s.no, title = s.title,
        summary = s.summary, status = s.status
    )

    private fun arcEntity(a: com.novera.app.data.Arc) = ArcEntity(
        id = a.id, volumeId = a.volumeId ?: NovelStore.volumeOfSeason(a.seasonId)?.id ?: "",
        seasonId = a.seasonId, number = a.no, title = a.title, summary = a.summary,
        goal = a.goal, period = a.period, status = a.status, notes = a.notes
    )

    private fun chapterEntity(c: com.novera.app.data.Chapter) = ChapterEntity(
        id = c.id, volumeId = c.volId, seasonId = c.seasonId, arcId = c.arcId,
        kind = c.kind.name, number = c.no, title = c.title, synopsis = c.synopsis,
        status = c.status, wordCount = c.words, content = c.content,
        contentFormatVersion = 1, notes = c.notes,
        createdAt = parseDate(c.created), updatedAt = parseDate(c.updated)
    )

    private fun characterEntity(k: Character) = CharacterEntity(
        id = k.id, seriesId = k.seriesId, name = k.name, alias = k.alias, role = k.role,
        status = k.status, age = k.age, origin = k.origin, job = k.job,
        appearance = k.appearance, personality = k.personality, background = k.background,
        goals = k.goals, skills = k.skills, notes = k.notes, portraitPath = k.portraitPath
    )

    private fun worldEntity(w: com.novera.app.data.WorldEntry) = WorldEntryEntity(
        id = w.id, seriesId = NovelStore.series.firstOrNull()?.id ?: "",
        category = w.cat, name = w.name, description = w.desc, notes = w.notes
    )

    private fun timelineEntity(t: com.novera.app.data.TimelineEvent) = TimelineEventEntity(
        id = t.id, seriesId = NovelStore.series.firstOrNull()?.id ?: "",
        period = t.period, name = t.name, description = t.desc
    )

    private fun noteEntity(n: com.novera.app.data.Note) = NoteEntity(
        id = n.id, ownerId = "local", seriesId = null,
        title = n.title, body = n.body, pinned = n.pinned,
        createdAt = parseDate(n.updated), updatedAt = parseDate(n.updated)
    )

    // ---------------------------------------------------------------- gambar

    /** Byte JPEG sampul: gambar nyata bila ada (`coverPath`), render gradien bila tidak. */
    private fun coverBytes(
        context: Context, title: String, variant: Int, coverPath: String?
    ): ByteArray {
        coverPath?.let { p ->
            val f = File(p)
            if (f.exists() && f.length() > 0) return runCatching { f.readBytes() }.getOrDefault(ByteArray(0))
        }
        return runCatching {
            val view = com.novera.app.util.CoverArt(context).apply {
                this.variant = variant
                this.title = title
            }
            renderView(view, COVER_W, COVER_H)
        }.getOrDefault(ByteArray(0))
    }

    private fun coverBytes(context: Context, s: Series): ByteArray =
        coverBytes(context, s.title, s.cover, s.coverPath)

    /** Byte JPEG potret karakter: berkas nyata bila ada, avatar inisial bila tidak. */
    private fun portraitBytes(context: Context, k: Character): ByteArray {
        k.portraitPath?.let { p ->
            val f = File(p)
            if (f.exists() && f.length() > 0) return runCatching { f.readBytes() }.getOrDefault(ByteArray(0))
        }
        return runCatching {
            val tv = TextView(context).apply {
                text = Ext.initials(k.name)
                gravity = android.view.Gravity.CENTER
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 40f)
                setTextColor(0xFFF2E8CF.toInt())
                setBackgroundResource(
                    context.resources.getIdentifier("bg_avatar_${k.portrait % 5}", "drawable", context.packageName)
                        .takeIf { it != 0 } ?: com.novera.app.R.drawable.bg_avatar_0
                )
            }
            renderView(tv, PORTRAIT, PORTRAIT)
        }.getOrDefault(ByteArray(0))
    }

    private fun renderView(view: android.view.View, w: Int, h: Int): ByteArray {
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = java.io.ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        bmp.recycle()
        return out.toByteArray()
    }

    // --------------------------------------------------------------- baca ZIP

    /** Baca SEMUA entri ZIP (teks + gambar) ke peta jalur → bytes (terbatas aman). */
    fun readZipEntries(context: Context, uri: Uri): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input.buffered()).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null && out.size < MAX_ENTRIES) {
                    val bytes = zip.readBytes()
                    total += bytes.size
                    if (total > MAX_TOTAL_BYTES) break
                    if (!entry.isDirectory && bytes.isNotEmpty()) {
                        out[entry.name] = bytes
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } ?: throw IllegalStateException("ZIP tidak bisa dibaca")
        return out
    }

    /**
     * Ringkasan cepat untuk dialog temuan cadangan: (tanggal, ukuran, ringkasan isi)
     * — membaca hanya `novera_manifest.json` bila ada, tanpa ekstraksi berat.
     */
    fun summaryOf(context: Context, uri: Uri, name: String, sizeBytes: Long): NoveraBackup.BackupFile? {
        val mode = NoveraBackup.modeOf(name) ?: BackupPrefs.BackupMode.MANUAL
        val epoch = NoveraBackup.epochOf(name) ?: legacyEpochOf(name) ?: 0L
        _docIds[name] = uri
        return NoveraBackup.BackupFile(name, epoch, mode, sizeBytes)
    }

    /**
     * Baca HANYA `novera_manifest.json` dari ZIP (stream berhenti di entri itu) —
     * dipakai dialog "Cadangan ditemukan" agar cepat tanpa ekstraksi penuh.
     * v0.9.40: cocokkan dengan `endsWith` karena manifest kini berada di dalam
     * folder `Novera_Backup/` (schema 2); arsip lama tanpa awalan tetap ketemu.
     */
    fun readManifestJson(context: Context, uri: Uri?): org.json.JSONObject? {
        if (uri == null) return null
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input.buffered()).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (entry.name.trimStart('/').endsWith(NoveraBackup.MANIFEST_NAME, true)) {
                            return@runCatching org.json.JSONObject(String(zip.readBytes(), Charsets.UTF_8))
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                    null
                }
            }
        }.getOrNull()
    }

    /** Salin ZIP ke cacheDir/shared dan mulai ACTION_SEND (Share / Export). */
    fun shareBackup(context: Context, name: String): Boolean {
        val docUri = _docIds[name] ?: return false
        return runCatching {
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val target = File(dir, safe)
            context.contentResolver.openInputStream(docUri)?.use { input ->
                target.outputStream().use { input.copyTo(it) }
            } ?: return@runCatching false
            val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(android.content.Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(
                    context, "${context.packageName}.fileprovider", target))
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(android.content.Intent.createChooser(share, "Bagikan $name"))
            true
        }.getOrDefault(false)
    }

    // ------------------------------------------------------------- pemulihan

    /**
     * Pulihkan ZIP ke `NovelStore`. [onProgress] menerima teks seperti
     * "Memulihkan Bab 5/42…" — pemanggil wajib meneruskannya ke main thread
     * bila teks itu dipakai untuk memperbarui dialog (lihat RestoreOffer).
     *
     * v0.9.40: mengembalikan [NoveraBackup.RestoreResult] berisi jumlah tiap jenis
     * data + jumlah gambar + peringatan checksum + daftar langkah yang gagal,
     * dipakai dialog "Pemulihan selesai". Aman terhadap ZIP rusak.
     */
    fun restore(
        context: Context,
        zipUri: Uri,
        onProgress: (String) -> Unit = {}
    ): Result<NoveraBackup.RestoreResult> = runCatching {
        onProgress("Membaca arsip…")
        val entries = readZipEntries(context, zipUri)
        if (entries.isEmpty()) throw IllegalStateException("ZIP kosong atau rusak")
        onProgress("Memeriksa integritas arsip…")
        val badChecksums = NoveraBackup.checksumMismatches(entries)
        val payload = NoveraBackup.restorePayloadFrom(entries)
            ?: throw IllegalStateException("Arsip tidak dikenali sebagai cadangan Novera")
        val result = kotlinx.coroutines.runBlocking {
            NovelStore.restoreFull(payload) { msg -> onProgress(msg) }
        }
        result.copy(checksumWarnings = badChecksums)
    }
}
