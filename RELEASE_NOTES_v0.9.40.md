# Novera v0.9.40 — Restore Cadangan ZIP Andal + Struktur `Novera_Backup/`

> *Cadangan yang dipulihkan harusnya terasa seperti tidak pernah hilang — judul, isi,
> dan sampulnya kembali bersamaan, tanpa perlu menutup aplikasi.*

**v0.9.40 menutup dua bug fatal sistem Backup & Restore ZIP** yang ditemukan lewat
pengujian nyata di perangkat, merapikan struktur arsip ke standar baru
**`Novera_Backup/`**, dan menyambungkan **`google-services.json` dari secret GitHub**
di CI/Release supaya APK resmi dapat aktif terhubung ke Firebase (FCM Topics).

---

## 1) BUG FATAL — restore "berhasil" tetapi Beranda tetap kosong

**Gejala.** Hapus data aplikasi → pilih folder cadangan → dialog *Cadangan ditemukan*
mendeteksi `2 Series · 4 Bab · 2 Karakter · 1 Catatan` → ketuk pulihkan → **Beranda
tetap kosong** (`Mulai dari Series pertamamu`) dan **Manajemen Berkas tetap kosong**
(`Belum ada naskah`). Data baru muncul setelah aplikasi **ditutup paksa dan dibuka ulang**.

**Akar masalah.** Seluruh proses pemulihan dibungkus **satu** `runCatching`. Progress
pemulihan (`onProgress`) memperbarui teks dialog dari thread latar; begitu pembaruan UI
itu melempar, blok `runCatching` menelan kegagalan dan **`NovelStore.load()` di akhir
tidak pernah dijalankan** — padahal sebagian besar data sudah tertulis di Room. Layar
pun terus menggambar cache lama yang kosong sampai aplikasi dimulai ulang.

**Perbaikan.**
- `NovelStore.load()` + `StoreBus.bump()` kini dijalankan di blok **`finally`** — apa pun
  hasil setiap langkah, cache layar selalu dimuat ulang dan seluruh layar diberi tahu.
- Setiap jenis entitas ditangani **terpisah**: satu baris gagal tidak membatalkan
  seluruh pemulihan; kegagalan dicatat dan dilaporkan.
- Progress dialog dikirim ke **main thread** (`runOnUiThread`) sehingga tidak lagi bisa
  membatalkan pemulihan.
- Dialog **"Pemulihan selesai"** menampilkan jumlah nyata:
  *"Berhasil memulihkan 2 Series, 4 Bab, 2 Karakter, 1 Catatan, 5 Gambar."*
- Gambar diverifikasi `exists() && length() > 0` sebelum jalurnya disimpan ke Room.

## 2) BUG FATAL — semua sampul & foto karakter hilang setelah restore

**Gejala.** Setelah aplikasi dibuka ulang, judul dan jumlah bab kembali, tetapi
**seluruh sampul Series, sampul Volume, dan foto Karakter berubah jadi placeholder**
padahal berkas `.jpg`-nya ada di dalam ZIP.

**Akar masalah.** Saat **menulis** ZIP, folder Series dinamai menurut urutan **judul
(A–Z)**; saat **membaca**, nama folder dihitung dari urutan **array manifest** (urutan
pembuatan). Bila keduanya berbeda — misalnya "Mirei" dibuat lebih dulu tetapi
"Jdkdjdjd" lebih dulu secara alfabet — jalur `Sampul.jpg` yang dicari tidak pernah ada,
sehingga `coverPath` tetap kosong dan gambar tidak pernah dirender.

**Perbaikan.**
- Manifest **schema 2** mencantumkan **jalur relatif eksplisit** untuk setiap gambar dan
  berkas: `cover`, `portrait`, dan `file` pada masing-masing entitas.
- Pembaca ZIP kini **toleran**: awalan `Novera_Backup/`, garis miring awal, dan kapitasi
  nama berkas (`Epilog.txt` = `EPILOG.txt`, `SAMPUL.JPG` = `Sampul.jpg`).
- Urutan folder Series saat membaca mengikuti **urutan judul yang sama** seperti saat
  menulis, sehingga arsip lama tetap ketemu.
