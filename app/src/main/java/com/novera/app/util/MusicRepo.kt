package com.novera.app.util

import android.content.Context

import com.novera.app.R

/**
 * MusicRepo (v0.9.11, v0.9.27) — katalog "Repo Sumber" Music Novera, terinspirasi layar repo
 * ekstensi: daftar provider metadata/unduhan dengan status Terinstal/Pasang/Segera.
 *
 * - Katalog DI-CODE (bukan diunduh). Yang benar-benar berfungsi:
 *   Apple Music (metadata + preview), Deezer (metadata + preview),
 *   Audius (lagu penuh legal), Internet Archive (lagu penuh legal — lihat MusicArchive),
 *   Wikimedia Commons (lagu penuh legal — lihat MusicCommons),
 *   MusicBrainz (metadata global; versi penuh dicocokkan via Audius),
 *   Radio Browser (siaran langsung stasiun radio — lihat MusicRadio),
 *   YouTube Music (streaming lagu penuh via Piped publik — lihat MusicYt).
 *   Entri lain tampil jujur sebagai "Segera" (belum ada backend-nya).
 * - Status Terinstal tersimpan di SharedPreferences "music_repo" (Set id provider).
 *   Default: semua provider yang punya backend langsung terinstal — perilaku aplikasi
 *   tidak berubah sampai pengguna sengaja melepas sumber.
 * - Efek nyata status: sumber yang dilepas hilang dari pemilih sumber pencarian
 *   (MusicNetActivity) dan dari sheet "Download Dari" (MusicSheets.downloadSheet).
 *
 * Fungsi murni (defaultInstalled/filterByChip/qualityOptionsFor) sengaja bebas Context
 * agar bisa diuji JVM tanpa perangkat.
 */
object MusicRepo {

    const val PREFS = "music_repo"
    const val KEY_INSTALLED = "installed"
    const val KEY_REPO_URL = "repo_url"

    const val KIND_METADATA = 0
    const val KIND_DOWNLOAD = 1

    /** Provider id kanonik — sama dengan yang dipakai MusicNet.PROV_*. */
    const val SRC_APPLE = "Apple"
    const val SRC_DEEZER = "Deezer"
    const val SRC_AUDIUS = "Audius"
    const val SRC_ARCHIVE = "Internet Archive"
    // v0.9.27: tiga ekstensi baru yang benar-benar berfungsi
    const val SRC_COMMON = "Wikimedia Commons"
    const val SRC_MB = "MusicBrainz"
    const val SRC_RADIO = "Radio Browser"
    // v0.9.31: YouTube Music — streaming penuh via Piped publik (MusicYt)
    const val SRC_YT = "YouTube Music"

    /** Satu ekstensi di layar Repo. */
    data class Ext(
        val id: String,
        val name: String,
        val version: String,
        val desc: String,
        val kind: Int,
        val soon: Boolean,
        val icon: Int
    )

    /** Pilihan kualitas unduhan per sumber (sheet "Pilih Kualitas"). */
    data class Quality(val id: String, val label: String, val sub: String)

    /** Chip filter layar Repo: 0 Semua, 1 Metadata, 2 Unduhan. */
    fun filterByChip(catalog: List<Ext>, chip: Int): List<Ext> = when (chip) {
        1 -> catalog.filter { it.kind == KIND_METADATA }
        2 -> catalog.filter { it.kind == KIND_DOWNLOAD }
        else -> catalog
    }

    /** Status awal: semua provider ber-backend (bukan "Segera") terinstal. */
    fun defaultInstalled(catalog: List<Ext>): Set<String> =
        catalog.filter { !it.soon }.map { it.id }.toSet()

    /** Kualitas yang ditawarkan sheet unduhan untuk satu sumber.
     *  Kosong = sumber tidak bisa mengunduh (hanya metadata/preview/stream). */
    fun qualityOptionsFor(sourceId: String): List<Quality> = when (sourceId) {
        SRC_AUDIUS -> listOf(
            Quality("mp3_320", "MP3 320 kbps", "lagu penuh · resmi dari Audius")
        )
        SRC_ARCHIVE -> listOf(
            Quality("flac_hires", "FLAC Hi-Res", "24-bit / hingga 96kHz · jika tersedia"),
            Quality("flac_lossless", "FLAC Lossless", "16-bit / 44.1kHz · jika tersedia"),
            Quality("mp3_vbr", "MP3 VBR", "selalu tersedia · ukuran kecil")
        )
        SRC_COMMON -> listOf(
            Quality("original", "Berkas asli", "OGG/FLAC/WAV/MP3 · sesuai arsip Commons")
        )
        else -> emptyList()  // Apple/Deezer/MB: preview/metadata saja; Radio: langsung, tidak diunduh
    }

