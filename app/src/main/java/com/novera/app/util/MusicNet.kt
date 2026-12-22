package com.novera.app.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.ImageView
import com.novera.app.data.MusicTrack
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import com.novera.app.R

/**
 * MusicNet (r1.11) — "Musik Internet": cari, dengarkan & unduh lagu dari internet
 * TANPA API KEY, multi-provider:
 * - Apple iTunes Search API: metadata + artwork + previewUrl RESMI 30 detik.
 * - Deezer public API: metadata + artwork + preview resmi 30 detik (CDN bisa diblok
 *   sebagian operator — jika gagal, daftar Apple/Audius tetap tampil).
 * - Audius (api.audius.co): streaming + unduhan lagu PENUH dari musisi independen,
 *   gratis & legal (katalog resmi Audius; stream via redirect CDN kita ikuti sendiri
 *   agar MediaPlayer/unduhan langsung memakai URL final).
 * - r1.10-11 "versi penuh": lagu Apple/Deezer (preview 30 dtk) otomatis DICOCOKKAN ke
 *   katalog Audius saat diputar/diunduh — r1.11 pencocokan berbasis KATA judul (judul
 *   Audius sering "01 - ARTIS - JUDUL - DJ"), 2 tahap (artis+judul → judul saja),
 *   durasi wajib dekat; ketemu → versi PENUH; tidak → preview resmi 30 dtk.
 *   URL CDN Audius diikuti ulang tiap putar/unduh (tautan bisa kedaluwarsa).
 * - r1.11 unduhan ber-diri-sendiri: tag ID3v2.3 (judul/artis/album + sampul APIC +
 *   lirik USLT dari LRCLIB) ditempel ke MP3 — cover & lirik IKUT di dalam file
 *   (terbaca pemutar lain & layar Lirik aplikasi via parser USLT MusicLyrics),
 *   metadata perpustakaan juga diisi langsung (TITLE/ARTIST/ALBUM MediaStore).
 * - r1.12 FIX: fungsi tag r1.11 ternyata MATI (tidak pernah dipanggil di jalur
 *   unduhan) — inilah sebabnya cover & lirik tidak ikut. Sekarang MP3 versi penuh
 *   diunduh ke RAM (batas 48 MB), diberi tag ID3 (APIC + USLT), lalu disimpan;
 *   gagal apa pun → fallback streaming polos.
 * - LRCLIB (lrclib.net): lirik sinkron komunitas — dicocokkan pakai album + durasi
 *   lagu (kandidat terdekat ≤ 10 dtk) supaya lirik yang tampil PAS dengan lagunya.
 * - Sampul (r1.11) sidecar di Pictures/Novera (Music/Novera ditolak MediaStore.Images
 *   di API 29+ — sebelumnya gagal senyap); unduh album masuk Music/Novera/<Album>.
 * - v0.9.27: +4 sumber — Wikimedia Commons (lagu penuh legal), MusicBrainz (metadata
 *   global → dicocokkan ke Audius), Radio Browser (siaran langsung), dan Internet
 *   Archive kini bisa DICARI langsung (bukan hanya pencocokan saat unduh).
 *
 * Pola teknis (mengikuti MusicLyrics/MusicCover):
 * - Semua jaringan di background thread (executor tunggal + thread daemon untuk artwork);
 *   callback selalu kembali di thread utama.
 * - Cache: artwork di memori (LruCache); lirik di memori + file cacheDir/netlyrics
 *   (pencarian lirik tidak diulang antar sesi — hemat kuota).
 * - Unduhan (tombol di layar Musik Internet) menulis ke Music/Novera via MediaStore
 *   (API 29+) atau folder Music publik + MediaScanner (API 24-28) — masuk perpustakaan.
 * - HTTPS saja; tidak ada cleartext, tidak ada kredensial.
 */
object MusicNet {

    const val ID_PREFIX = "net:"
    const val FOLDER_NET = "net"
    private const val UA = "Novera/1.10 (Android; multi-provider music client)"

    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()
    // M5: cache artwork dibatasi BYTE (12 MB), bukan jumlah item.
    private val artMem = com.novera.app.util.ByteLruCache<String, Bitmap>(12 * 1024 * 1024) { it.byteCount }
    private val lock = Any()
    private val lyricMem = HashMap<String, MusicLyrics.Doc?>()  // nilai boleh null: hasil negatif juga di-cache

    private val POPULAR_TERMS = arrayOf("top hits", "pop hits", "viral hits")

    private const val AUDIUS_API = "https://api.audius.co/v1"

    // r1.10: memo hasil upgrade versi penuh per id lagu — hasil negatif juga di-cache (sekitar sesi)
    private val fullMemo = HashMap<String, MusicTrack>()

    // r1.9: provider lagu internet + mode pencarian
    const val PROV_APPLE = "Apple"
    const val PROV_DEEZER = "Deezer"
    const val PROV_AUDIUS = "Audius"
    // v0.9.27: +4 sumber (id kanonik = MusicRepo.SRC_* — satu sumber kebenaran)
    const val PROV_COM = MusicRepo.SRC_COMMON          // Wikimedia Commons (lagu penuh legal)
    const val PROV_MB = MusicRepo.SRC_MB               // MusicBrainz (metadata → Audius)
    const val PROV_RADIO = MusicRepo.SRC_RADIO         // Radio Browser (siaran langsung)
    const val PROV_IA = MusicRepo.SRC_ARCHIVE          // Internet Archive (kini bisa dicari)
    // v0.9.31: YouTube Music — streaming lagu penuh via Piped publik (lihat MusicYt)
    const val PROV_YT = MusicRepo.SRC_YT
    const val MODE_SONG = 0
    const val MODE_ALBUM = 1

    /** Album hasil pencarian internet (r1.9). */
    data class NetAlbum(
        val id: String,
        val provider: String,
        val title: String,
        val artist: String,
        val artUrl: String,
        val trackCount: Int,
        val year: String
    )

    /** Hasil pencarian gabungan multi-provider (r1.9). */
    data class NetSearch(val tracks: List<MusicTrack>, val albums: List<NetAlbum>)

    private var appContext: Context? = null

    /** Ikat konteks aplikasi (dipanggil NoveraApp.onCreate) — untuk cache lirik di disk.
     *  v0.9.31: sekaligus memasang kait persiapan pemutar (withFullStream) supaya
     *  SEMUA jalur pemutaran (auto-next/prev/jump) meng-upgrade preview & menyegarkan
     *  URL stream Audius/YouTube Music, bukan hanya tap pertama di Telusuri/Beranda. */
    fun bindContext(ctx: Context) {
        appContext = ctx.applicationContext
        MusicPlayer.prepareTrack = { t, cb -> withFullStream(t, cb) }
    }

    // ---------- pencarian & daftar populer ----------

