package com.novera.app.util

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
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * NoveraBackup (v0.9.40) — format arsip cadangan ZIP Novera yang lossless,
 * rapi dibaca manusia (ZArchiver / penjelajah PC), dan 100% bisa dipulihkan.
 *
 * Nama berkas: `NoveraBackup_YYYYMMDD_HHmmss_auto.zip` / `..._manual.zip`
 * (stempel waktu ZONA WAKTU PERANGKAT, bukan UTC, supaya nama berkas dan
 * tampilan "Backup terakhir" selalu sama).
 *
 * Struktur dalam ZIP (schema 2):
 * ```
 * Novera_Backup/
 * ├── novera_manifest.json      (schema, jalur relatif semua berkas, statistik)
 * ├── README_BACKUP.txt         (panduan manusiawi)
 * ├── CHECKSUMS.sha256          (SHA-256 setiap berkas)
 * ├── Catatan_Cepat/<Judul>.txt
 * ├── Series_01_<Judul>/
 * │   ├── Sampul.jpg · Genre.txt · Pendahuluan.txt
 * │   ├── INFO_SERIES/series.json
 * │   ├── INFO_KARAKTER/<Nama>.txt (+ <Nama>.jpg)
 * │   ├── WORLDBUILDING/<Kategori>/<Entri>.txt
 * │   ├── TIMELINE/timeline.json
 * │   ├── PLOT_DAN_STRUKTUR/struktur.json
 * │   ├── CATATAN_PENULIS/<Judul>.txt
 * │   └── Vol_01_<Judul>/…/Arc_01_<Judul>/01_<Bab>.txt
 * ├── TEMPLATE_NOVERA/ · PENGATURAN_NOVERA/ · MEDIA_BERSAMA/
 * ```
 *
 * AKAR BUG yang ditutup v0.9.40: penamaan folder Series saat MENULIS ZIP
 * memakai urutan judul (A–Z), tetapi saat MEMBACA memakai urutan array
 * manifest. Bila urutnya berbeda (mis. "Jdkdjdjd" dibuat setelah "Mirei"),
 * jalur `Sampul.jpg` tidak pernah cocok → semua gambar hilang setelah
 * restore. Kini:
 * 1. schema 2 mencantumkan jalur RELATIF tiap gambar/berkas di manifest;
 * 2. pembaca ZIP toleran awalan `Novera_Backup/`, kapitasi, dan garis miring;
 * 3. ada fallback pemindaian folder untuk arsip lama tanpa jalur eksplisit.
 *
 * Seluruh logika di sini MURNI Kotlin (tanpa Android API) supaya bisa diuji
 * di JVM: penamaan, manifest JSON, susunan entri ZIP, checksum, dan pemulihan.
 */
object NoveraBackup {

    const val MANIFEST_NAME = "novera_manifest.json"
    const val ROOT = "Novera_Backup"
    const val README_NAME = "README_BACKUP.txt"
    const val CHECKSUMS_NAME = "CHECKSUMS.sha256"
    const val ZIP_PREFIX = "NoveraBackup_"
    const val SCHEMA = 2

    // ------------------------------------------------------------- penamaan

