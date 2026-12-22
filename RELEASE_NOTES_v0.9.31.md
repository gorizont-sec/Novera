# Novera v0.9.31 — Catatan rilis

Rilis ini melengkapi permintaan pengguna: **ekstensi YouTube Music kini benar-benar
berfungsi**, lagu internet **selalu diputar dalam versi terbaik** (bukan terjebak
preview 30 detik), halaman Hot Songs tidak terpotong lagi di skala font besar, dan
**sisa terakhir** tulisan Demo/Prototype/Simulasi dibersihkan dari seluruh aplikasi.

## 1. Ekstensi YouTube Music — berfungsi penuh (v2.4.9)

- Status di Repo Sumber berubah dari **"Segera"** menjadi **"Terinstal"** dan bisa
  langsung dicoba: pencarian Telusuri kini menggeliat satu provider baru — katalog
  **YouTube Music** (lagu, bukan video biasa).
- **Streaming lagu PENUH langsung** — tanpa potongan 30 detik — lewat **jaringan Piped
  publik** (instances komunitas NewPipe/LibreTube; HTTPS saja, **tanpa API key**).
- **Streaming SAJA, unduhan sengaja dimatikan**: menyimpan berkas dari YouTube
  melanggar ketentuan layanannya, jadi tombol unduh untuk sumber ini menampilkan
  pesan jujur ("diputar langsung sebagai stream — unduhan tidak tersedia").
  Kebijakan yang sama berlaku untuk Radio Browser (sebelumnya celah: unduhan radio
  ikut lolos di layar Telusuri M3 — kini tertutup terpusat di `MusicNet.isDownloadable`).
- 10 lagu teratas hasil pencarian di-resolve paralel seperti Audius supaya antrean
  langsung berisi URL yang siap diputar; URL stream di-cache ±10 menit (replay
  tidak menunggu) dan di-segarkan otomatis saat diputar ulang.
- Pengguna lama: ekstensi ini **auto-terinstal sekali** (migrasi satu langkah
  `migrated_0931`) — setelah itu pilihan pasang/lepas Anda yang dihormati.

## 2. Lagu internet selalu versi terbaik (perbaikan akar)

Sebelumnya hanya tap pertama di Telusuri yang meng-upgrade lagu internet. Jika lagu
berikutnya datang lewat **auto-next / previous / loncat antrean**, pemutar langsung
memakai data mentah: preview Apple/Deezer tetap 30 detik dan lagu YouTube Music
(belum ber-URL saat masuk antrean) tidak bunyi sama sekali.

Sekarang **semua jalur pemutaran** melewati satu pintu persiapan (`prepareTrack` di
`engineStart`):

- Preview 30 detik **dicocokkan otomatis ke versi penuh Audius** (sistem pencocokan
  kata-judul + durasi yang sudah teruji sejak r1.10).
- URL CDN Audius & stream YouTube Music **di-segarkan setiap diputar** — tidak ada
  lagi lagu "mati" di tengah antrean internet.
- Badge tetap jujur: "Full" untuk versi penuh, "Preview" hanya jika memang tidak
  ada versi penuh yang legal ditemukan.

## 3. Halaman Hot Songs tidak terpotong lagi

Tinggi halaman carousel "Hot Songs" sebelumnya **angka tetap 288dp** — di perangkat
dengan skala font besar, baris ke-4 (contoh: "Sleigh Ride — The Ronettes") terpotong
setengah. Sekarang tingginya mengikuti isi (`wrap_content` di kontainer maupun
halaman), jadi baris ke-4 selalu utuh di semua ukuran font.

## 4. Pembersihan total label Demo/Prototype/Simulasi

Sisa terakhir di layar non-Musik dihapus (v0.9.30 sudah membersihkan layar Music):

- **Login**: "Prototype — tidak ada autentikasi sungguhan" → "Mode lokal — profil
  tersimpan di perangkat".
- **Backup**: "Simulasi — integrasi Drive API di tahap engineering" → teks netral;
  tombol "(Simulasi)" → "(menyusul)"; toggle cloud → "belum aktif".
- **Consent & ToS**: bullet "Prototype tidak mengunggah…" → "Novera tidak mengunggah…".
- **Import/Export**: kalimat usang "hasil ekspor di prototype hanya simulasi" diganti
  dengan keadaan nyata (ekspor/impor berjalan di perangkat).
- **Dialogs (Lupa kata sandi), FAQ, Timeline, Privacy, Profil**: semua kalimat
  "prototype" diganti teks netral.
- Fungsi `demoToast` (129 pemakaian) diganti nama `toast` — pesan tetap netral tanpa
  label apa pun; `googleDemo`/`coverPickerDemo` → `googleSignInInfo`/`coverPickerInfo`.

## 5. Detail kecil ikut membaik

- Pesan unduhan untuk sumber streaming kini menyebut sumbernya ("YouTube Music
  diputar langsung sebagai stream — unduhan tidak tersedia…").
- Footer transparansi Repo & catatan repo mencantumkan YouTube Music.
- Katalog Repo: 15 ekstensi — **8 berfungsi penuh** (Audius, Internet Archive,
  Apple Music, Deezer, Wikimedia Commons, MusicBrainz, Radio Browser, YouTube Music),
  7 masih diumumkan jujur sebagai "Segera".
- Tes baru `MusicYtTest` (13 kasus: URL, video id, pilihan stream AAC-lebih-dulu,
  TTL cache) + tes katalog diperbarui; seluruh tes JVM tetap lulus.

## 6. Catatan teknis

- Tidak ada API key, tidak ada kredensial, HTTPS saja — sama seperti semua provider.
- Guard CI (22 layar Music), kebijakan Room/backup, Dynamic Bar, dan semua fitur
  M3 Expressive tidak disentuh.