    /** Katalog resmi Novera (15 entri — 8 berfungsi penuh, 7 diumumkan jujur). */
    fun catalog(): List<Ext> = listOf(
        Ext(SRC_AUDIUS, "Audius", "v1.1.0",
            "Streaming & unduhan lagu PENUH gratis/legal dari musisi independen.",
            KIND_DOWNLOAD, soon = false, icon = R.drawable.ic_zap),
        Ext(SRC_ARCHIVE, "Internet Archive", "v1.0.0",
            "Arsip audio legal (live music & netlabel) — FLAC/MP3 lagu penuh.",
            KIND_DOWNLOAD, soon = false, icon = R.drawable.ic_archive),
        Ext(SRC_APPLE, "Apple Music", "v1.5.8",
            "Metadata, artwork resmi & preview 30 detik via iTunes Search API.",
            KIND_METADATA, soon = false, icon = R.drawable.ic_spark),
        Ext(SRC_DEEZER, "Deezer", "v1.3.12",
            "Metadata & artwork dari API publik Deezer (preview 30 detik).",
            KIND_METADATA, soon = false, icon = R.drawable.ic_database),
        // ---- v0.9.27: tiga ekstensi baru (berfungsi penuh) ----
        Ext(SRC_COMMON, "Wikimedia Commons", "v1.0.0",
            "Audio domain publik & Creative Commons — lagu penuh legal (OGG/FLAC/WAV).",
            KIND_DOWNLOAD, soon = false, icon = R.drawable.ic_book_open),
        Ext(SRC_MB, "MusicBrainz", "v1.0.0",
            "Metadata rekaman global (artis, album, tahun); versi penuh via Audius.",
            KIND_METADATA, soon = false, icon = R.drawable.ic_book),
        Ext(SRC_RADIO, "Radio Browser", "v1.0.0",
            "Ribu stasiun radio dunia — putar siaran langsung tanpa unduhan.",
            KIND_METADATA, soon = false, icon = R.drawable.ic_globe),
        // ---- v0.9.31: YouTube Music berfungsi penuh (streaming via Piped publik) ----
        Ext(SRC_YT, "YouTube Music", "v2.4.9",
            "Streaming lagu PENUH dari katalog YouTube Music (jaringan Piped publik) — putar langsung, tanpa unduhan.",
            KIND_METADATA, soon = false, icon = R.drawable.ic_target),
        Ext("spotify", "Spotify Web", "v1.10.6",
            "Metadata katalog Spotify — menyusul di rilis berikutnya.",
            KIND_METADATA, soon = true, icon = R.drawable.ic_grid),
        Ext("soundcloud", "SoundCloud", "v1.0.16",
            "Metadata & unduhan trek kreator — menyusul di rilis berikutnya.",
            KIND_DOWNLOAD, soon = true, icon = R.drawable.ic_cloud),
        Ext("tidal", "Tidal", "v1.2.19",
            "Metadata & kualitas lossless — menyusul di rilis berikutnya.",
            KIND_DOWNLOAD, soon = true, icon = R.drawable.ic_layers),
        Ext("qobuz", "Qobuz", "v1.2.29",
            "Unduhan lossless hi-res — menyusul di rilis berikutnya.",
            KIND_DOWNLOAD, soon = true, icon = R.drawable.ic_star),
        Ext("jiosaavn", "JioSaavn", "v1.0.10",
            "Pencarian & unduhan AAC — menyusul di rilis berikutnya.",
            KIND_DOWNLOAD, soon = true, icon = R.drawable.ic_sun),
        Ext("beatport", "Beatport", "v1.0.2",
            "Katalog elektronik & rilisan artis — menyusul di rilis berikutnya.",
            KIND_METADATA, soon = true, icon = R.drawable.ic_compass),
        Ext("jellyfin", "Jellyfin", "v1.1.1",
            "Gunakan server Jellyfin sendiri sebagai sumber pencarian — menyusul.",
            KIND_METADATA, soon = true, icon = R.drawable.ic_home)
    )

