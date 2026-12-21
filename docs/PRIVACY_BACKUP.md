# Privasi, Izin, dan Backup

Dokumen ini menyatakan apa yang **benar-benar** dilakukan kode saat ini. Tidak ada klaim
fitur yang belum diimplementasikan.

## Data yang disimpan di perangkat

| Data | Lokasi | Catatan |
|---|---|---|
| Series, Volume, Season, Arc, Bab, Karakter, Worldbuilding, Timeline, Catatan | Room (`novera.db`, schema v1) | milik pengguna, tidak pernah dikirim otomatis |
| Playlist, Favorit, Riwayat, Antrean Music | Room (tabel `music_*`) | kunci stabil `media:<id>` |
| Preferensi Music | DataStore `music_settings` | termasuk toggle, folder dikecualikan, timer menulis |
| Tema & flag demo | `SharedPreferences` `novera` | lokal |
| Cover art hasil ekstraksi | `cacheDir/novera_covers` | cache, boleh dihapus sistem |
| Lirik internet | `cacheDir/netlyrics` | cache, boleh dihapus sistem |
| Unduhan musik | `Music/Novera` (MediaStore) | file milik pengguna |

**Auto Backup OS dimatikan** (`android:allowBackup="false"`). Naskah tidak ikut backup
Google. Backup/restore eksplisit belum dibangun.

## Izin

| Izin | Kapan | Batas |
|---|---|---|
| `READ_MEDIA_AUDIO` | API 33+ untuk membaca daftar lagu | hanya metadata audio |
| `READ_EXTERNAL_STORAGE` | API ≤ 32 | `maxSdkVersion="32"` |
| `WRITE_EXTERNAL_STORAGE` | API 24–28, hanya saat mengunduh | `maxSdkVersion="28"` |
| `INTERNET` | pencarian musik, lirik LRCLIB, artwork | HTTPS |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | pemutaran latar belakang (Media3) | notifikasi media |

Tidak ada izin lokasi, kontak, kamera, mikrofon, atau `READ_PHONE_STATE`.

## Jaringan

- iTunes Search API, Deezer, Audius (pencarian + preview/stream), LRCLIB (lirik),
  Wikimedia Commons (audio domain publik/CC + unduhan), MusicBrainz (metadata
  rekaman), radio-browser.info (directory stasiun radio HTTPS).
- Tidak ada API key privat, token, atau kredensial di kode. Kunci tidak dicatat ke Logcat.
- Permintaan memakai HTTPS; tidak ada data naskah yang dikirim.

## Autentikasi (status jujur)

`LoginActivity` adalah **prototype tampilan**. Tidak ada autentikasi sungguhan, tidak ada
akun, dan **tidak ada kata sandi yang disimpan** — baik plain-text maupun hash. Kolom kata
sandi hanya divalidasi panjangnya lalu dibuang saat Activity ditutup. Tombol Google membuka
dialog demo. Login nyata (dan penyimpanan token yang aman) belum ada.

## Unduhan musik

Hanya versi penuh yang sah (mis. Audius) yang bisa diunduh. Preview 30 detik/stream
ditolak di UI dan di lapisan jaringan. File ditulis lewat MediaStore (`IS_PENDING`),
dan baris pending dihapus bila gagal.

## Audit keamanan pra-rilis (gelombang 5)

### Backup & transfer data

| Konfigurasi | Nilai | Arti |
|---|---|---|
| `android:allowBackup` | `false` | tidak ada backup otomatis |
| `android:fullBackupContent` | `false` | aturan backup lama dimatikan total |
| `android:dataExtractionRules` | `@xml/data_extraction_rules` | API 31+: cloud-backup **dan** device-transfer mengecualikan semua domain (root, file, database, sharedpref, external) |
| `android:debuggable` | tidak ada di manifest | build rilis `isDebuggable = false` |
| `android:usesCleartextTraffic` | `false` | HTTP polos ditolak |
| `android:networkSecurityConfig` | `@xml/network_security_config` | `cleartextTrafficPermitted="false"` |

Akibatnya: naskah, catatan, database Room, dan preferensi tidak bisa keluar lewat backup OS,
`adb backup`, atau pemindahan perangkat. Backup eksplisit (SAF) belum dibangun.

### Komponen & Intent
- Hanya `SplashActivity` (`MAIN`/`LAUNCHER`) yang `exported="true"`.
- Semua Activity lain, `NoveraMediaService`, dan tidak ada receiver/provider: `exported="false"`.
- Extras dibaca lewat `util/IntentExtras.kt`: `safeIdOrNull()` (≤ 64 karakter, hanya huruf/angka
  `_ . : -`), `safeId()` (dengan cadangan), `safeText()` (≤ 160 karakter, tanpa karakter kontrol).
  Jadi extras aneh tidak bisa memicu `NullPointerException` atau dipakai sebagai nama file.

### File, URI, dan jaringan
- Sumber audio hanya `content://` (MediaStore), `file://` di folder aplikasi dari pemindaian, atau
  `https://` untuk lagu internet.
- `MusicNet`: semua koneksi lewat `httpsConnection()` — skema selain HTTPS ditolak sebelum
  jaringan disentuh. Batas ukuran: teks 2 MB, gambar 8 MB, audio 200 MB.
- `MusicDownloads`: hanya HTTPS; nama file disanitasi (pemisah path, `..`, karakter kontrol,
  titik di awal) dan isi unduhan dibatasi 200 MB.
- Tidak ada API key/token di kode. Tidak ada logging ke Logcat; satu-satunya penulisan berkas
  diagnostik adalah `CrashReporter` ke `filesDir/last_crash.txt` (hanya build debug, tidak
  dikirim ke jaringan).