    /** Pencarian multi-provider (r1.9, v0.9.27, v0.9.31): Apple + Deezer + Audius +
     *  Commons + MusicBrainz + Radio + Internet Archive + YouTube Music paralel lalu
     *  digabung. mode: MODE_SONG / MODE_ALBUM; provider: "all" atau salah satu PROV_*.
     *  Sumber baru hanya di mode LAGU (mereka tidak punya pencarian album).
     *  cb(NetSearch) di thread utama; sumber yang gagal diabaikan (daftar tetap digabung). */
    fun search(q: String, mode: Int, provider: String, cb: (NetSearch) -> Unit) {
        val term = q.trim()
        if (term.isEmpty()) { main.post { cb(NetSearch(emptyList(), emptyList())) }; return }
        exec.execute {
            val tracks = Collections.synchronizedList(ArrayList<MusicTrack>())
            val albums = Collections.synchronizedList(ArrayList<NetAlbum>())
            val doApple = provider == "all" || provider == PROV_APPLE
            val doDeezer = provider == "all" || provider == PROV_DEEZER
            val doAudius = mode == MODE_SONG && (provider == "all" || provider == PROV_AUDIUS)
            // v0.9.27: sumber baru (semuanya hanya mode LAGU)
            val doCommon = mode == MODE_SONG && (provider == "all" || provider == PROV_COM)
            val doMbz = mode == MODE_SONG && (provider == "all" || provider == PROV_MB)
            val doRadio = mode == MODE_SONG && (provider == "all" || provider == PROV_RADIO)
            val doIa = mode == MODE_SONG && (provider == "all" || provider == PROV_IA)
            val doYt = mode == MODE_SONG && (provider == "all" || provider == PROV_YT)
            val jobs = listOf(doApple, doDeezer, doAudius, doCommon, doMbz, doRadio, doIa, doYt).count { it }
            val latch = CountDownLatch(if (jobs == 0) 1 else jobs)
            if (doApple) Thread {
                try { appleSearch(term, mode, tracks, albums) } catch (t: Exception) { } finally { latch.countDown() }
            }.start()
            if (doDeezer) Thread {
                try { deezerSearch(term, mode, tracks, albums) } catch (t: Exception) { } finally { latch.countDown() }
            }.start()
            if (doAudius) Thread {
                try { tracks.addAll(audiusSearch(term)) } catch (t: Exception) { } finally { latch.countDown() }
            }.start()
            if (doCommon) Thread {
                try { tracks.addAll(MusicCommons.searchSync(term)) } catch (t: Exception) { } finally { latch.countDown() }
            }.start()
            if (doMbz) Thread {
                try { tracks.addAll(mbzSearch(term)) } catch (t: Exception) { } finally { latch.countDown() }
            }.start()
            if (doRadio) Thread {
                try { tracks.addAll(MusicRadio.searchSync(term)) } catch (t: Exception) { } finally { latch.countDown() }
            }.start()
            if (doIa) Thread {
                try { tracks.addAll(iaSearch(term)) } catch (t: Exception) { } finally { latch.countDown() }
            }.start()
            if (doYt) Thread {
                try { tracks.addAll(MusicYt.searchSync(term)) } catch (t: Exception) { } finally { latch.countDown() }
            }.start()
            latch.await(12, TimeUnit.SECONDS)
            val tr = MusicSearchRank.rank(tracks.toList().distinctBy {
                (it.title + "|" + (it.netArtist ?: "")).lowercase()
            }, term)
            val al = albums.toList().distinctBy { (it.title + "|" + it.artist).lowercase() }
            main.post { cb(NetSearch(tr, al)) }
        }
    }