- **Fallback pemindaian**: bila jalur eksplisit tidak ada, Novera memindai
  `Series_*/Sampul.jpg`, `Vol_*/Sampul.jpg`, dan `INFO_KARAKTER/*` lalu mencocokkan
  nama (kapitasi diabaikan); bila hanya ada satu Series/Karakter, satu-satunya gambar
  dipakai.
- Isi bab hanya diambil dari kandidat yang **benar-benar unik** — tidak ada lagi isi
  bab yang tertukar karena fallback nama yang sama.

## 3) Struktur arsip baru: `Novera_Backup/`

ZIP kini berakar pada satu folder standar yang rapi dibaca manusia dan siap untuk fitur
Novera berikutnya:

```text
Novera_Backup/
├── novera_manifest.json      (schema 2: jalur relatif semua berkas + statistik)
├── README_BACKUP.txt         (panduan memulihkan + penjelasan folder)
├── CHECKSUMS.sha256          (SHA-256 setiap berkas; diverifikasi saat restore)
├── Catatan_Cepat/<Judul>.txt
├── Series_01_<NamaSeries>/
│   ├── Genre.txt · Pendahuluan.txt · Sampul.jpg
│   ├── INFO_SERIES/series.json
│   ├── INFO_KARAKTER/<Nama>.txt (+ <Nama>.jpg)
│   ├── WORLDBUILDING/<Kategori>/<Entri>.txt
│   ├── TIMELINE/timeline.json
│   ├── PLOT_DAN_STRUKTUR/struktur.json
│   ├── CATATAN_PENULIS/<Judul>.txt
│   ├── KONTINUITAS_DAN_KANON/ · ENSIKLOPEDIA/ · REFERENSI_DAN_RISET/ · GALERI/
│   ├── PEDOMAN_PENULISAN/ · STORYBOARD/ · MUSIC_STUDIO/ · CANVAS/ · AI_ASSISTANT/ · PUBLIKASI/
│   └── Vol_01_<NamaVolume>/
│       ├── Prolog.txt · Sampul.jpg
│       ├── INFO_VOLUME/ · OUTLINE_VOLUME/ · RINGKASAN_VOLUME/ · CATATAN_VOLUME/ · DRAF_DAN_REVISI/
│       └── Season_01_<NamaSeason>/
│           ├── INFO_SEASON/ · OUTLINE_SEASON/
│           └── Arc_01_<NamaArc>/
│               ├── INFO_ARC.txt · Prolog.txt · 01_<NamaBab>.txt · EPILOG.txt
│               ├── OUTLINE_ARC/ · RINGKASAN_BAB/ · PETA_ADEGAN/
│               └── DRAF_DAN_REVISI/ · PROOFREADING/ · FEEDBACK/
├── TEMPLATE_NOVERA/ · PENGATURAN_NOVERA/pengaturan.json · MEDIA_BERSAMA/
```

Folder yang belum berisi data ditandai `README.txt` singkat supaya standarnya tetap
terlihat. `PENGATURAN_NOVERA/pengaturan.json` berisi pengaturan non-rahasia (frekuensi
auto-backup, retensi, tema, nama folder) — **tidak ada token, kredensial, atau
`google-services.json`** di dalamnya. Arsip lama tanpa `Novera_Backup/` dan tanpa
manifest tetap bisa dipulihkan lewat jalur kompatibel.

## 4) Perbaikan UI & konsistensi