    /** Format stempel waktu nama berkas — zona waktu PERANGKAT (konsisten dgn tampilan). */
    private fun stampFormat(tz: TimeZone = TimeZone.getDefault()): SimpleDateFormat =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).apply { timeZone = tz }

    /** Nama ZIP: `NoveraBackup_20261228_112530_manual.zip` (waktu lokal perangkat). */
    fun backupName(epochMs: Long, mode: BackupPrefs.BackupMode): String {
        val stamp = stampFormat().format(Date(epochMs))
        val tag = if (mode == BackupPrefs.BackupMode.AUTO) "auto" else "manual"
        return "${ZIP_PREFIX}${stamp}_${tag}.zip"
    }

    /** Mode dari nama berkas; null bila bukan pola `NoveraBackup_*`. */
    fun modeOf(fileName: String): BackupPrefs.BackupMode? {
        if (!fileName.startsWith(ZIP_PREFIX) || !fileName.endsWith(".zip")) return null
        return when {
            fileName.endsWith("_auto.zip") -> BackupPrefs.BackupMode.AUTO
            fileName.endsWith("_manual.zip") -> BackupPrefs.BackupMode.MANUAL
            else -> null
        }
    }

    /**
     * Epoch dari nama berkas; null bila pola waktu tidak cocok.
     * Dibaca sebagai waktu LOKAL (pasangan [backupName]). Arsip lama (v0.9.35–0.9.39)
 * memakai stempel UTC: bila hasil lokal berada di masa depan, dicoba ulang
     * sebagai UTC supaya urutan cadangan tetap masuk akal.
     */
    fun epochOf(fileName: String): Long? {
        if (!fileName.startsWith(ZIP_PREFIX) || fileName.length < ZIP_PREFIX.length + 15) return null
        val stamp = fileName.substring(ZIP_PREFIX.length, ZIP_PREFIX.length + 15)
        val local = runCatching {
            stampFormat().apply { isLenient = false }.parse(stamp)?.time
        }.getOrNull()
        if (local != null && local <= System.currentTimeMillis() + 12 * 3_600_000L) return local
        return runCatching {
            stampFormat(TimeZone.getTimeZone("UTC")).apply { isLenient = false }.parse(stamp)?.time
        }.getOrNull() ?: local
    }

    /** Segmen nama berkas aman (Unicode dipertahankan; karakter ilegal dibuang). */
    fun clean(raw: String, fallback: String = NovelArchive.FALLBACK): String =
        NovelArchive.clean(raw, fallback)

    private fun n2(v: Int): String = String.format(Locale.ROOT, "%02d", v)

    fun seriesDir(index: Int, title: String): String = "Series_${n2(index)}_${clean(title)}"
    fun volumeDir(no: Int, title: String): String = "Vol_${n2(no)}_${clean(title)}"
    fun seasonDir(no: Int, title: String): String = "Season_${n2(no)}_${clean(title)}"
    fun arcDir(no: Int, title: String): String = "Arc_${n2(no)}_${clean(title)}"

    /**
     * Nama berkas bab. `EPILOG.txt` ditulis huruf besar sesuai standar baru;
     * arsip lama berisi `Epilog.txt` tetap ketemu karena pembaca ZIP
     * tidak membedakan kapitasi (lihat [ZipIndex]).
     */
    fun chapterFile(chapter: ChapterEntity): String = when (chapter.kind) {
        "PROLOG" -> "Prolog.txt"
        "EPILOG" -> "EPILOG.txt"
        else -> {
            val no = chapter.number ?: 0
            if (no > 0) "${n2(no)}_${clean(chapter.title, "Bab ${n2(no)}")}.txt"
            else "${clean(chapter.title, "Bab")}.txt"
        }
    }

    // -------------------------------------------------------------- manifest

    data class Manifest(
        val createdAtMs: Long,
        val appVersion: String,
        val mode: String,
        val series: List<SeriesEntity>,
        val volumes: List<VolumeEntity>,
        val seasons: List<SeasonEntity>,
        val arcs: List<ArcEntity>,
        val chapters: List<ChapterEntity>,
        val characters: List<CharacterEntity>,
        val roster: List<VolumeRosterEntity>,
        val world: List<WorldEntryEntity>,
        val timeline: List<TimelineEventEntity>,
        val notes: List<NoteEntity>
    ) {
        fun counts(): Map<String, Int> = mapOf(
            "series" to series.size, "volumes" to volumes.size,
            "seasons" to seasons.size, "arcs" to arcs.size,
            "chapters" to chapters.size, "characters" to characters.size,
            "world" to world.size, "timeline" to timeline.size,
            "notes" to notes.size
        )

        val totalWords: Int get() = chapters.sumOf { it.wordCount }
    }

    private fun JSONArray?.stringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it).takeIf { v -> v.isNotBlank() } }
    }

    // --------------------------------------------------------- jalur (schema 2)

    /**
     * Peta jalur RELATIF di dalam ZIP (tanpa awalan [ROOT]) untuk setiap
     * gambar/berkas. Satu sumber kebenaran: dipakai saat menulis ZIP DAN
     * dicantumkan di manifest supaya pemulihan tidak menebak-nebak nama folder.
     */
    data class Paths(
        val seriesCover: Map<String, String> = emptyMap(),
        val volumeCover: Map<String, String> = emptyMap(),
        val portrait: Map<String, String> = emptyMap(),
        val chapter: Map<String, String> = emptyMap(),
        val note: Map<String, String> = emptyMap()
    )

    /** Urutan Series yang DETERMINISTIK dan sama saat tulis maupun baca. */
    private fun orderedSeries(manifest: Manifest): List<SeriesEntity> =
        manifest.series.sortedWith(
            compareBy<SeriesEntity> { clean(it.title).lowercase(Locale.ROOT) }.thenBy { it.id }
        )

    fun planPaths(manifest: Manifest): Paths {
        val seriesCover = HashMap<String, String>()
        val volumeCover = HashMap<String, String>()
        val portrait = HashMap<String, String>()
        val chapter = HashMap<String, String>()
        val note = HashMap<String, String>()
        val seriesDirOf = HashMap<String, String>()
        val chapterDirOf = HashMap<String, String>()

        orderedSeries(manifest).forEachIndexed { index, s ->
            val sDir = seriesDir(index + 1, s.title)
            seriesDirOf[s.id] = sDir
            seriesCover[s.id] = "$sDir/Sampul.jpg"
            manifest.characters.filter { it.seriesId == s.id }.forEach { k ->
                portrait[k.id] = "$sDir/INFO_KARAKTER/${clean(k.name, "Karakter")}.jpg"
            }
            val volumes = manifest.volumes.filter { it.seriesId == s.id }.sortedBy { it.number }
            volumes.forEach { v ->
                val vDir = "$sDir/${volumeDir(v.number, v.title)}"
                volumeCover[v.id] = "$vDir/Sampul.jpg"
                chapterDirOf[v.id] = vDir
                manifest.seasons.filter { it.volumeId == v.id }.sortedBy { it.number }.forEach { se ->
                    chapterDirOf[se.id] = "$vDir/${seasonDir(se.number, se.title)}"
                }
                manifest.arcs.filter { it.volumeId == v.id }.forEach { a ->
                    val parent = a.seasonId?.let { chapterDirOf[it] } ?: vDir
                    chapterDirOf[a.id] = "$parent/${arcDir(a.number, a.title)}"
                }
            }
        }
        manifest.chapters.forEach { c ->
            val parent = c.arcId?.let { chapterDirOf[it] }
                ?: c.seasonId?.let { chapterDirOf[it] }
                ?: chapterDirOf[c.volumeId]
            if (parent != null) chapter[c.id] = "$parent/${chapterFile(c)}"
        }
        manifest.notes.forEach { n ->
            val name = clean(n.title.ifBlank { "Catatan" }, "Catatan")
            val sDir = n.seriesId?.let { seriesDirOf[it] }
            note[n.id] = if (sDir != null) "$sDir/CATATAN_PENULIS/$name.txt" else "Catatan_Cepat/$name.txt"
        }
        return Paths(seriesCover, volumeCover, portrait, chapter, note)
    }

    // ------------------------------------------------------ plan (isi ZIP)

    /** Satu berkas keluaran ZIP: isi teks ATAU gambar (bytes). */
    data class OutEntry(val path: String, val text: String? = null, val bytes: ByteArray? = null)

    /** Folder siap pakai untuk fitur mendatang — ditandai README bila kosong. */
    private val seriesReservedDirs = listOf(
        "KONTINUITAS_DAN_KANON" to "Kanon dan aturan kontinuitas cerita Series ini.",
        "ENSIKLOPEDIA" to "Entri ensiklopedia dunia (tempat, istilah, benda).",
        "REFERENSI_DAN_RISET" to "Bahan riset dan referensi penulisan.",
        "GALERI" to "Gambar inspirasi dan ilustrasi Series ini.",
        "PEDOMAN_PENULISAN" to "Gaya bahasa, POV, dan pedoman penulisan Series ini.",
        "STORYBOARD" to "Papan adegan dan visualisasi urutan cerita.",
        "MUSIC_STUDIO" to "Catatan musik dan suasana untuk menulis.",
        "CANVAS" to "Kanvas visual: peta hubungan karakter dan plot.",
        "AI_ASSISTANT" to "Catatan sesi asisten AI untuk Series ini.",
        "PUBLIKASI" to "Rencana dan catatan publikasi Series ini."
    )

    /**
     * Susun SELURUH isi ZIP dari manifest + konten bab + gambar.
     * Murni fungsi — diuji di JVM (hierarki folder, .txt, .jpg, manifest, checksum).
     */
    fun planEntries(
        manifest: Manifest,
        chapterContent: Map<String, String>,
        coverImages: Map<String, ByteArray>,
        volumeCoverImages: Map<String, ByteArray>,
        portraitImages: Map<String, ByteArray>,
        settingsJson: String? = null
    ): List<OutEntry> {
        val paths = planPaths(manifest)
        val out = mutableListOf<OutEntry>()

        orderedSeries(manifest).forEachIndexed { index, s ->
            val sDir = "$ROOT/${seriesDir(index + 1, s.title)}"
            coverImages[s.id]?.let { out += OutEntry("$sDir/Sampul.jpg", bytes = it) }
            out += OutEntry("$sDir/Genre.txt", text = genreText(s))
            out += OutEntry("$sDir/Pendahuluan.txt", text = s.description.ifBlank { "Belum ada pendahuluan.\n" })
            out += OutEntry("$sDir/INFO_SERIES/series.json", text = seriesInfoJson(s, index + 1))

            // INFO_KARAKTER — teks + foto
            manifest.characters.filter { it.seriesId == s.id }
                .sortedBy { it.name.lowercase(Locale.ROOT) }.forEach { k ->
                    val name = clean(k.name, "Karakter")
                    out += OutEntry("$sDir/INFO_KARAKTER/$name.txt", text = characterText(k))
                    portraitImages[k.id]?.let { out += OutEntry("$sDir/INFO_KARAKTER/$name.jpg", bytes = it) }
                }

            // WORLDBUILDING — dikelompokkan per kategori
            manifest.world.filter { it.seriesId == s.id }
                .sortedBy { it.name.lowercase(Locale.ROOT) }.forEach { w ->
                    val cat = clean(w.category.ifBlank { "Lainnya" }, "Lainnya")
                    out += OutEntry("$sDir/WORLDBUILDING/$cat/${clean(w.name, "Entri")}.txt", text = worldText(w))
                }

            // TIMELINE
            val events = manifest.timeline.filter { it.seriesId == s.id }
            if (events.isNotEmpty()) {
                val arr = JSONArray()
                events.forEach { e ->
                    arr.put(JSONObject()
                        .put("period", e.period)
                        .put("name", e.name)
                        .put("description", e.description))
                }
                out += OutEntry("$sDir/TIMELINE/timeline.json", text = JSONObject().put("events", arr).toString(2))
            }

            // CATATAN_PENULIS — catatan milik Series ini
            manifest.notes.filter { it.seriesId == s.id }.forEach { note ->
                out += OutEntry(
                    "$sDir/CATATAN_PENULIS/${clean(note.title.ifBlank { "Catatan" }, "Catatan")}.txt",
                    text = note.body
                )
            }

            // PLOT_DAN_STRUKTUR — pohon Volume → Season → Arc
            out += OutEntry("$sDir/PLOT_DAN_STRUKTUR/struktur.json", text = structureJson(manifest, s.id))

            // Volume → Season → Arc → Bab
            val volumes = manifest.volumes.filter { it.seriesId == s.id }.sortedBy { it.number }
            volumes.forEach { v ->
                val vDir = "$sDir/${volumeDir(v.number, v.title)}"
                volumeCoverImages[v.id]?.let { out += OutEntry("$vDir/Sampul.jpg", bytes = it) }
                out += OutEntry("$vDir/INFO_VOLUME/volume.json", text = volumeInfoJson(v))
                out += OutEntry("$vDir/OUTLINE_VOLUME/outline.txt", text = v.synopsis.ifBlank { "Belum ada outline Volume.\n" })
                out += OutEntry("$vDir/RINGKASAN_VOLUME/ringkasan.txt", text = volumeSummaryText(manifest, v.id))
                reserve(out, "$vDir/CATATAN_VOLUME", "Catatan khusus Volume ini.")
                reserve(out, "$vDir/DRAF_DAN_REVISI", "Draf panjang dan riwayat revisi Volume ini.")

                val volChapters = manifest.chapters.filter { it.volumeId == v.id }
                val volArcs = manifest.arcs.filter { it.volumeId == v.id && it.seasonId == null }
                emitOrdered(out, volChapters.filter { it.seasonId == null }, volArcs, vDir)

                manifest.seasons.filter { it.volumeId == v.id }.sortedBy { it.number }.forEach { se ->
                    val seDir = "$vDir/${seasonDir(se.number, se.title)}"
                    out += OutEntry("$seDir/INFO_SEASON/season.json", text = seasonInfoJson(se))
                    out += OutEntry("$seDir/OUTLINE_SEASON/outline.txt", text = se.summary.ifBlank { "Belum ada outline Season.\n" })
                    val seChapters = volChapters.filter { it.seasonId == se.id }
                    val seArcs = manifest.arcs.filter { it.seasonId == se.id }
                    emitOrdered(out, seChapters, seArcs, seDir)
                }
            }

            // Folder siap pakai untuk fitur mendatang (hanya bila belum berisi).
            seriesReservedDirs.forEach { (dir, desc) -> reserve(out, "$sDir/$dir", desc) }
        }

        // Catatan_Cepat — catatan tanpa Series (ide cepat global)
        manifest.notes.filter { it.seriesId == null }.forEach { note ->
            out += OutEntry(
                "$ROOT/Catatan_Cepat/${clean(note.title.ifBlank { "Catatan" }, "Catatan")}.txt",
                text = note.body
            )
        }

        // Akar: template, pengaturan, media bersama
        reserve(out, "$ROOT/TEMPLATE_NOVERA", "Templat naskah Novera. Folder ini disediakan untuk fitur templat berikutnya.")
        if (settingsJson.isNullOrBlank()) {
            reserve(out, "$ROOT/PENGATURAN_NOVERA", "Pengaturan aplikasi Novera (diekspor pada backup berikutnya).")
        } else {
            out += OutEntry("$ROOT/PENGATURAN_NOVERA/pengaturan.json", text = settingsJson)
        }
        reserve(out, "$ROOT/MEDIA_BERSAMA", "Media bersama lintas Series (suara, gambar, lampiran).")

        // Terakhir: manifest + panduan + checksum (mencakup semua berkas di atas)
        out += OutEntry("$ROOT/$MANIFEST_NAME", text = buildManifestJson(manifest, paths))
        out += OutEntry("$ROOT/$README_NAME", text = readmeText(manifest))
        out += OutEntry("$ROOT/$CHECKSUMS_NAME", text = checksumsText(out))
        return out
    }

    private fun reserve(out: MutableList<OutEntry>, dir: String, desc: String) {
        if (out.none { it.path.startsWith("$dir/") }) {
            out += OutEntry("$dir/README.txt", text = "$desc\n")
        }
    }

    /** Urutan baca: Prolog → Arc (berkas bab di dalamnya) → bab lepas → Epilog. */
    private fun emitOrdered(
        out: MutableList<OutEntry>,
        levelChapters: List<ChapterEntity>,
        arcs: List<ArcEntity>,
        dir: String
    ) {
        val order = { c: ChapterEntity -> when (c.kind) {
            "PROLOG" -> -1; "EPILOG" -> 9_999_999; else -> c.number ?: 0
        } }
        val loose = levelChapters.filter { it.arcId == null }
        loose.filter { it.kind != "EPILOG" }.sortedBy(order)
            .forEach { out += OutEntry("$dir/${chapterFile(it)}", text = it.content) }
        arcs.sortedBy { it.number }.forEach { a ->
            val aDir = "$dir/${arcDir(a.number, a.title)}"
            out += OutEntry("$aDir/INFO_ARC.txt", text = arcText(a))
            out += OutEntry("$aDir/OUTLINE_ARC/outline.txt", text = arcOutlineText(a))
            out += OutEntry("$aDir/RINGKASAN_BAB/ringkasan.txt", text = arcChapterList(levelChapters, a.id))
            reserve(out, "$aDir/PETA_ADEGAN", "Peta adegan Arc ini (lokasi, waktu, karakter).")
            reserve(out, "$aDir/DRAF_DAN_REVISI", "Draf panjang dan riwayat revisi Arc ini.")
            reserve(out, "$aDir/PROOFREADING", "Hasil pemeriksaan naskah Arc ini.")
            reserve(out, "$aDir/FEEDBACK", "Masukan pembeta/proofreader untuk Arc ini.")
            levelChapters.filter { it.arcId == a.id }.sortedBy(order)
                .forEach { out += OutEntry("$aDir/${chapterFile(it)}", text = it.content) }
        }
        loose.filter { it.kind == "EPILOG" }.sortedBy(order)
            .forEach { out += OutEntry("$dir/${chapterFile(it)}", text = it.content) }
    }

    // -------------------------------------------------------- teks pendukung

    private fun arcText(a: ArcEntity): String = buildString {
        append("Arc ${a.number} — ${a.title}\n")
        if (a.summary.isNotBlank()) append("\nRingkasan\n").append(a.summary).append('\n')
        if (a.goal.isNotBlank()) append("\nTujuan\n").append(a.goal).append('\n')
        if (a.period.isNotBlank()) append("\nPeriode\n").append(a.period).append('\n')
        if (a.status.isNotBlank()) append("\nStatus\n").append(a.status).append('\n')
        if (a.notes.isNotBlank()) append("\nCatatan\n").append(a.notes).append('\n')
    }

    private fun arcOutlineText(a: ArcEntity): String = buildString {
        append("Outline Arc ${a.number} — ${a.title}\n\n")
        append("Tujuan: ").append(a.goal.ifBlank { "-" }).append('\n')
        append("Periode: ").append(a.period.ifBlank { "-" }).append('\n')
        append("Status: ").append(a.status.ifBlank { "-" }).append('\n')
        if (a.summary.isNotBlank()) append("\nRingkasan\n").append(a.summary).append('\n')
    }

    private fun arcChapterList(chapters: List<ChapterEntity>, arcId: String): String {
        val list = chapters.filter { it.arcId == arcId }
            .sortedBy { if (it.kind == "PROLOG") -1 else if (it.kind == "EPILOG") 9_999_999 else it.number ?: 0 }
        return buildString {
            append("Ringkasan bab dalam Arc ini\n\n")
            if (list.isEmpty()) append("Belum ada bab.\n")
            list.forEach { c ->
                append("- ").append(chapterFile(c).removeSuffix(".txt"))
                    .append(" (").append(c.wordCount).append(" kata)\n")
            }
        }
    }

    private fun volumeSummaryText(manifest: Manifest, volumeId: String): String {
        val chapters = manifest.chapters.filter { it.volumeId == volumeId }
        return buildString {
            append("Ringkasan Volume\n\n")
            append("Jumlah bab: ").append(chapters.size).append('\n')
            append("Total kata: ").append(chapters.sumOf { it.wordCount }).append("\n\n")
            chapters.sortedBy { if (it.kind == "PROLOG") -1 else if (it.kind == "EPILOG") 9_999_999 else it.number ?: 0 }
                .forEach { c -> append("- ").append(chapterFile(c).removeSuffix(".txt")).append('\n') }
        }
    }

    private fun structureJson(manifest: Manifest, seriesId: String): String {
        val root = JSONObject().put("seriesId", seriesId)
        val volumes = JSONArray()
        manifest.volumes.filter { it.seriesId == seriesId }.sortedBy { it.number }.forEach { v ->
            val vObj = JSONObject()
                .put("number", v.number).put("title", v.title)
                .put("useSeason", v.useSeason)
            val seasons = JSONArray()
            manifest.seasons.filter { it.volumeId == v.id }.sortedBy { it.number }.forEach { se ->
                val arcs = JSONArray()
                manifest.arcs.filter { it.seasonId == se.id }.sortedBy { it.number }.forEach { a ->
                    arcs.put(JSONObject().put("number", a.number).put("title", a.title))
                }
                seasons.put(JSONObject()
                    .put("number", se.number).put("title", se.title)
                    .put("arcs", arcs)
                    .put("chapters", manifest.chapters.count { it.seasonId == se.id }))
            }
            vObj.put("seasons", seasons)
            vObj.put("looseArcs", JSONArray().apply {
                manifest.arcs.filter { it.volumeId == v.id && it.seasonId == null }
                    .sortedBy { it.number }
                    .forEach { a -> put(JSONObject().put("number", a.number).put("title", a.title)) }
            })
            vObj.put("chapters", manifest.chapters.count { it.volumeId == v.id })
            volumes.put(vObj)
        }
        root.put("volumes", volumes)
        return root.toString(2)
    }

    private fun seriesInfoJson(s: SeriesEntity, index: Int): String = JSONObject()
        .put("order", index)
        .put("id", s.id)
        .put("title", s.title)
        .put("description", s.description)
        .put("status", s.status)
        .put("language", s.language)
        .put("genres", safeArray(s.genresJson))
        .put("tags", safeArray(s.tagsJson))
        .put("createdAt", s.createdAt)
        .put("updatedAt", s.updatedAt)
        .toString(2)

    private fun volumeInfoJson(v: VolumeEntity): String = JSONObject()
        .put("id", v.id).put("seriesId", v.seriesId).put("number", v.number)
        .put("title", v.title).put("synopsis", v.synopsis)
        .put("status", v.status).put("useSeason", v.useSeason)
        .put("createdAt", v.createdAt).put("updatedAt", v.updatedAt)
        .toString(2)

    private fun seasonInfoJson(s: SeasonEntity): String = JSONObject()
        .put("id", s.id).put("volumeId", s.volumeId).put("number", s.number)
        .put("title", s.title).put("summary", s.summary).put("status", s.status)
        .put("createdAt", s.createdAt).put("updatedAt", s.updatedAt)
        .toString(2)

    // Fungsi util teks kecil
    private fun genreText(s: SeriesEntity): String = buildString {
        append("Genre: ").append(s.genresJson.let { decodeList(it).joinToString(", ").ifBlank { "-" } }).append('\n')
        append("Tag: ").append(s.tagsJson.let { decodeList(it).joinToString(", ").ifBlank { "-" } }).append('\n')
        append("Status: ").append(s.status).append('\n')
        append("Bahasa: ").append(s.language).append('\n')
    }

    private fun characterText(k: CharacterEntity): String = buildString {
        append("Nama: ").append(k.name).append('\n')
        if (k.alias.isNotBlank()) append("Alias: ").append(k.alias).append('\n')
        append("Peran: ").append(k.role).append('\n')
        append("Status: ").append(k.status).append('\n')
        if (k.age > 0) append("Usia: ").append(k.age).append('\n')
        if (k.origin.isNotBlank()) append("Asal: ").append(k.origin).append('\n')
        if (k.job.isNotBlank()) append("Pekerjaan: ").append(k.job).append('\n')
        if (k.appearance.isNotBlank()) append("\nPenampilan\n").append(k.appearance).append('\n')
        if (k.personality.isNotBlank()) append("\nKepribadian\n").append(k.personality).append('\n')
        if (k.background.isNotBlank()) append("\nLatar Belakang\n").append(k.background).append('\n')
        if (k.goals.isNotBlank()) append("\nTujuan\n").append(k.goals).append('\n')
        if (k.skills.isNotBlank()) append("\nKemampuan\n").append(k.skills).append('\n')
        if (k.notes.isNotBlank()) append("\nCatatan\n").append(k.notes).append('\n')
    }

    private fun worldText(w: WorldEntryEntity): String = buildString {
        append(w.description)
        if (w.notes.isNotBlank()) append("\n\nCatatan:\n").append(w.notes)
    }

    private fun decodeList(json: String): List<String> = runCatching {
        JSONArray(json).stringList()
    }.getOrDefault(emptyList())

    private fun readmeText(manifest: Manifest): String = buildString {
        append("NOVERA BACKUP — arsip cadangan resmi Novera\n")
        append("Versi aplikasi: ").append(manifest.appVersion).append('\n')
        append("Dibuat: ").append(SimpleDateFormat("d MMM yyyy · HH:mm", Locale("in", "ID")).format(Date(manifest.createdAtMs))).append('\n')
        append("Mode: ").append(manifest.mode).append("\n\n")
        append("CARA MEMULIHKAN\n")
        append("1. Pasang / buka Novera di perangkat mana pun.\n")
        append("2. Pilih folder tempat ZIP ini disimpan (onboarding atau Manajemen Berkas).\n")
        append("3. Ketuk \"Pulihkan Cadangan Terbaru\".\n\n")
        append("Struktur folder di dalam arsip ini mengikuti standar Novera_Backup/:\n")
        append("- novera_manifest.json : daftar lengkap isi dan jalur relatif setiap berkas.\n")
        append("- CHECKSUMS.sha256     : SHA-256 setiap berkas untuk memeriksa integritas.\n")
        append("- Series_XX_<Judul>/   : satu folder per Series, berisi metadata, karakter,\n")
        append("                          worldbuilding, timeline, catatan, dan Volume → Season → Arc → Bab.\n")
        append("- Catatan_Cepat/       : catatan global yang tidak terikat Series.\n")
        append("- TEMPLATE_NOVERA/ · PENGATURAN_NOVERA/ · MEDIA_BERSAMA/ : folder standar\n")
        append("                          untuk fitur Novera berikutnya.\n\n")
        append("Semua berkas teks (.txt/.json) dapat dibaca langsung di PC atau ZArchiver.\n")
        append("Jangan mengubah nama folder Series_/Vol_/Season_/Arc_ bila ingin memulihkannya\n")
        append("lewat manifest — Novera tetap berusaha memulihkan arsip yang diubah nama,\n")
        append("tetapi jalur asli paling andal.\n")
    }

    // -------------------------------------------------- manifest JSON (baca/tulis)

    fun buildManifestJson(m: Manifest, paths: Paths = planPaths(m)): String {
        val root = JSONObject()
            .put("schema", SCHEMA)
            .put("root", ROOT)
            .put("appVersion", m.appVersion)
            .put("createdAt", m.createdAtMs)
            .put("mode", m.mode)
            .put("timezone", TimeZone.getDefault().id)

        val counts = JSONObject()
        m.counts().forEach { (k, v) -> counts.put(k, v) }
        root.put("counts", counts)
        root.put("totalWords", m.totalWords)

        root.put("series", JSONArray().apply {
            m.series.forEach { s ->
                put(JSONObject()
                    .put("id", s.id).put("ownerId", s.ownerId).put("title", s.title)
                    .put("description", s.description).put("status", s.status)
                    .put("language", s.language)
                    .put("genres", safeArray(s.genresJson))
                    .put("tags", safeArray(s.tagsJson))
                    .put("cover", paths.seriesCover[s.id] ?: JSONObject.NULL)
                    .put("createdAt", s.createdAt).put("updatedAt", s.updatedAt))
            }
        })
        root.put("volumes", JSONArray().apply {
            m.volumes.forEach { v ->
                put(JSONObject()
                    .put("id", v.id).put("seriesId", v.seriesId).put("number", v.number)
                    .put("title", v.title).put("synopsis", v.synopsis).put("status", v.status)
                    .put("useSeason", v.useSeason)
                    .put("cover", paths.volumeCover[v.id] ?: JSONObject.NULL)
                    .put("createdAt", v.createdAt).put("updatedAt", v.updatedAt))
            }
        })
        root.put("seasons", JSONArray().apply {
            m.seasons.forEach { s ->
                put(JSONObject()
                    .put("id", s.id).put("volumeId", s.volumeId).put("number", s.number)
                    .put("title", s.title).put("summary", s.summary).put("status", s.status))
            }
        })
        root.put("arcs", JSONArray().apply {
            m.arcs.forEach { a ->
                put(JSONObject()
                    .put("id", a.id).put("volumeId", a.volumeId).put("seasonId", a.seasonId ?: JSONObject.NULL)
                    .put("number", a.number).put("title", a.title).put("summary", a.summary)
                    .put("goal", a.goal).put("period", a.period).put("status", a.status)
                    .put("notes", a.notes))
            }
        })
        root.put("chapters", JSONArray().apply {
            m.chapters.forEach { c ->
                put(JSONObject()
                    .put("id", c.id).put("volumeId", c.volumeId)
                    .put("seasonId", c.seasonId ?: JSONObject.NULL)
                    .put("arcId", c.arcId ?: JSONObject.NULL)
                    .put("kind", c.kind).put("number", c.number ?: JSONObject.NULL)
                    .put("title", c.title).put("synopsis", c.synopsis).put("status", c.status)
                    .put("wordCount", c.wordCount).put("contentFormatVersion", c.contentFormatVersion)
                    .put("notes", c.notes)
                    .put("file", paths.chapter[c.id] ?: JSONObject.NULL)
                    .put("createdAt", c.createdAt).put("updatedAt", c.updatedAt))
            }
        })
        root.put("characters", JSONArray().apply {
            m.characters.forEach { k ->
                put(JSONObject()
                    .put("id", k.id).put("seriesId", k.seriesId).put("name", k.name)
                    .put("alias", k.alias).put("role", k.role).put("status", k.status)
                    .put("age", k.age).put("origin", k.origin).put("job", k.job)
                    .put("appearance", k.appearance).put("personality", k.personality)
                    .put("background", k.background).put("goals", k.goals)
                    .put("skills", k.skills).put("notes", k.notes)
                    .put("portrait", paths.portrait[k.id] ?: JSONObject.NULL))
            }
        })
        root.put("roster", JSONArray().apply {
            m.roster.forEach { r ->
                put(JSONObject()
                    .put("volumeId", r.volumeId).put("characterId", r.characterId)
                    .put("roleInVolume", r.roleInVolume))
            }
        })
        root.put("world", JSONArray().apply {
            m.world.forEach { w ->
                put(JSONObject()
                    .put("id", w.id).put("seriesId", w.seriesId).put("category", w.category)
                    .put("name", w.name).put("description", w.description).put("notes", w.notes))
            }
        })
        root.put("timeline", JSONArray().apply {
            m.timeline.forEach { t ->
                put(JSONObject()
                    .put("id", t.id).put("seriesId", t.seriesId).put("period", t.period)
                    .put("name", t.name).put("description", t.description))
            }
        })
        root.put("notes", JSONArray().apply {
            m.notes.forEach { n ->
                put(JSONObject()
                    .put("id", n.id).put("seriesId", n.seriesId ?: JSONObject.NULL)
                    .put("title", n.title).put("body", n.body).put("pinned", n.pinned)
                    .put("file", paths.note[n.id] ?: JSONObject.NULL)
                    .put("createdAt", n.createdAt).put("updatedAt", n.updatedAt))
            }
        })
        return root.toString(2)
    }

    private fun safeArray(json: String): JSONArray = runCatching { JSONArray(json) }.getOrDefault(JSONArray())

    // ------------------------------------------------------------- checksum

    /** SHA-256 heksadesimal (dipakai CHECKSUMS.sha256). */
    fun sha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { String.format(Locale.ROOT, "%02x", it) }
    }

    private fun checksumsText(entries: List<OutEntry>): String =
        entries.asSequence()
            .filter { it.path != "$ROOT/$CHECKSUMS_NAME" }
            .joinToString("\n") { e ->
                val bytes = e.text?.toByteArray(Charsets.UTF_8) ?: e.bytes ?: ByteArray(0)
                "${sha256(bytes)}  ${e.path.removePrefix("$ROOT/")}"
            } + "\n"

    /**
     * v0.9.40: verifikasi CHECKSUMS.sha256 bila ada. Mengembalikan jumlah berkas
     * yang TIDAK cocok; 0 bila arsip lama tidak memiliki berkas checksum.
     */
    fun checksumMismatches(entries: Map<String, ByteArray>): Int {
        val index = ZipIndex(entries)
        val text = index.find(CHECKSUMS_NAME)?.let { String(it, Charsets.UTF_8) } ?: return 0
        var bad = 0
        text.lineSequence().forEach { line ->
            val sep = line.indexOf("  ")
            if (sep <= 0) return@forEach
            val hash = line.substring(0, sep).trim().lowercase(Locale.ROOT)
            val path = line.substring(sep + 2).trim()
            if (hash.isEmpty() || path.isEmpty()) return@forEach
            val bytes = index.find(path) ?: return@forEach
            if (sha256(bytes) != hash) bad++
        }
        return bad
    }

    // ------------------------------------------------------------- pemulihan

    /**
     * Indeks entri ZIP yang toleran:
     * - awalan `Novera_Backup/` (schema 2) maupun tanpa awalan (schema 1);
     * - garis miring awal dan kapitasi nama berkas (`Epilog.txt` = `EPILOG.txt`).
     */
    private class ZipIndex(private val raw: Map<String, ByteArray>) {
        private val byNorm = HashMap<String, String>()
        private val byLowerName = HashMap<String, MutableList<String>>()

        init {
            raw.keys.forEach { p ->
                byNorm[norm(p)] = p
                byLowerName.getOrPut(lowerName(p)) { mutableListOf() }.add(p)
            }
        }

        fun norm(p: String): String {
            val lower = p.trim().trimStart('/').lowercase(Locale.ROOT)
            return lower.removePrefix("novera_backup/").removePrefix("/")
        }

        private fun lowerName(p: String): String = p.substringAfterLast('/').lowercase(Locale.ROOT)

        /** Bytes untuk jalur relatif/absolut apa pun; null bila tidak ada. */
        fun find(path: String): ByteArray? = byNorm[norm(path)]?.let { raw[it] }

        /** Jalur asli di ZIP untuk satu jalur logis. */
        fun pathOf(path: String): String? = byNorm[norm(path)]

        /** Semua jalur asli yang namanya sama (kapitasi diabaikan). */
        fun pathsNamed(name: String): List<String> = byLowerName[lowerName(name)] ?: emptyList()

        /** Semua jalur asli (dengan awalan apa pun) yang diakhiri sufiks ini. */
        fun pathsEndingWith(suffix: String): List<String> =
            raw.keys.filter { norm(it).endsWith(suffix.lowercase(Locale.ROOT)) }

        fun all(): Map<String, ByteArray> = raw
    }

    /**
     * Hasil parsing cadangan untuk dipulihkan ke `NovelStore.restoreFull`.
     */
    data class RestorePayload(
        val series: List<SeriesEntity>,
        val volumes: List<VolumeEntity>,
        val seasons: List<SeasonEntity>,
        val arcs: List<ArcEntity>,
        val chapters: List<ChapterEntity>,
        val characters: List<CharacterEntity>,
        val roster: List<VolumeRosterEntity>,
        val world: List<WorldEntryEntity>,
        val timeline: List<TimelineEventEntity>,
        val notes: List<NoteEntity>,
        val chapterContent: Map<String, String>,
        val coverImages: Map<String, ByteArray>,
        val volumeCoverImages: Map<String, ByteArray>,
        val portraitImages: Map<String, ByteArray>,
        val fromManifest: Boolean
    ) {
        val itemCount: Int
            get() = series.size + volumes.size + seasons.size + arcs.size +
                chapters.size + characters.size + world.size + timeline.size + notes.size
    }

    /**
     * Baca seluruh entri ZIP (peta jalur → bytes) menjadi payload pemulihan.
     * Bila `novera_manifest.json` ada → jalur lossless penuh (jalur eksplisit
     * schema 2, fallback urutan deterministik untuk schema 1).
     * Bila TIDAK ada → fallback impor arsip lama (walk direktori, pola NovelArchive).
     * Entri rusak dibiarkan terlewat — pemulihan tidak pernah crash.
     */
    fun restorePayloadFrom(entries: Map<String, ByteArray>): RestorePayload? {
        val index = ZipIndex(entries)
        val manifestBytes = index.find(MANIFEST_NAME)
        if (manifestBytes != null) {
            val payload = runCatching {
                manifestPayload(String(manifestBytes, Charsets.UTF_8), index)
            }.getOrNull()
            if (payload != null) return payload
        }
        return legacyPayload(entries)
    }

    private fun optStringOrNull(o: JSONObject, key: String): String? =
        if (o.isNull(key) || o.optString(key).isBlank()) null else o.optString(key)

    private fun optIntOrNull(o: JSONObject, key: String): Int? =
        if (o.isNull(key)) null else o.optInt(key, -1).takeIf { it >= 0 }

    private fun safeArrayToString(array: JSONArray?): String = array?.toString() ?: "[]"

    private fun manifestPayload(json: String, index: ZipIndex): RestorePayload? {
        val root = JSONObject(json)
        val series = mutableListOf<SeriesEntity>()
        val volumes = mutableListOf<VolumeEntity>()
        val seasons = mutableListOf<SeasonEntity>()
        val arcs = mutableListOf<ArcEntity>()
        val chapters = mutableListOf<ChapterEntity>()
        val characters = mutableListOf<CharacterEntity>()
        val roster = mutableListOf<VolumeRosterEntity>()
        val world = mutableListOf<WorldEntryEntity>()
        val timeline = mutableListOf<TimelineEventEntity>()
        val notes = mutableListOf<NoteEntity>()
        val chapterContent = HashMap<String, String>()
        val coverImages = HashMap<String, ByteArray>()
        val volumeCoverImages = HashMap<String, ByteArray>()
        val portraitImages = HashMap<String, ByteArray>()

        // Jalur eksplisit dari manifest (schema 2). Schema 1 tidak memilikinya → null.
        val explicitCover = HashMap<String, String>()
        val explicitVolumeCover = HashMap<String, String>()
        val explicitPortrait = HashMap<String, String>()
        val explicitChapter = HashMap<String, String>()
        // Urutan folder Series yang DETERMINISTIK (sama seperti saat menulis ZIP).
        val seriesDirOf = HashMap<String, String>()
        val chapterDirOf = HashMap<String, String>()

        root.optJSONArray("series")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = SeriesEntity(
                    id = id, ownerId = o.optString("ownerId", "local"),
                    title = o.optString("title", "Series ${i + 1}"),
                    description = o.optString("description"),
                    status = o.optString("status", "ide"),
                    language = o.optString("language", "Indonesia"),
                    genresJson = safeArrayToString(o.optJSONArray("genres")),
                    tagsJson = safeArrayToString(o.optJSONArray("tags")),
                    createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt"),
                    sortOrder = o.optInt("sortOrder", i)
                )
                series += entity
                optStringOrNull(o, "cover")?.let { explicitCover[id] = it }
            }
        }
        // Penomoran folder mengikuti urutan judul — BUKAN urutan array — supaya
        // arsip lama (yang menulis berdasarkan urutan judul) tetap ketemu.
        series.sortedWith(
            compareBy<SeriesEntity> { clean(it.title).lowercase(Locale.ROOT) }.thenBy { it.id }
        ).forEachIndexed { idx, s -> seriesDirOf[s.id] = seriesDir(idx + 1, s.title) }

        root.optJSONArray("volumes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = VolumeEntity(
                    id = id, seriesId = o.optString("seriesId"),
                    number = o.optInt("number", 1), title = o.optString("title", "Volume"),
                    synopsis = o.optString("synopsis"), status = o.optString("status", "ide"),
                    useSeason = o.optBoolean("useSeason"),
                    createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt"),
                    sortOrder = o.optInt("number", 1) - 1
                )
                volumes += entity
                optStringOrNull(o, "cover")?.let { explicitVolumeCover[id] = it }
                seriesDirOf[entity.seriesId]?.let { sDir ->
                    chapterDirOf[id] = "$sDir/${volumeDir(entity.number, entity.title)}"
                }
            }
        }
        root.optJSONArray("seasons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = SeasonEntity(
                    id = id, volumeId = o.optString("volumeId"),
                    number = o.optInt("number", 1), title = o.optString("title", "Season"),
                    summary = o.optString("summary"), status = o.optString("status", "ide")
                )
                seasons += entity
                chapterDirOf[entity.volumeId]?.let { vDir ->
                    chapterDirOf[id] = "$vDir/${seasonDir(entity.number, entity.title)}"
                }
            }
        }
        root.optJSONArray("arcs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = ArcEntity(
                    id = id, volumeId = o.optString("volumeId"),
                    seasonId = optStringOrNull(o, "seasonId"),
                    number = o.optInt("number", 1), title = o.optString("title", "Arc"),
                    summary = o.optString("summary"), goal = o.optString("goal"),
                    period = o.optString("period"), status = o.optString("status", "direncanakan"),
                    notes = o.optString("notes")
                )
                arcs += entity
                val parentDir = entity.seasonId?.let { chapterDirOf[it] } ?: chapterDirOf[entity.volumeId]
                parentDir?.let { chapterDirOf[id] = "$it/${arcDir(entity.number, entity.title)}" }
            }
        }
        root.optJSONArray("chapters")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = ChapterEntity(
                    id = id, volumeId = o.optString("volumeId"),
                    seasonId = optStringOrNull(o, "seasonId"),
                    arcId = optStringOrNull(o, "arcId"),
                    kind = o.optString("kind", "BAB"),
                    number = optIntOrNull(o, "number"),
                    title = o.optString("title", "Bab"),
                    synopsis = o.optString("synopsis"), status = o.optString("status", "ide"),
                    wordCount = o.optInt("wordCount"), contentFormatVersion = o.optInt("contentFormatVersion", 1),
                    notes = o.optString("notes"),
                    createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt")
                )
                chapters += entity
                optStringOrNull(o, "file")?.let { explicitChapter[id] = it }
                // Isi naskah dibaca dari berkas .txt di dalam ZIP (lossless)
                val parentDir = entity.arcId?.let { chapterDirOf[it] }
                    ?: entity.seasonId?.let { chapterDirOf[it] }
                    ?: chapterDirOf[entity.volumeId]
                val name = chapterFile(entity)
                val bytes = explicitChapter[id]?.let { index.find(it) }
                    ?: parentDir?.let { index.find("$it/$name") }
                    ?: index.find(name)      // nama unik di seluruh arsip
                    ?: uniqueSuffixMatch(index, name, parentDir)
                bytes?.let { chapterContent[id] = String(it, Charsets.UTF_8) }
            }
        }
        root.optJSONArray("characters")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val entity = CharacterEntity(
                    id = id, seriesId = o.optString("seriesId"),
                    name = o.optString("name", "Karakter"),
                    alias = o.optString("alias"), role = o.optString("role"),
                    status = o.optString("status", "aktif"), age = o.optInt("age"),
                    origin = o.optString("origin"), job = o.optString("job"),
                    appearance = o.optString("appearance"), personality = o.optString("personality"),
                    background = o.optString("background"), goals = o.optString("goals"),
                    skills = o.optString("skills"), notes = o.optString("notes")
                )
                characters += entity
                optStringOrNull(o, "portrait")?.let { explicitPortrait[id] = it }
            }
        }
        root.optJSONArray("roster")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                roster += VolumeRosterEntity(
                    volumeId = o.optString("volumeId"),
                    characterId = o.optString("characterId"),
                    roleInVolume = o.optString("roleInVolume")
                )
            }
        }
        root.optJSONArray("world")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                world += WorldEntryEntity(
                    id = o.optString("id"), seriesId = o.optString("seriesId"),
                    category = o.optString("category"), name = o.optString("name"),
                    description = o.optString("description"), notes = o.optString("notes")
                )
            }
        }
        root.optJSONArray("timeline")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                timeline += TimelineEventEntity(
                    id = o.optString("id"), seriesId = o.optString("seriesId"),
                    period = o.optString("period"), name = o.optString("name"),
                    description = o.optString("description")
                )
            }
        }
        root.optJSONArray("notes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                notes += NoteEntity(
                    id = o.optString("id"), ownerId = "local",
                    seriesId = optStringOrNull(o, "seriesId"),
                    title = o.optString("title"), body = o.optString("body"),
                    pinned = o.optBoolean("pinned"),
                    createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt")
                )
            }
        }

        // ---- Gambar: jalur eksplisit → jalur terhitung → pemindaian folder ----
        series.forEach { s ->
            val sDir = seriesDirOf[s.id]
            coverImages[s.id] = explicitCover[s.id]?.let { index.find(it) }
                ?: sDir?.let { index.find("$it/Sampul.jpg") }
                ?: scanSeriesCover(index, s.title)
                ?: ByteArray(0)
            if (coverImages[s.id]!!.isEmpty()) coverImages.remove(s.id)
        }
        volumes.forEach { v ->
            val vDir = chapterDirOf[v.id]
            volumeCoverImages[v.id] = explicitVolumeCover[v.id]?.let { index.find(it) }
                ?: vDir?.let { index.find("$it/Sampul.jpg") }
                ?: scanVolumeCover(index, v.title)
                ?: ByteArray(0)
            if (volumeCoverImages[v.id]!!.isEmpty()) volumeCoverImages.remove(v.id)
        }
        characters.forEach { k ->
            val sDir = seriesDirOf[k.seriesId]
            val name = clean(k.name, "Karakter")
            val candidates = listOf("jpg", "jpeg", "png", "webp")
            portraitImages[k.id] = explicitPortrait[k.id]?.let { index.find(it) }
                ?: sDir?.let { dir ->
                    candidates.firstNotNullOfOrNull { ext -> index.find("$dir/INFO_KARAKTER/$name.$ext") }
                }
                ?: scanPortrait(index, k.name, characters.size)
                ?: ByteArray(0)
            if (portraitImages[k.id]!!.isEmpty()) portraitImages.remove(k.id)
        }

        if (series.isEmpty() && chapters.isEmpty()) return null
        return RestorePayload(
            series = series, volumes = volumes, seasons = seasons, arcs = arcs,
            chapters = chapters, characters = characters, roster = roster,
            world = world, timeline = timeline, notes = notes,
            chapterContent = chapterContent, coverImages = coverImages,
            volumeCoverImages = volumeCoverImages, portraitImages = portraitImages,
            fromManifest = true
        )
    }

    /** Cari `Sampul.jpg` di folder Series mana pun, dicocokkan dengan judul. */
    private fun scanSeriesCover(index: ZipIndex, title: String): ByteArray? {
        val paths = index.pathsEndingWith("/sampul.jpg")
            .filter { index.norm(it).contains("series_") && !index.norm(it).contains("/vol_") }
        if (paths.isEmpty()) return null
        val key = clean(title).lowercase(Locale.ROOT)
        paths.firstOrNull { index.norm(it).contains(key) }?.let { return index.find(it) }
        return paths.singleOrNull()?.let { index.find(it) }
    }

    /** Cari `Sampul.jpg` di folder Vol_ mana pun, dicocokkan dengan judul Volume. */
    private fun scanVolumeCover(index: ZipIndex, title: String): ByteArray? {
        val paths = index.pathsEndingWith("/sampul.jpg")
            .filter { index.norm(it).contains("/vol_") }
        if (paths.isEmpty()) return null
        val key = clean(title).lowercase(Locale.ROOT)
        paths.firstOrNull { index.norm(it).contains(key) }?.let { return index.find(it) }
        return paths.singleOrNull()?.let { index.find(it) }
    }

    /** Cari potret di INFO_KARAKTER; cocokkan nama, atau satu-satunya potret bila hanya 1 karakter. */
    private fun scanPortrait(index: ZipIndex, name: String, characterCount: Int): ByteArray? {
        val paths = index.all().keys.filter {
            val n = index.norm(it)
            n.contains("info_karakter/") && n.endsWith(".jpg") ||
                n.contains("info_karakter/") && (n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"))
        }
        if (paths.isEmpty()) return null
        val key = clean(name).lowercase(Locale.ROOT)
        paths.firstOrNull { index.lowerNameOf(it).removeSuffix(".jpeg").removeSuffix(".jpg")
            .removeSuffix(".png").removeSuffix(".webp") == key }?.let { return index.find(it) }
        return if (characterCount <= 1) paths.singleOrNull()?.let { index.find(it) } else null
    }

    private fun ZipIndex.lowerNameOf(path: String): String =
        path.substringAfterLast('/').lowercase(Locale.ROOT)

    /** Cari berkas bab berdasarkan sufiks nama, dibatasi folder induk bila diketahui. */
    private fun uniqueSuffixMatch(index: ZipIndex, fileName: String, parentDir: String?): ByteArray? {
        val suffix = "/${fileName.lowercase(Locale.ROOT)}"
        val hits = index.pathsEndingWith(suffix)
        if (hits.isEmpty()) return null
        if (parentDir != null) {
            val parentKey = parentDir.lowercase(Locale.ROOT)
            val scoped = hits.filter { index.norm(it).contains(parentKey) }
            if (scoped.size == 1) return index.find(scoped[0])
        }
        // Hanya pakai bila benar-benar unik — jangan sampai isi bab tertukar.
        return hits.singleOrNull()?.let { index.find(it) }
    }

    /**
     * Fallback untuk arsip lama tanpa manifest: walk direktori memakai pola
     * NovelArchive (`01 - Judul Series/Vol 01 - .../01 - Bab.txt`).
     */
    fun legacyPayload(entries: Map<String, ByteArray>): RestorePayload? {
        val textEntries = entries.map { (path, bytes) ->
            path to String(bytes, Charsets.UTF_8)
        }.filter { (path, body) ->
            path.endsWith(".txt", true) && body.isNotEmpty() &&
                !path.equals(MANIFEST_NAME, true) && !path.endsWith("timeline.json", true)
        }
        val rows = NovelArchive.parse(textEntries)
        if (rows.isEmpty()) return null
        val series = mutableListOf<SeriesEntity>()
        val volumes = mutableListOf<VolumeEntity>()
        val seasons = mutableListOf<SeasonEntity>()
        val arcs = mutableListOf<ArcEntity>()
        val chapters = mutableListOf<ChapterEntity>()
        val chapterContent = HashMap<String, String>()
        var now = System.currentTimeMillis()
        val seriesIds = HashMap<String, String>()
        val volumeIds = HashMap<String, String>()
        val seasonIds = HashMap<String, String>()
        val arcIds = HashMap<String, String>()
        rows.forEach { row ->
            val sid = seriesIds.getOrPut(row.series) {
                val idx = seriesIds.size + 1
                val id = "restore_series_$idx"
                series += SeriesEntity(
                    id = id, ownerId = "local", title = row.series,
                    createdAt = now, updatedAt = now, sortOrder = idx - 1
                )
                id
            }
            val vid = volumeIds.getOrPut("${sid}|${row.volumeNo}|${row.volume}") {
                val id = "restore_vol_${volumeIds.size + 1}"
                volumes += VolumeEntity(
                    id = id, seriesId = sid, number = row.volumeNo, title = row.volume,
                    useSeason = row.season != null, createdAt = now, updatedAt = now,
                    sortOrder = row.volumeNo - 1
                )
                id
            }
            var seasonId: String? = null
            row.season?.let { title ->
                val no = row.seasonNo ?: 1
                seasonId = seasonIds.getOrPut("$vid|$no|$title") {
                    val id = "restore_season_${seasonIds.size + 1}"
                    seasons += SeasonEntity(
                        id = id, volumeId = vid, number = no, title = title,
                        createdAt = now, updatedAt = now, sortOrder = no - 1
                    )
                    id
                }
            }
            var arcId: String? = null
            row.arc?.let { title ->
                val no = row.arcNo ?: 1
                val owner = seasonId ?: vid
                arcId = arcIds.getOrPut("$owner|$no|$title") {
                    val id = "restore_arc_${arcIds.size + 1}"
                    arcs += ArcEntity(
                        id = id, volumeId = vid, seasonId = seasonId, number = no,
                        title = title, createdAt = now, updatedAt = now, sortOrder = no - 1
                    )
                    id
                }
            }
            val cid = "restore_ch_${chapters.size + 1}"
            val content = row.text
            chapters += ChapterEntity(
                id = cid, volumeId = vid, seasonId = seasonId, arcId = arcId,
                kind = row.kind.name, number = row.number, title = row.title,
                status = "ide", wordCount = WordCountEngine.count(content),
                createdAt = now, updatedAt = now
            )
            chapterContent[cid] = content
            now += 1000L
        }
        return RestorePayload(
            series = series, volumes = volumes, seasons = seasons, arcs = arcs,
            chapters = chapters, characters = emptyList(), roster = emptyList(),
            world = emptyList(), timeline = emptyList(), notes = emptyList(),
            chapterContent = chapterContent, coverImages = emptyMap(),
            volumeCoverImages = emptyMap(), portraitImages = emptyMap(),
            fromManifest = false
        )
    }

    // -------------------------------------------------- hasil pemulihan (UI)

    /** Ringkasan hasil pemulihan untuk dialog "Pemulihan selesai". */
    data class RestoreResult(
        val series: Int = 0,
        val volumes: Int = 0,
        val seasons: Int = 0,
        val arcs: Int = 0,
        val chapters: Int = 0,
        val characters: Int = 0,
        val world: Int = 0,
        val timeline: Int = 0,
        val notes: Int = 0,
        val roster: Int = 0,
        val images: Int = 0,
        val checksumWarnings: Int = 0,
        val errors: List<String> = emptyList()
    ) {
        val total: Int
            get() = series + volumes + seasons + arcs + chapters + characters +
                world + timeline + notes + images

        /** "2 Series, 4 Bab, 2 Karakter, 1 Catatan, 5 Gambar" — untuk dialog & tes. */
        fun summaryLine(): String {
            val parts = mutableListOf<String>()
            if (series > 0) parts += "$series Series"
            if (volumes > 0) parts += "$volumes Volume"
            if (seasons > 0) parts += "$seasons Season"
            if (arcs > 0) parts += "$arcs Arc"
            if (chapters > 0) parts += "$chapters Bab"
            if (characters > 0) parts += "$characters Karakter"
            if (world > 0) parts += "$world Entri Dunia"
            if (timeline > 0) parts += "$timeline Timeline"
            if (notes > 0) parts += "$notes Catatan"
            if (images > 0) parts += "$images Gambar"
            return parts.joinToString(", ").ifBlank { "tidak ada data" }
        }
    }

    // -------------------------------------------------- daftar & pemangkasan

    /** Satu berkas cadangan di folder SAF. */
    data class BackupFile(
        val name: String,
        val epochMs: Long,
        val mode: BackupPrefs.BackupMode,
        val sizeBytes: Long
    )

    /**
     * Rencana pemangkasan retensi: hanya `*_auto.zip` yang boleh dipangkas,
     * terlama dulu, menyisakan [retention] terbaru. 0 = tanpa batas.
     * `*_manual.zip` TIDAK PERNAH disentuh otomatis.
     */
    fun prunePlan(files: List<BackupFile>, retention: Int): List<BackupFile> {
        if (retention <= 0) return emptyList()
        val autos = files
            .filter { it.mode == BackupPrefs.BackupMode.AUTO }
            .sortedByDescending { it.epochMs }
        return autos.drop(retention)
    }

    /** Ringkasan satu baris untuk dialog temuan cadangan: "3 Series · 42 Bab". */
    fun summaryLine(counts: Map<String, Int>): String = buildString {
        val parts = mutableListOf<String>()
        counts["series"]?.takeIf { it > 0 }?.let { parts.add("$it Series") }
        counts["chapters"]?.takeIf { it > 0 }?.let { parts.add("$it Bab") }
        counts["characters"]?.takeIf { it > 0 }?.let { parts.add("$it Karakter") }
        counts["notes"]?.takeIf { it > 0 }?.let { parts.add("$it Catatan") }
        append(parts.joinToString(" · ").ifBlank { "Arsip" })
    }
}