    private fun appleSearch(term: String, mode: Int, tracks: MutableList<MusicTrack>, albums: MutableList<NetAlbum>) {
        val enc = URLEncoder.encode(term, "UTF-8")
        if (mode == MODE_SONG) {
            parseTracks(httpGet("https://itunes.apple.com/search?term=$enc&entity=song&limit=25"))?.let { tracks.addAll(it) }
        } else {
            val raw = httpGet("https://itunes.apple.com/search?term=$enc&entity=album&limit=20") ?: return
            val arr = JSONObject(raw).optJSONArray("results") ?: return
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("wrapperType", "") != "collection") continue
                val id = o.optInt("collectionId", 0)
                if (id == 0) continue
                albums.add(NetAlbum(
                    id = "net:al:$id", provider = PROV_APPLE,
                    title = o.optString("collectionName", "").ifBlank { "Tanpa judul" },
                    artist = o.optString("artistName", "").ifBlank { "Artis tidak diketahui" },
                    artUrl = o.optString("artworkUrl100", "").replace("100x100bb", "300x300bb"),
                    trackCount = o.optInt("trackCount", 0),
                    year = o.optString("releaseDate", "").take(4)
                ))
            }
        }
    }

    private fun deezerSearch(term: String, mode: Int, tracks: MutableList<MusicTrack>, albums: MutableList<NetAlbum>) {
        val enc = URLEncoder.encode(term, "UTF-8")
        if (mode == MODE_SONG) {
            val raw = httpGet("https://api.deezer.com/search?q=$enc&limit=25") ?: return
            val arr = JSONObject(raw).optJSONArray("data") ?: return
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                dzTrackFrom(o, null)?.let { tracks.add(it) }
            }
        } else {
            val raw = httpGet("https://api.deezer.com/search/album?q=$enc&limit=20") ?: return
            val arr = JSONObject(raw).optJSONArray("data") ?: return
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optInt("id", 0)
                if (id == 0) continue
                val art = o.optString("cover_big", "").ifBlank { o.optString("cover_medium", "") }
                val rel = o.optString("release_date", "")
                val artist = o.optJSONObject("artist")?.optString("name", "") ?: ""
                albums.add(NetAlbum(
                    id = "net:dza:$id", provider = PROV_DEEZER,
                    title = o.optString("title", "").ifBlank { "Tanpa judul" },
                    artist = artist.ifBlank { "Artis tidak diketahui" },
                    artUrl = art, trackCount = o.optInt("nb_tracks", 0),
                    year = rel.take(4)
                ))
            }
        }
    }

    /** Objek lagu Deezer → MusicTrack (preview resmi 30 dtk; durationSec = durasi penuh untuk lirik). */
    private fun dzTrackFrom(o: JSONObject, albumTitle: String?): MusicTrack? {
        val preview = o.optString("preview", "")
        if (preview.isBlank()) return null
        val alb = o.optJSONObject("album")
        val art = (alb?.optString("cover_big", "") ?: "").ifBlank { alb?.optString("cover_medium", "") ?: "" }
        val artist = o.optJSONObject("artist")?.optString("name", "") ?: ""
        return MusicTrack(
            id = ID_PREFIX + "dz:" + o.optInt("id", o.optString("title", "x").hashCode()),
            title = o.optString("title", "Tanpa judul"),
            artistId = "na:dz", albumId = "al:dz:" + (alb?.optInt("id", 0) ?: 0),
            folderId = FOLDER_NET,
            durationSec = o.optInt("duration", 30).coerceAtLeast(1),
            tag = "Internet", addedOrder = 0, path = null,
            streamUrl = preview,
            netArtUrl = art.ifBlank { null },
            netArtist = artist.ifBlank { "Artis tidak diketahui" },
            netAlbum = albumTitle ?: (alb?.optString("title", "") ?: "").ifBlank { null } ?: "",
            netProvider = PROV_DEEZER, netFull = false
        )
    }

    /** Audius (r1.9): musisi independen — streaming & unduhan lagu PENUH, gratis & legal.
     *  /v1/tracks/{id}/stream berupa redirect ke CDN; redirect diikuti sekali di sini
     *  (paralel per lagu) supaya MediaPlayer/unduhan langsung memakai URL final. */
    private fun audiusSearch(term: String): List<MusicTrack> {
        val enc = URLEncoder.encode(term, "UTF-8")
        val raw = httpGet("https://api.audius.co/v1/tracks/search?query=$enc&limit=15") ?: return emptyList()
        val arr = JSONObject(raw).optJSONArray("data") ?: return emptyList()
        val found = ArrayList<JSONObject>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optInt("duration", 0) <= 0) continue
            found.add(o)
        }
        if (found.isEmpty()) return emptyList()
        val resolved = arrayOfNulls<String>(found.size)
        val latch = CountDownLatch(found.size)
        for (i in found.indices) {
            val base = "https://api.audius.co/v1/tracks/" + found[i].optString("id", "") + "/stream"
            Thread {
                resolved[i] = try { resolveStream(base) } catch (t: Exception) { null }
                latch.countDown()
            }.start()
        }
        latch.await(7, TimeUnit.SECONDS)
        val out = ArrayList<MusicTrack>()
        for (i in found.indices) {
            val o = found[i]
            val url = resolved[i] ?: continue  // resolve gagal → lewati (jujur, tanpa URL mati)
            val art = o.optJSONObject("artwork")
            val art480 = art?.optString("480x480", "") ?: ""
            val art150 = art?.optString("150x150", "") ?: ""
            val user = o.optJSONObject("user")?.optString("name", "") ?: ""
            out.add(MusicTrack(
                id = ID_PREFIX + "au:" + o.optString("id", "x"),
                title = o.optString("title", "Tanpa judul"),
                artistId = "na:au", albumId = null, folderId = FOLDER_NET,
                durationSec = o.optInt("duration", 30).coerceAtLeast(1),
                tag = "Internet", addedOrder = 0, path = null,
                streamUrl = url,
                netArtUrl = art480.ifBlank { art150.ifBlank { null } },
                netArtist = user.ifBlank { "Musisi Audius" },
                netAlbum = o.optString("genre", "").ifBlank { "Musik Audius" },
                netProvider = PROV_AUDIUS, netFull = true
            ))
        }
        return out
    }

    /** Ikuti redirect HTTP (maks 5) sampai URL media final (r1.9, untuk Audius CDN). */
    private fun resolveStream(urlStr: String): String? {
        var cur = urlStr
        repeat(5) {
            var c: HttpURLConnection? = null
            try {
                c = URL(cur).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 12000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", UA)
                val code = c.responseCode
                if (code / 100 == 3) {
                    val loc = c.getHeaderField("Location") ?: return null
                    cur = if (loc.startsWith("http")) loc else URL(URL(cur), loc).toString()
                } else if (code / 100 == 2) {
                    return cur
                } else {
                    return null
                }
            } catch (t: Exception) {
                return null
            } finally {
                c?.disconnect()
            }
        }
        return cur
    }

    // ---------- versi penuh via Audius (r1.10) ----------

    /** Siapkan lagu untuk DIPUTAR (r1.10): preview Apple/Deezer dicocokkan ke Audius untuk
     *  mendapat versi PENUH; lagu Audius URL CDN-nya diikuti ulang agar tetap segar.
     *  cb(MusicTrack) di thread utama — selalu terpanggil (fallback = lagu asli). */
    fun withFullStream(t: MusicTrack, cb: (MusicTrack) -> Unit) {
        // v0.9.31: YouTube Music — URL stream di-segarkan lewat MusicYt (cache TTL 10
        // menit di sana; replay dekat langsung pakai URL lama). Gagal → cadangan Audius.
        if (t.netProvider == PROV_YT) {
            exec.execute {
                val u = try { refreshYt(t) } catch (x: Exception) { t }
                main.post { cb(u) }
            }
            return
        }
        if (t.streamUrl == null) { main.post { cb(t) }; return }
        if (t.netFull) {  // sudah penuh: cukup segarkan URL CDN (bisa kedaluwarsa)
            exec.execute { val u = try { refreshAudius(t) } catch (x: Exception) { t }; main.post { cb(u) } }
            return
        }
        synchronized(lock) { fullMemo[t.id] }?.let { u -> main.post { cb(u) }; return }
        exec.execute {
            val u = fullSyncNow(t)
            synchronized(lock) { fullMemo[t.id] = u }
            main.post { cb(u) }
        }
    }

    /** Tingkatkan seluruh antrean ke versi penuh di latar belakang (r1.10), urutan tetap.
     *  cb(List) di thread utama; pemutar tinggal mengganti antrean — lagu berjalan tak disentuh. */
    fun upgradeQueue(list: List<MusicTrack>, cb: (List<MusicTrack>) -> Unit) {
        exec.execute {
            val out = ArrayList<MusicTrack>(list.size)
            for (t in list) {
                val u = if (t.streamUrl == null || t.netFull) t
                else synchronized(lock) { fullMemo[t.id] }
                    ?: fullSyncNow(t).also { synchronized(lock) { fullMemo[t.id] = it } }
                out.add(u)
            }
            main.post { cb(out) }
        }
    }

    /** Versi sinkron utk unduhan (sudah di background thread) — gagal = lagu asli. */
    private fun fullSyncNow(t: MusicTrack): MusicTrack = try { fullSync(t) } catch (x: Exception) { t }

    /** Segarkan URL CDN Audius (r1.10) — tautan ber-tanda tangan bisa kedaluwarsa. */
    private fun refreshAudius(t: MusicTrack): MusicTrack {
        val origin = t.netOriginId
            ?: if (t.netProvider == PROV_AUDIUS) t.id.removePrefix(ID_PREFIX + "au:") else null
        if (origin.isNullOrBlank()) return t
        val fresh = resolveStream(AUDIUS_API + "/tracks/" + origin + "/stream") ?: return t
        return t.copy(streamUrl = fresh)
    }

    /** Segarkan URL stream YouTube Music (v0.9.31) — cache TTL ada di MusicYt.
     *  Resolve gagal → URL lama dipakai dulu (mungkin masih hidup); kalau tidak ada
     *  URL lama sama sekali, cari cadangan versi penuh di Audius. */
    private fun refreshYt(t: MusicTrack): MusicTrack {
        val id = t.netOriginId ?: t.id.removePrefix(ID_PREFIX + "yt:")
        val url = if (id.isNotBlank()) MusicYt.streamSync(id) else null
        return when {
            url != null -> t.copy(streamUrl = url)
            t.streamUrl != null -> t
            else -> try { fullSync(t) } catch (x: Exception) { t }
        }
    }

    /** Cari lagu yang sama di Audius → salinan MusicTrack dengan stream penuh.
     *  2 tahap (r1.11): "artis judul" lalu "judul" saja — judul di Audius sering berantakan
     *  ("01 - ARTIS - JUDUL - DJ"), jadi kecocokan pakai KATA judul (substring), bukan
     *  judul persis; durasi wajib dekat (slowed/remix beda durasi → tak tertukar). */
    private fun fullSync(t: MusicTrack): MusicTrack {
        val nt = normText(t.title)
        if (nt.isBlank()) return t
        val artist = t.netArtist?.takeIf {
            it.isNotBlank() && it != "Artis tidak diketahui" && it != "Musisi Audius"
        }
        val tol = Math.max(8, t.durationSec * 3 / 100)
        val hit = audiusMatch((artist?.plus(" ") ?: "") + t.title, nt, artist, t.durationSec, tol, false)
            ?: audiusMatch(t.title, nt, artist, t.durationSec, Math.max(tol * 2, 15), true)
        val id = hit ?: return t
        val stream = resolveStream(AUDIUS_API + "/tracks/" + id + "/stream") ?: return t
        return t.copy(streamUrl = stream, netFull = true, netOriginId = id)
    }

    /** Kandidat Audius terbaik (id track) bila SEMUA kata judul ada di judul kandidat
     *  dan durasi selisih ≤ tol. needArtist: artis wajib terlihat (tahap tanpa artis). */
    private fun audiusMatch(q: String, nt: String, artist: String?, durSec: Int,
                            tol: Int, needArtist: Boolean): String? {
        val raw = httpGetFast(AUDIUS_API + "/tracks/search?query=" +
            URLEncoder.encode(q, "UTF-8") + "&limit=12") ?: return null
        val arr = JSONObject(raw).optJSONArray("data") ?: return null
        val toks = nt.split(" ").filter { it.length >= 3 }  // kata penting (buang kata 1-2 huruf)
        if (toks.isEmpty()) return null
        val na = normText(artist ?: "")
        var bestId: String? = null
        var bestDelta = Int.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val dur = o.optInt("duration", 0)
            if (dur <= 0 || Math.abs(dur - durSec) > tol) continue
            val ct = normText(o.optString("title", ""))
            if (toks.any { !ct.contains(it) }) continue  // semua kata judul wajib ada
            val cn = normText(o.optJSONObject("user")?.optString("name", "") ?: "")
            val artistOk = !needArtist || na.isBlank() || artistMatch(na, cn) ||
                artistMatch(na, ct) || na.split(" ").any { it.length >= 3 && ct.contains(it) }
            if (!artistOk) continue
            val delta = Math.abs(dur - durSec)
            if (delta < bestDelta) { bestDelta = delta; bestId = o.optString("id", "") }
        }
        return bestId?.takeIf { it.isNotBlank() }
    }

    /** Artis dianggap cocok bila sama, saling memuat, atau punya kata sama. */
    private fun artistMatch(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        if (a == b || a.contains(b) || b.contains(a)) return true
        return a.split(" ").intersect(b.split(" ").toSet()).isNotEmpty()
    }

    /** Normalisasi teks pencocokan: huruf kecil, buang isi kurung & tanda baca (r1.10). */
    private fun normText(s: String): String = s.lowercase()
        .replace(Regex("\\([^)]*\\)|\\[[^]]*\\]"), " ")
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    // ---------- v0.9.27: MusicBrainz + Internet Archive + Commons/Radio ----------

    private data class AuCand(val id: String, val title: String, val artist: String, val dur: Int)

    /** Kandidat Audius sekali unduh — dipasangkan dengan metadata MusicBrainz. */
    private fun audiusCandidates(term: String): List<AuCand> {
        val raw = httpGetFast(AUDIUS_API + "/tracks/search?query=" +
            URLEncoder.encode(term, "UTF-8") + "&limit=25") ?: return emptyList()
        val arr = JSONObject(raw).optJSONArray("data") ?: return emptyList()
        val out = ArrayList<AuCand>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val d = o.optInt("duration", 0)
            if (d <= 0) continue
            out.add(AuCand(o.optString("id", ""), o.optString("title", ""),
                o.optJSONObject("user")?.optString("name", "") ?: "", d))
        }
        return out
    }

    /** MusicBrainz (api tanpa key): metadata rekaman resmi → cocok ke kandidat Audius.
     *  Yang DIKEMBALIKAN hanya rekaman yang ketemu pasangannya di Audius (ada audio
     *  penuh yang sah); rekaman tanpa pasangan dilewati — jujur, tanpa baris mati. */
    private fun mbzSearch(term: String): List<MusicTrack> {
        val enc = URLEncoder.encode(term, "UTF-8")
        val raw = httpGet("https://musicbrainz.org/ws/2/recording?query=$enc&fmt=json&limit=15")
            ?: return emptyList()
        val arr = JSONObject(raw).optJSONArray("recordings") ?: return emptyList()
        val candidates = audiusCandidates(term)
        if (candidates.isEmpty()) return emptyList()
        val out = ArrayList<MusicTrack>()
        for (i in 0 until arr.length()) {
            if (out.size >= 6) break
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("title", "").trim()
            if (title.isBlank()) continue
            val artist = o.optJSONArray("artist-credit")?.optJSONObject(0)
                ?.optString("name", "") ?: ""
            val dur = (o.optLong("length", 0) / 1000L).toInt()
            val hit = candidates.firstOrNull { c -> mbzCandidateMatches(c, title, dur) } ?: continue
            val stream = resolveStream(AUDIUS_API + "/tracks/" + hit.id + "/stream") ?: continue
            val release = o.optJSONArray("releases")?.optJSONObject(0)?.optString("title", "") ?: ""
            out.add(MusicTrack(
                id = ID_PREFIX + "mb:" + o.optString("id", "x"),
                title = title,
                artistId = "na:mb", albumId = null, folderId = FOLDER_NET,
                durationSec = if (dur > 0) dur else hit.dur.coerceAtLeast(1),
                tag = "Internet", addedOrder = 0, path = null,
                streamUrl = stream,
                netArtUrl = null,
                netArtist = artist.ifBlank { hit.artist.ifBlank { "MusicBrainz" } },
                netAlbum = release.ifBlank { null },
                netProvider = PROV_MB, netFull = true, netOriginId = hit.id
            ))
        }
        return out
    }

    /** Pasangan kuat: SEMUA kata judul rekaman ada di judul kandidat ATAU sebaliknya,
     *  dan durasi dekat (lagu ≠ lagu lain meski judul mirip). */
    private fun mbzCandidateMatches(c: AuCand, recTitle: String, recDur: Int): Boolean {
        val a = normText(recTitle)
        val b = normText(c.title)
        if (a.isBlank() || b.isBlank()) return false
        val ta = a.split(" ").filter { it.length >= 3 }
        val tb = b.split(" ").filter { it.length >= 3 }
        if (ta.isEmpty() || tb.isEmpty()) return false
        val titleOk = ta.all { b.contains(it) } || tb.all { a.contains(it) }
        if (!titleOk) return false
        if (recDur <= 0 || c.dur <= 0) return true  // salah satu tak tahu durasi → judul sudah ketat
        val tol = Math.max(8, recDur * 12 / 100)
        return Math.abs(recDur - c.dur) <= tol
    }

    /** Internet Archive (v0.9.27): pencarian bebas → lagu penuh (berkas terbaik: MP3 dulu). */
    private fun iaSearch(term: String): List<MusicTrack> {
        val out = ArrayList<MusicTrack>()
        for (item in MusicArchive.searchProviderSync(term)) {
            val f = MusicArchive.pickFile(item.files, "mp3_vbr") ?: continue
            val sec = (f.lengthSec ?: item.bestDurationSec ?: 0).coerceAtLeast(1)
            out.add(MusicTrack(
                id = ID_PREFIX + "ia:" + item.identifier,
                title = item.title,
                artistId = "na:ia", albumId = null, folderId = FOLDER_NET,
                durationSec = sec,
                tag = "Internet", addedOrder = 0, path = null,
                streamUrl = MusicArchive.fileUrl(item.identifier, f.name),
                netArtUrl = item.artUrl,
                netArtist = item.creator.ifBlank { "Internet Archive" },
                netAlbum = null,
                netProvider = PROV_IA, netFull = true
            ))
        }
        return out
    }

    /** Daftar lagu album internet (r1.9, async). cb(List?) di thread utama; null = gagal. */
    fun albumTracks(a: NetAlbum, cb: (List<MusicTrack>?) -> Unit) {
        exec.execute {
            val out = try {
                when (a.provider) {
                    PROV_APPLE -> appleAlbumTracks(a)
                    PROV_DEEZER -> deezerAlbumTracks(a)
                    else -> emptyList<MusicTrack>()
                }
            } catch (t: Exception) { null }
            main.post { cb(out?.ifEmpty { null }) }
        }
    }

    private fun appleAlbumTracks(a: NetAlbum): List<MusicTrack>? {
        val id = a.id.removePrefix("net:al:")
        return parseTracks(httpGet("https://itunes.apple.com/lookup?id=$id&entity=song&limit=100"))
    }

    private fun deezerAlbumTracks(a: NetAlbum): List<MusicTrack>? {
        val id = a.id.removePrefix("net:dza:")
        val raw = httpGet("https://api.deezer.com/album/$id") ?: return null
        val j = JSONObject(raw)
        val albumTitle = j.optString("title", a.title)
        val albumArt = j.optString("cover_big", "").ifBlank { j.optString("cover_medium", "") }
        val arr = j.optJSONObject("tracks")?.optJSONArray("data") ?: return null
        val out = ArrayList<MusicTrack>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            var t = dzTrackFrom(o, albumTitle)
            if (t == null) {
                // daftar album kadang tanpa preview → ambil detail lagu per id
                val tid = o.optInt("id", 0)
                if (tid == 0) continue
                val rawT = httpGet("https://api.deezer.com/track/$tid") ?: continue
                t = try { dzTrackFrom(JSONObject(rawT), albumTitle) } catch (e: Exception) { null } ?: continue
            }
            out.add(t.copy(netArtUrl = t.netArtUrl ?: albumArt.ifBlank { null }, netAlbum = albumTitle))
        }
        return out
    }

    /** Daftar lagu populer (async): chart RSS Apple → lookup preview; gagal → preset pencarian. */
    fun popular(cb: (List<MusicTrack>?) -> Unit) {
        exec.execute {
            var out = tryPopularViaRss()
            if (out.isNullOrEmpty()) out = fallbackPopular()
            main.post { cb(out.ifEmpty { null }) }
        }
    }

    private fun tryPopularViaRss(): List<MusicTrack>? {
        return try {
            val feed = httpGet("https://rss.applemarketingtools.com/api/v2/us/music/most-played/30/songs.json")
                ?: return null
            val results = JSONObject(feed).optJSONObject("feed")?.optJSONArray("results") ?: return null
            val ids = StringBuilder()
            for (i in 0 until minOf(results.length(), 30)) {
                val id = results.optJSONObject(i)?.optString("id", "") ?: ""
                if (id.isNotBlank()) {
                    if (ids.isNotEmpty()) ids.append(',')
                    ids.append(id)
                }
            }
            if (ids.isEmpty()) return null
            parseTracks(httpGet("https://itunes.apple.com/lookup?id=$ids&entity=song"))
        } catch (t: Exception) { null }
    }

    private fun fallbackPopular(): List<MusicTrack> {
        val out = ArrayList<MusicTrack>()
        for (term in POPULAR_TERMS) {
            val url = "https://itunes.apple.com/search?term=" +
                URLEncoder.encode(term, "UTF-8") + "&entity=song&limit=10"
            parseTracks(httpGet(url))?.let { out.addAll(it) }
        }
        return out.distinctBy { it.id }
    }

    private fun parseTracks(raw: String?): List<MusicTrack>? {
        if (raw.isNullOrBlank()) return null
        return try {
            val arr = JSONObject(raw).optJSONArray("results") ?: return null
            val out = ArrayList<MusicTrack>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("wrapperType", "") == "track") netTrackFrom(o)?.let { out.add(it) }
            }
            out
        } catch (t: Exception) { null }
    }

    private fun netTrackFrom(j: JSONObject): MusicTrack? {
        val url = j.optString("previewUrl", "")
        if (url.isBlank()) return null
        val fullSec = (j.optInt("trackTimeMillis", 30000) / 1000).coerceAtLeast(1)
        return MusicTrack(
            id = ID_PREFIX + j.optInt("trackId", j.optString("trackName", "x").hashCode()),
            title = j.optString("trackName", "Tanpa judul"),
            artistId = "na:" + j.optInt("artistId", 0),
            albumId = "al:" + j.optInt("collectionId", 0),
            folderId = FOLDER_NET,
            durationSec = fullSec,
            tag = "Internet",
            addedOrder = 0,
            path = null,
            streamUrl = url,
            netArtUrl = j.optString("artworkUrl100", "").replace("100x100bb", "300x300bb"),
            netArtist = j.optString("artistName", "Artis tidak diketahui"),
            netAlbum = j.optString("collectionName", ""),
            netProvider = PROV_APPLE
        )
    }

    // ---------- lirik sinkron (LRCLIB) ----------

    /** Lirik lagu internet (async, cache memori+disk). cb(Doc?) di thread utama. */
    fun lyrics(track: MusicTrack, cb: (MusicLyrics.Doc?) -> Unit) {
        synchronized(lock) { lyricMem[track.id] }?.let { d -> main.post { cb(d) }; return }
        exec.execute {
            val d = try { loadLyrics(track) } catch (t: Exception) { null }
            synchronized(lock) { lyricMem[track.id] = d }
            main.post { cb(d) }
        }
    }

    private fun loadLyrics(track: MusicTrack): MusicLyrics.Doc? {
        val cache = lyricCacheFile(track)
        if (cache != null && cache.exists() && cache.length() > 0) {
            try { return MusicLyrics.parse(cache.readText()) } catch (t: Exception) { /* refetch */ }
        }
        val artistEnc = URLEncoder.encode(track.netArtist ?: "", "UTF-8")
        val titleEnc = URLEncoder.encode(track.title, "UTF-8")
        val albumEnc = URLEncoder.encode(track.netAlbum ?: "", "UTF-8")
        val body = lyricsFromApi(artistEnc, titleEnc, albumEnc, track.durationSec) ?: return null
        if (cache != null) try { cache.writeText(body) } catch (t: Exception) { /* cache opsional */ }
        return try { MusicLyrics.parse(body) } catch (t: Exception) { null }
    }

    /** r1.9 "lirik pas": /api/get pakai album+durasi; /api/search memilih kandidat
     *  berdurasi PALING DEKAT dengan lagu (utamakan synced) — bukan sekadar hasil pertama. */
    private fun lyricsFromApi(artistEnc: String, titleEnc: String, albumEnc: String, durSec: Int): String? {
        var getUrl = "https://lrclib.net/api/get?artist_name=$artistEnc&track_name=$titleEnc"
        if (albumEnc.isNotBlank()) getUrl += "&album_name=$albumEnc"
        if (durSec > 0) getUrl += "&duration=$durSec"
        // httpGetFast: timeout pendek — lirik tidak boleh menggantung lama.
        httpGetFast(getUrl)?.let {
            try {
                val o = JSONObject(it)
                val synced = o.optString("syncedLyrics", "")
                if (synced.isNotBlank()) return synced
                val plain = o.optString("plainLyrics", "")
                if (plain.isNotBlank()) return plain
            } catch (t: Exception) { /* lanjut ke /search */ }
        }
        // Dua variasi pencarian: pasangan artis+judul, lalu judul saja. Judul saja
        // menolong lagu remix/versi regional yang tidak cocok persis di /get.
        val searches = listOf(
            "https://lrclib.net/api/search?track_name=$titleEnc&artist_name=$artistEnc",
            "https://lrclib.net/api/search?q=$titleEnc")
        for (url in searches) {
            val arr = httpGetFast(url) ?: continue
            val best = pickLyrics(arr, durSec) ?: continue
            return best
        }
        return null
    }

    /** Pilih lirik terbaik: utamakan synced, durasi paling dekat (toleransi 12 dtk). */
    private fun pickLyrics(arrJson: String, durSec: Int): String? {
        return try {
            val a = JSONArray(arrJson)
            var bestSynced: String? = null
            var bestDelta = Int.MAX_VALUE
            var bestPlain: String? = null
            var bestPlainDelta = Int.MAX_VALUE
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val delta = if (durSec > 0) Math.abs(o.optInt("duration", 0) - durSec) else 0
                if (durSec > 0 && delta > 12) continue
                val synced = o.optString("syncedLyrics", "")
                val plain = o.optString("plainLyrics", "")
                if (synced.isNotBlank() && delta < bestDelta) { bestSynced = synced; bestDelta = delta }
                if (plain.isNotBlank() && delta < bestPlainDelta) { bestPlain = plain; bestPlainDelta = delta }
            }
            bestSynced ?: bestPlain
        } catch (t: Exception) { null }
    }

    private fun lyricCacheFile(t: MusicTrack): File? {
        val ctx = appContext ?: return null
        return try {
            val dir = File(ctx.cacheDir, "netlyrics")
            if (!dir.exists()) dir.mkdirs()
            File(dir, sanitize(t.id) + ".lrc")
        } catch (t: Exception) { null }
    }

    // ---------- artwork ----------

    /** Bitmap artwork untuk cover besar (MusicCover/Now Playing). cb di thread utama. */
    fun fetchArt(t: MusicTrack, cb: (Bitmap?) -> Unit) {
        val url = t.netArtUrl ?: run { cb(null); return }
        loadArt(url, cb)
    }

    /** Cache artwork sinkron (r1.9) — dipakai MusicCover agar re-bind tidak kedip. */
    fun cachedArt(t: MusicTrack?): Bitmap? {
        val url = t?.netArtUrl ?: return null
        return artMem.get(url)
    }

    /** Kurangi cache artwork saat memori menipis (Windows/Android ComponentCallbacks2). */
    fun trimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE) artMem.clear()
        else artMem.trimTo(0.25f)
    }

    /** Langsung ke ImageView daftar (aman untuk item yang di-recycle — pakai tag URL). */
    fun art(t: MusicTrack?, iv: ImageView) {
        artFromUrl(t?.netArtUrl, iv)
    }

    /** Bind artwork langsung dari URL (r1.9: baris album internet) — pola tag yang sama.
     *  Nama sengaja bukan `artUrl` agar tidak bertabrakan dengan property NetAlbum.artUrl. */
    fun artFromUrl(url: String?, iv: ImageView) {
        if (url.isNullOrBlank()) { iv.setImageBitmap(null); return }
        iv.tag = url
        artMem.get(url)?.let { bm -> iv.setImageBitmap(bm); return }
        iv.setImageBitmap(null)
        loadArt(url) { bm -> if (iv.tag == url) iv.setImageBitmap(bm) }
    }

    private fun loadArt(url: String, cb: (Bitmap?) -> Unit) {
        artMem.get(url)?.let { bm -> main.post { cb(bm) }; return }
        Thread {
            val bm = httpBitmap(url)
            if (bm != null) artMem.put(url, bm)
            main.post { cb(bm) }
        }.start()
    }

    // ---------- unduh (r1.9: + gambar sampul, + unduh album) ----------

    /** Unduh lagu internet ke Music/Novera + gambar sampul (masuk perpustakaan lokal).
     *  r1.10: versi PENUH otomatis (cocok Audius) — bila tidak ada, preview resmi.
     *  cb(ok, pesan) di thread utama. */
    fun download(ctx: Context, t: MusicTrack, cb: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        // M4: API 24-28 wajib izin tulis runtime sebelum menulis folder Music publik.
        if (Build.VERSION.SDK_INT in 24..28 && !MusicDownloads.hasWriteAccess(ctx)) {
            if (ctx is android.app.Activity) {
                androidx.core.app.ActivityCompat.requestPermissions(
                    ctx, arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_WRITE
                )
                cb(false, ctx.getString(R.string.music_net_need_write))
            } else {
                cb(false, app.getString(R.string.music_net_need_write))
            }
            return
        }
        // M4: tombol unduh hanya untuk versi penuh yang sah. Preview/stream tidak diunduh.
        if (!isDownloadable(t)) {
            cb(false, app.getString(R.string.music_net_preview_only))
            return
        }
        exec.execute {
            val fileName = sanitize((t.netArtist ?: "Internet") + " - " + t.title)
            val full = fullSyncNow(t)  // r1.10: cari versi penuh (ketemu → Audius, tidak → preview)
            val ok = try { downloadNow(app, full, null) } catch (e: Exception) { false }
            val mp3 = full.netFull || full.netProvider == PROV_AUDIUS || full.netProvider == PROV_DEEZER
            val extra = if (mp3) " (+ sampul & lirik)" else " (+ sampul)"  // r1.11: menempel di ID3
            val suffix = if (full.netFull && !t.netFull) " — lagu penuh (Audius)" else ""
            val msg = if (ok) "Tersimpan di Music/Novera: $fileName$extra$suffix"
            else "Unduhan gagal — cek koneksi/kuota internet"
            main.post { cb(ok, msg) }
        }
    }

    /** Unduh seluruh album (r1.9): berurutan + progres per lagu; semua berkas + cover.jpg
     *  masuk sub-folder Music/Novera/<Nama Album>. onProgress(done,total) & cb(ok,pesan)
     *  di thread utama; sheet boleh ditutup, unduhan tetap jalan. */
    fun downloadAlbum(ctx: Context, tracks: List<MusicTrack>, album: NetAlbum,
                      onProgress: (Int, Int) -> Unit, cb: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        exec.execute {
            val sub = sanitize(album.title.ifBlank { "Album" })
            val total = tracks.size
            var ok = 0
            var coverDone = false
            for ((idx, t) in tracks.withIndex()) {
                try {
                    if (!coverDone) {  // sampul album cukup sekali: cover.jpg di folder album
                        bigArt(t)?.let { u -> if (saveCover(app, u, sub, "cover.jpg")) coverDone = true }
                    }
                    // r1.10: tiap lagu album dicari versi penuhnya (Audius) sebelum diunduh
                    if (downloadNow(app, fullSyncNow(t), sub, false)) ok++
                } catch (e: Exception) { /* lanjut ke lagu berikutnya */ }
                val done = idx + 1
                main.post { onProgress(done, total) }
            }
            val msg = when {
                ok == total -> app.getString(R.string.music_net_album_done_msg, sub)
                ok > 0 -> app.getString(R.string.music_net_album_part_msg, ok, total, sub)
                else -> app.getString(R.string.music_net_album_fail_msg, ok, total)
            }
            main.post { cb(ok > 0, msg) }
        }
    }

    /**
     * Unduh SATU lagu (M4). Byte DIALIRKAN ke MediaStore/folder — tidak ada file penuh di RAM.
     * Bila gagal/batal, baris `IS_PENDING` + file sementara dibersihkan di `MusicDownloads`.
     * r1.12: MP3 versi penuh diberi tag ID3v2.3 di depan — sampul APIC + lirik USLT
     * (LRCLIB) masuk KE DALAM file, sehingga cover & lirik ikut ke pemutar mana pun.
     */
    private fun downloadNow(app: Context, t: MusicTrack, subfolder: String?, writeCover: Boolean = true): Boolean {
        val url = t.streamUrl ?: return false
        if (!isDownloadable(t)) return false
        val isMp3 = t.netFull || t.netProvider == PROV_AUDIUS || t.netProvider == PROV_DEEZER
        val ext = if (isMp3) ".mp3" else ".m4a"
        val mime = if (isMp3) "audio/mpeg" else "audio/mp4"
        val fileName = sanitize((t.netArtist ?: "Internet") + " - " + t.title) + ext
        val relPath = Environment.DIRECTORY_MUSIC + "/Novera" + (if (subfolder != null) "/" + subfolder else "")
        val meta = mapOf(
            MediaStore.Audio.Media.TITLE to t.title,
            MediaStore.Audio.Media.ARTIST to (t.netArtist ?: "Internet"),
            MediaStore.Audio.Media.ALBUM to (t.netAlbum?.takeIf { it.isNotBlank() } ?: "Novera")
        )
        // r1.12: jalur bertag dulu; gagal apa pun (fetch audio/sampul >batas) →
        // fallback streaming polos — unduhan tetap berhasil tanpa tag.
        val tagged = if (isMp3) downloadTaggedMp3(app, t, fileName, relPath, tags = meta) else null
        val saved = tagged
            ?: MusicDownloads.saveStream(app = app, url = url, displayName = fileName,
                mime = mime, relativeDir = relPath, meta = meta)
            ?: return false

        // Masuk koleksi aktif langsung lewat Content URI — pengguna tidak perlu pindai manual.
        MusicLibraryIndex.addDownloaded(
            uri = saved.uri,
            title = t.title,
            artistName = t.netArtist ?: "Internet",
            albumName = t.netAlbum,
            durationSec = t.durationSec,
            folderLabel = subfolder ?: "Novera"
        )

        if (writeCover) {
            bigArt(t)?.let { u ->
                val covName = if (subfolder != null) "cover" else fileName.removeSuffix(ext)
                saveCover(app, u, subfolder, "$covName.jpg")
            }
        }
        return true
    }

    /**
     * Unduh MP3 + tag ID3v2.3 di depan (r1.12 — sebelumnya fungsi tag ada tapi
     * TIDAK PERNAH dipanggil, inilah sebabnya cover & lirik tidak ikut terunduh).
     * Audio dibatasi [MAX_AUDIO_BYTES] karena masuk RAM; melebihi batas / gagal fetch
     * → null, pemanggil jatuh ke jalur streaming tanpa tag.
     */
    private fun downloadTaggedMp3(
        app: Context, t: MusicTrack, fileName: String, relPath: String,
        tags: Map<String, String>
    ): MusicDownloads.Saved? {
        val audio = httpAudio(t.streamUrl ?: return null) ?: return null
        val tag = try { id3Tag(t, coverBytes(t), lyricsText(t)) } catch (x: Exception) { null }
        val bytes = if (tag != null) withId3(audio, tag) else audio
        return MusicDownloads.saveBytes(
            app = app,
            bytes = bytes,
            displayName = fileName,
            mime = "audio/mpeg",
            relativeDir = relPath,
            meta = tags
        )
    }

    /**
     * Hanya lagu PENUH yang sah boleh diunduh. Preview 30 detik (Apple/Deezer) dan
     * stream tanpa hak simpan ditolak; tombol unduh dinonaktifkan di UI.
     * v0.9.31: Radio Browser & YouTube Music streaming SAJA (siaran/hak sumber) —
     * lagunya penuh tapi tidak untuk disimpan, sejalan dengan ToS sumbernya.
     */
    fun isDownloadable(t: MusicTrack): Boolean =
        t.netFull && !t.streamUrl.isNullOrBlank() && !t.unsupported &&
            t.netProvider != MusicRepo.SRC_RADIO && t.netProvider != MusicRepo.SRC_YT

    private const val REQ_WRITE = 4401

    /** URL artwork ukuran paling besar yang tersedia (r1.9, untuk berkas sampul). */
    private fun bigArt(t: MusicTrack): String? {
        val u = t.netArtUrl ?: return null
        return when (t.netProvider) {
            PROV_APPLE -> u.replace("300x300bb", "600x600bb")
            PROV_DEEZER -> u.replace("cover_medium", "cover_xl").replace("cover_big", "cover_xl")
            PROV_AUDIUS -> u.replace("150x150", "1000x1000").replace("480x480", "1000x1000")
            else -> u
        }.ifBlank { null }
    }

    /** Simpan gambar sampul (jpg) — r1.11: di Pictures/Novera (bukan Music/) karena
     *  MediaStore.Images menolak RELATIVE_PATH di luar Pictures/DCIM di API 29+;
     *  sebelumnya sampul gagal SENYAP inilah sebabnya "gambar cover gak ikut".
     *  Return true bila berhasil. */
    private fun saveCover(app: Context, url: String, subfolder: String?, fileName: String): Boolean {
        val bytes = httpBytes(url) ?: return false
        val sub = if (subfolder != null) "/" + subfolder else ""
        val relPath = Environment.DIRECTORY_PICTURES + "/Novera" + sub
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val cv = ContentValues()
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                cv.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1)
                val uri = app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                    ?: return false
                app.contentResolver.openOutputStream(uri)?.use { os -> os.write(bytes) }
                    ?: return false
                cv.clear()
                cv.put(MediaStore.MediaColumns.IS_PENDING, 0)
                app.contentResolver.update(uri, cv, null, null)
                true
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Novera$sub")
                if (!dir.exists()) dir.mkdirs()
                val f = File(dir, fileName)
                FileOutputStream(f).use { it.write(bytes) }
                MediaScannerConnection.scanFile(app, arrayOf(f.absolutePath), arrayOf("image/jpeg"), null)
                true
            }
        } catch (t: Exception) { false }
    }

    // ---------- tag ID3 (r1.11: sampul & lirik ikut di dalam file) ----------

    /** Susun tag ID3v2.3 lengkap: judul/artis/album (UTF-16), sampul APIC (jpeg),
     *  lirik USLT — layout tervalidasi ffprobe (title/artist/album/lyrics/attached pic). */
    private fun id3Tag(t: MusicTrack, coverJpeg: ByteArray?, lyrics: String?): ByteArray {
        var all = ByteArray(0)
        id3Text("TIT2", t.title)?.let { all += it }
        id3Text("TPE1", t.netArtist ?: "Internet")?.let { all += it }
        id3Text("TALB", t.netAlbum?.takeIf { it.isNotBlank() } ?: "Novera")?.let { all += it }
        if (coverJpeg != null && coverJpeg.isNotEmpty()) {
            val body = byteArrayOf(0x00) + "image/jpeg".toByteArray(Charsets.ISO_8859_1) +
                byteArrayOf(0x00, 0x03, 0x00) + coverJpeg
            all += id3Frame("APIC", body)
        }
        if (!lyrics.isNullOrBlank()) {
            val body = byteArrayOf(0x01) + "eng".toByteArray(Charsets.ISO_8859_1) + id3Utf16("") + id3Utf16(lyrics)
            all += id3Frame("USLT", body)
        }
        val head = ByteArray(10)
        head[0] = 0x49; head[1] = 0x44; head[2] = 0x33  // "ID3"
        head[3] = 0x03; head[4] = 0x03; head[5] = 0x00  // v2.3, tanpa flag
        id3Synchsafe(head, 6, all.size)
        return head + all
    }

    private fun id3Text(id: String, v: String): ByteArray? {
        if (v.isBlank()) return null
        return id3Frame(id, byteArrayOf(0x01) + id3Utf16(v))
    }

    private fun id3Frame(id: String, body: ByteArray): ByteArray {
        val h = ByteArray(10)
        val idb = id.toByteArray(Charsets.ISO_8859_1)
        h[0] = idb[0]; h[1] = idb[1]; h[2] = idb[2]; h[3] = idb[3]
        h[4] = (body.size ushr 24).toByte(); h[5] = (body.size ushr 16).toByte()
        h[6] = (body.size ushr 8).toByte(); h[7] = body.size.toByte()
        h[8] = 0x00; h[9] = 0x00
        return h + body
    }

    /** Teks enc=0x01: BOM + UTF-16LE + terminator — format sama dgn parser MusicLyrics. */
    private fun id3Utf16(s: String): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + s.toByteArray(Charsets.UTF_16LE) + byteArrayOf(0, 0)

    private fun id3Synchsafe(out: ByteArray, off: Int, v: Int) {
        out[off] = ((v shr 21) and 0x7F).toByte(); out[off + 1] = ((v shr 14) and 0x7F).toByte()
        out[off + 2] = ((v shr 7) and 0x7F).toByte(); out[off + 3] = (v and 0x7F).toByte()
    }

    /** Sisipkan tag di depan; ID3v2 lama dilepas (ukuran synchsafe di header). */
    private fun withId3(mp3: ByteArray, tag: ByteArray?): ByteArray {
        if (tag == null) return mp3
        var rest = mp3
        if (mp3.size > 10 && mp3[0] == 0x49.toByte() && mp3[1] == 0x44.toByte() && mp3[2] == 0x33.toByte()) {
            val sz = ((mp3[6].toInt() and 0x7F) shl 21) or ((mp3[7].toInt() and 0x7F) shl 14) or
                ((mp3[8].toInt() and 0x7F) shl 7) or (mp3[9].toInt() and 0x7F)
            var total = 10 + sz
            if (mp3[5].toInt() and 0x10 != 0) total += 10  // footer v2.4
            if (total in 10 until mp3.size) rest = mp3.copyOfRange(total, mp3.size)
        }
        return tag + rest
    }

    /** Byte sampul ukuran besar utk APIC (jpg dari semua provider) — batas RAM image. */
    private fun coverBytes(t: MusicTrack): ByteArray? = bigArt(t)?.let { httpBytes(it, MAX_IMAGE_BYTES) }

    /** Lirik utk ditempel ke file (r1.11) — LRCLIB sinkron bila ada; gagal = null. */
    private fun lyricsText(t: MusicTrack): String? = try {
        lyricsFromApi(
            URLEncoder.encode(t.netArtist ?: "", "UTF-8"),
            URLEncoder.encode(t.title, "UTF-8"),
            URLEncoder.encode(t.netAlbum ?: "", "UTF-8"),
            t.durationSec
        )
    } catch (x: Exception) { null }

    // ---------- util ----------

    /**
     * Koneksi jaringan yang AMAN (audit pra-rilis):
     * - hanya `https://` — permintaan `http://`/skema lain ditolak sebelum menyentuh jaringan;
     * - redirect diikuti ulang secara eksplisit oleh [resolveStream] (maks 5), tidak implisit.
     */
    private fun httpsConnection(urlStr: String): HttpURLConnection? {
        val url = try { URL(urlStr) } catch (t: Exception) { return null }
        if (!url.protocol.equals("https", ignoreCase = true)) return null
        return try { url.openConnection() as HttpURLConnection } catch (t: Exception) { null }
    }

    /** Baca balasan dengan BATAS BYTE; `null` bila melewati batas (respons jahat/rusak). */
    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream(16 * 1024)
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun httpGet(urlStr: String): String? {
        var c: HttpURLConnection? = null
        return try {
            c = httpsConnection(urlStr) ?: return null
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("User-Agent", UA)
            if (c.responseCode / 100 != 2) return null
            readLimited(c.inputStream, MAX_TEXT_BYTES)?.toString(Charsets.UTF_8)
        } catch (t: Exception) { null } finally {
            c?.disconnect()
        }
    }

    /** httpGet cepat utk pencocokan versi penuh (r1.11) — pengguna tak menunggu lama
     *  antara tap dan putar; gagal cepat → fallback preview tanpa drama. */
    private fun httpGetFast(urlStr: String): String? {
        var c: HttpURLConnection? = null
        return try {
            c = httpsConnection(urlStr) ?: return null
            c.connectTimeout = 6000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", UA)
            if (c.responseCode / 100 != 2) return null
            readLimited(c.inputStream, MAX_TEXT_BYTES)?.toString(Charsets.UTF_8)
        } catch (t: Exception) { null } finally {
            c?.disconnect()
        }
    }

    private fun httpBitmap(urlStr: String): Bitmap? {
        var c: HttpURLConnection? = null
        return try {
            c = httpsConnection(urlStr) ?: return null
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("User-Agent", UA)
            if (c.responseCode / 100 != 2) return null
            val bytes = readLimited(c.inputStream, MAX_IMAGE_BYTES) ?: return null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (t: Exception) { null } finally {
            c?.disconnect()
        }
    }

    private fun httpBytes(urlStr: String, cap: Int = MAX_STREAM_BYTES): ByteArray? {
        var c: HttpURLConnection? = null
        return try {
            c = httpsConnection(urlStr) ?: return null
            c.connectTimeout = 10000
            c.readTimeout = 60000  // r1.9: lagu penuh Audius bisa beberapa MB
            c.setRequestProperty("User-Agent", UA)
            if (c.responseCode / 100 != 2) return null
            readLimited(c.inputStream, cap)
        } catch (t: Exception) { null } finally {
            c?.disconnect()
        }
    }

    /** Audio utk penaggingan ID3 (r1.12) — batas RAM lebih kecil dari [MAX_STREAM_BYTES];
     *  redirect CDN Audius diikuti otomatis (default HttpURLConnection). */
    private fun httpAudio(urlStr: String): ByteArray? {
        var c: HttpURLConnection? = null
        return try {
            c = httpsConnection(urlStr) ?: return null
            c.connectTimeout = 10000
            c.readTimeout = 60000
            c.setRequestProperty("User-Agent", UA)
            if (c.responseCode / 100 != 2) return null
            readLimited(c.inputStream, MAX_AUDIO_BYTES)
        } catch (t: Exception) { null } finally {
            c?.disconnect()
        }
    }

    /** Nama file/folder aman: tanpa pemisah path, tanpa `..`, tanpa karakter kontrol. */
    private fun sanitize(s: String) = s
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .replace("..", "_")
        .replace(Regex("[\\u0000-\\u001F]"), "_")
        .trim()
        .trimStart('.')
        .take(80)
        .ifBlank { "Novera" }

    // Batas respons jaringan (audit keamanan): metadata 2 MB, gambar 8 MB, audio 200 MB.
    private const val MAX_TEXT_BYTES = 2 * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    private const val MAX_STREAM_BYTES = 200 * 1024 * 1024
    // r1.12: audio yang masuk RAM utk penaggingan ID3 — lagu normal 3-10 MB; >48 MB
    // (bitrate ekstrem/lagu sangat panjang) jatuh ke jalur streaming tanpa tag.
    private const val MAX_AUDIO_BYTES = 48 * 1024 * 1024
}