- **Tab `Naskah` kini terbaca** — sebelumnya teks tab aktif memakai `gold_ink`
  (#201A0B, hampir hitam) di atas pil navy gelap; kini `gold_text` (emas hangat) di atas
  `bg_pill_soft`, sesuai palet **Dark Navy + Warm Gold**.
- **Kartu status & daftar naskah langsung menyegar** setelah restore/backup —
  "Backup terakhir: belum ada" dan "Belum ada naskah" tidak lagi menggantung padahal
  data dan 7 ZIP sudah ada. Bila `BackupPrefs` kosong (setelah clear data) tetapi folder
  sudah berisi ZIP, **cadangan terbaru di folder** ditampilkan.
- **Dialog `Cadangan ditemukan` berbahasa Indonesia**: *Pulihkan Cadangan Terbaru*,
  *Pilih File Backup…*, *Lewati*; menu ZIP menjadi *Pulihkan*, *Lihat Isi Arsip*,
  *Bagikan / Ekspor*, *Ekspor ZIP Series*, *Ekspor TXT*, *Pindah ke Tempat Sampah*.
- **Timestamp konsisten**: nama berkas memakai **zona waktu perangkat** (bukan UTC),
  dan waktu di dialog diambil dari `createdAt` manifest — filename `20261230_102110`
  tidak lagi tampil sebagai `17:21`.
- **Kartu Library (Grid)** diberi jarak: padding kartu 6dp kiri/kanan + 10dp bawah,
  judul diberi ruang kanan, dan tombol **⋮** diberi margin supaya tidak menabrak judul
  kartu di sebelahnya.

## 5) Firebase di CI & Release

- Secret **`GOOGLE_SERVICES_JSON_BASE64`** kini didekode menjadi `app/google-services.json`
  **sebelum build** di `android-ci.yml` dan `release.yml`. Bila secret diisi, APK resmi
  terhubung ke Firebase sehingga **FCM Topics** (`novera_all`, `novera_updates`,
  `novera_greetings`) aktif; bila tidak diisi, build tetap hijau tanpa Firebase karena
  plugin `com.google.gms.google-services` bersifat kondisional.
- `google-services.json` **tidak pernah di-commit** (dijaga `.gitignore`).
- Karena token integrasi pengerjaan tidak memiliki izin **Workflows**, isi workflow final
  disediakan siap tempel di root repo: **`release-workflow.yml.txt`** dan
  **`ci-workflow.yml.txt`**. Tempelkan sekali ke `.github/workflows/` untuk mengaktifkan
  langkah Firebase pada build resmi.

## 6) Build & pengujian

- **388 tes JVM, 0 gagal** — termasuk **6 kasus baru v0.9.40**:
  jalur relatif di manifest, restore ketika urutan Series di manifest berbeda dengan
  urutan folder (regresi bug gambar), toleransi awalan/kapitasi nama berkas, fallback
  pemindaian gambar, verifikasi `CHECKSUMS.sha256` (mendeteksi berkas yang diubah),
  dan ringkasan `RestoreResult`.
- `assembleDebug`, kompilasi androidTest, dan `lintDebug` dijalankan CI;
  build tanpa `google-services.json` tetap sukses.
- Versi: `versionCode 41`, `versionName "0.9.40"` — hanya di `app/build.gradle.kts`.

## 7) Cara menguji di perangkat

1. **Backup**: Manajemen Berkas → *Backup Sekarang* → buka ZIP di ZArchiver/PC:
   struktur `Novera_Backup/`, `README_BACKUP.txt`, dan `CHECKSUMS.sha256` ada.
2. **Restore tanpa restart**: hapus data aplikasi → buka Novera → pilih folder yang sama
   → dialog *Cadangan ditemukan* → *Pulihkan Cadangan Terbaru* → **Beranda, Library,
   dan Manajemen Berkas langsung berisi** semua Series/Bab, dan dialog ringkasan
   menampilkan jumlah yang benar.
3. **Gambar kembali**: sampul Series/Volume dan foto karakter tampil, bukan placeholder.
4. **Integritas**: ubah satu berkas di dalam ZIP lalu pulihkan — dialog melaporkan
   jumlah berkas yang tidak cocok dengan checksum.
5. **Bahasa & waktu**: dialog memakai label Indonesia dan waktu cadangan sesuai zona
   waktu perangkat.
6. **Firebase (opsional)**: isi secret `GOOGLE_SERVICES_JSON_BASE64`, tempel kedua
   templat workflow, lalu bangun ulang — build melaporkan *"google-services.json ditulis
   dari secret"*.

## Catatan pemasangan

APK ditandatangani keystore tetap — **pasang langsung di atas v0.9.39 tanpa uninstall**.
Cadangan buatan v0.9.35–v0.9.39 tetap bisa dipulihkan (jalur kompatibel + fallback
pemindaian); cadangan baru memakai struktur `Novera_Backup/` schema 2.

*Salam hangat, Tim Novera & Gorizont.*