    // ---------- status terinstal (SharedPreferences) ----------

    /**
     * v0.9.27: ekstensi yang mulai berfungsi di rilis ini dianggap TERINSTAL sekali
     * untuk pengguna lama (prefs mereka sudah menyimpan set lama berisi 4 id) —
     * setelah tulisan migrasi, pilihan pasang/lepas pengguna dihormati penuh.
     */
    private val AUTO_INSTALL_0927 = setOf(SRC_COMMON, SRC_MB, SRC_RADIO)
    private const val KEY_MIGRATED_0927 = "migrated_0927"
    /** v0.9.31: YouTube Music mulai berfungsi — auto-terinstal sekali untuk pengguna lama. */
    private val AUTO_INSTALL_0931 = setOf(SRC_YT)
    private const val KEY_MIGRATED_0931 = "migrated_0931"

    fun installedIds(ctx: Context): Set<String> {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = p.getStringSet(KEY_INSTALLED, null) ?: return defaultInstalled(catalog())
        // ids "soon" tidak pernah sah terinstal (tidak ada backend-nya)
        val valid = catalog().filter { !it.soon }.map { it.id }.toSet()
        var cur = saved.intersect(valid)
        val edit = p.edit()
        var changed = false
        if (!p.getBoolean(KEY_MIGRATED_0927, false) && !cur.containsAll(AUTO_INSTALL_0927)) {
            cur = cur + AUTO_INSTALL_0927
            edit.putBoolean(KEY_MIGRATED_0927, true)
            changed = true
        }
        if (!p.getBoolean(KEY_MIGRATED_0931, false)) {
            cur = cur + AUTO_INSTALL_0931
            edit.putBoolean(KEY_MIGRATED_0931, true)
            changed = true
        }
        // tulis hanya saat migrasi benar-benar terjadi (jangan I/O tiap pembacaan)
        if (changed) edit.putStringSet(KEY_INSTALLED, cur).apply()
        return cur
    }

    fun isInstalled(ctx: Context, id: String): Boolean = installedIds(ctx).contains(id)

    fun setInstalled(ctx: Context, id: String, on: Boolean) {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        val cur = installedIds(ctx).toMutableSet()
        if (on) cur.add(id) else cur.remove(id)
        p.putStringSet(KEY_INSTALLED, cur).apply()
    }

    /** URL repo kustom (tombol tautan di layar Repo) — tampilan & kepatuhan jejak sumber. */
    fun repoUrl(ctx: Context): String =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_REPO_URL, "") ?: ""

    fun setRepoUrl(ctx: Context, url: String) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_REPO_URL, url.trim()).apply()
    }

    // ---------- turunan untuk UI ----------

    /** Sumber unduhan aktif: terinstal + berfungsi (bukan soon) + punya kualitas. */
    fun downloadSources(ctx: Context): List<Ext> =
        catalog().filter { !it.soon && it.kind == KIND_DOWNLOAD && qualityOptionsFor(it.id).isNotEmpty() }
            .filter { isInstalled(ctx, it.id) }

    /** Sumber metadata+preview aktif (untuk chip nonaktif "pratinjau" di sheet unduhan). */
    fun previewSources(ctx: Context): List<Ext> =
        catalog().filter { !it.soon && it.kind == KIND_METADATA && qualityOptionsFor(it.id).isEmpty() }
            .filter { isInstalled(ctx, it.id) }

    /** Nama provider pencarian yang masih terinstal (dipakai Telusuri M3).
     *  v0.9.27: +Commons, MusicBrainz, Radio, Archive; v0.9.31: +YouTube Music. */
    fun searchProviders(ctx: Context): List<String> {
        val ok = installedIds(ctx)
        return listOf(SRC_APPLE, SRC_DEEZER, SRC_AUDIUS, SRC_COMMON, SRC_MB,
            SRC_RADIO, SRC_YT, SRC_ARCHIVE).filter { ok.contains(it) }
    }
}
