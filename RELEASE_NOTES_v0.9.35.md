# RELEASE NOTES — v0.9.35 (versionCode 36)

**Tema rilis:** Cadangan ZIP lossless yang benar-benar andal + Manajemen Berkas baru +
dua bug data kritis tuntas (item baru tidak muncul & teks bab hilang) + tombol ✓ editor.

Semua pembaruan memakai identitas **Dark Navy + Warm Gold**. Tidak ada demo data, tidak
ada tombol mati, tidak ada keystore/kredensial yang disentuh.

---

## 1. Sistem Cadangan ZIP Penuh (SAF · Atomic · Lossless)

- **Folder terikat persisten** (`ACTION_OPEN_DOCUMENT_TREE` +
  `takePersistableUriPermission`): URI disimpan di SharedPreferences; validasi nyata
  sebelum setiap backup/scan (`DocumentFile` + izin persisten). Izin dicabut →
  peringatan jelas + tombol **"Ganti folder"** — tidak pernah gagal senyap.
- **ZIP atomik**: ditulis dulu ke `cacheDir` (staging), diverifikasi (entri > 0,
  ukuran > 0), baru distream ke folder SAF. Crash di tengah jalan tidak pernah
  merusak arsip lama. Nama sama diganti (tidak ada berkas `(1)`).
- **Struktur ZIP manusiawi & lossless**:
  ```
  NoveraBackup_20261228_112530_manual.zip
  ├── novera_manifest.json          (schema, versi app, ID, tanggal, statistik)
  ├── Series_01_<Judul>/
  │   ├── Sampul.jpg · Genre.txt · Pendahuluan.txt
  │   ├── INFO_KARAKTER/<Nama>.txt (+ <Nama>.jpg)
  │   ├── WORLDBUILDING/<Kategori>/<Entri>.txt
  │   ├── TIMELINE/timeline.json · NOTES/<Judul>.txt
  │   └── Vol_01_<Judul>/Season_01_<Judul>/Arc_01_<Judul>/01_<Bab>.txt
  └── Catatan_Cepat/<Catatan>.txt
  ```
  Judul Unicode (Indonesia, Jepang, Korea, Rusia) dipertahankan; karakter ilegal
  `/ \ : * ? " < > |` dibersihkan; panjang aman.
- **Gambar ikut**: sampul Series/Volume (gambar nyata bila ada, render gradien
  Novera bila belum ada) dan potret karakter — disalin tanpa kehilangan visual.
- **Pemulihan penuh**: manifest → tulis berurutan mengikuti ForeignKey dengan ID
  asli (idempoten, restore ulang tidak menduplikasi), naskah dibaca dari `.txt`,
  gambar disalin ke `filesDir/covers/` + kolom `coverPath`/`portraitPath`, progres
  nyata ("Memulihkan Bab 5/42…"), dan **Beranda/Library/Planning/Manajemen Berkas
  langsung menyegarkan** lewat bus reaktif. ZIP rusak dilaporkan jelas, tidak crash.
- **Fallback kompatibel**: ZIP lama tanpa manifest (pola `Novera-backup-*`) tetap
  diimpor lewat walk direktori.
- **Deteksi otomatis setelah clear data / install ulang**: saat memilih folder di
  onboarding maupun Manajemen Berkas, folder diskan; bila ada cadangan muncul
  dialog **Cadangan ditemukan** (tanggal, ukuran, isi dari manifest) dengan
  **Restore Latest Backup / Choose Backup File… / Skip**.

## 2. Pengaturan Cadangan Nyata (Pengaturan → Cadangan & Cloud + Manajemen Berkas)

- Auto-backup ON/OFF + frekuensi **15 mnt / 30 mnt / 1 jam / 6 jam / 12 jam /
  Harian / Mingguan / Manual saja** — tersimpan persisten dan **WorkManager
  disusun ulang seketika** setiap perubahan (dulu: jadwal simulasi).
- Retensi **5 / 10 / 20 / 30 / Tanpa batas** — hanya memangkas `*_auto.zip`
  terlama; `*_manual.zip` **tidak pernah** dihapus otomatis (diuji JVM).
- **"Backup hanya saat berubah"** (signature data) + **backup cepat saat menulis**
  5/10/15 menit selama Editor terbuka (hanya bila data berubah).
- **Backup Sekarang** nyata dengan progres, lalu status & daftar langsung segar.
- Status Google Drive tetap jujur: *belum terhubung* — tidak ada tombol palsu.
- Demo `BackupState`/`BackupEntry`/`BackupAdapter` dihapus; status kini
  SharedPreferences (`BackupPrefs`).

## 3. Manajemen Berkas Dirombak Total

- **Kartu status atas**: nama folder + ikon status (aktif / belum dipilih / izin
  dicabut), backup terakhir (tanggal · ukuran · AUTO/MANUAL), jadwal auto
  berikutnya, jumlah ZIP + total ukuran; aksi **Backup Now** (primer emas),
  **Pulihkan / Impor ZIP**, **Ganti folder**.
- **Tab Naskah vs Cadangan (ZIP)**: ZIP nyata di folder SAF ditampilkan dengan
  tanggal, ukuran, badge **AUTO/MANUAL**, dan menu ⋮ **Restore / Inspect Contents /
  Share-Export / Delete** — semuanya berfungsi.
- **Hierarki berikon + metadata**: sampul mini nyata untuk Series, ikon lapis/
  kalender/arc untuk Volume/Season/Arc, badge `.txt` untuk Bab, jumlah + kata +
  tanggal per baris.
- **Breadcrumb hidup** (Root › Series › Vol › …) yang bisa diketuk untuk naik,
  **pencarian** lintas semua jenis + ZIP, dan **menu sortir** (A–Z, Z–A, Terbaru,
  Terlama, Terbesar/Terbanyak kata).
- **Menu aksi per baris**: Buka / Ubah nama / Info / Export Single ZIP / Export
  TXT / Pindah Volume / Move to Trash — semua nyata (dulu menu Ekspor/Hapus di
  Library hanya toast).

## 4. BUG TUNTAS: Item Baru Lambat / Hilang

- **Akar 1 — tanpa reaktivitas**: layar menggambar sekali di `onViewCreated`;
  item baru tidak terlihat sampai pindah tab/restart. Kini `NovelStore` menyemburkan
  `StoreBus.bump()` pada setiap mutasi dan Beranda/Library/Planning/Manajemen
  Berkas mengoleksi `StoreBus.changes` → item baru tampil < 1 frame.
- **Akar 2 — dual-ID**: cache domain membuat ID sendiri sementara Room membuat
  UUID lain; navigasi berbasis ID cache gagal mengenai baris Room. Kini SATU ID
  dipakai sejak awal (upsert eksplisit ber-ID), sehingga buat → tampil → edit →
  simpan selalu mengenai baris yang sama. `genre/tag/status/sinopsis` juga kini
  ikut tersimpan (dulu sebagian kembali ke default setelah muat ulang).

## 5. BUG TUNTAS: Teks Bab Hilang Setelah Keluar & Reopen

- **Akar**: `saveContent` mencari baris Room lewat struktur Volume; bila bab baru
  belum sempat masuk Room (persist masih berjalan) simpanan **dibuang senyap** —
  teks hanya hidup di memori dan hilang setelah aplikasi ditutup. Ditambah:
  versi autosave yang GAGAL ditulis tetap ditandai "written" sehingga flush
  pura-pura sukses.
- **Perbaikan**: pencarian baris per-ID + **retry 4 detik**, `saveContent`
  mengembalikan Boolean sukses, `StoryAutosave` hanya menandai versi yang benar-
  benar masuk disk sebagai written + retry 3× otomatis, dan flush tidak pernah
  menggantung saat disk gagal.
- **Penjaga tambahan**: `isInitializing` mencegah TextWatcher menyimpan `""` di
  atas naskah asli saat editor mengisi teks awal; snapshot revisi tersimpan
  membedakan "sudah aman" vs "masih kotor" (`isDirty`).

## 6. Editor: Tombol ✓ dan Dialog Keluar

- **Tombol ✓ kiri atas** (44dp, ripple emas): simpan andal + keluar **seketika
  tanpa dialog** — tidak ada satu karakter pun hilang.
- **Kembali / gestur back** (OnBackPressedCallback, prediktif-back): bila ada
  perubahan → dialog **"Simpan perubahan sebelum keluar?"** dengan tiga tombol
  berfungsi: **Simpan & Keluar** (flush atomik → keluar), **Buang Perubahan**
  (kembali ke revisi tersimpan → keluar), **Batal** (tetap di editor). Tanpa
  perubahan → keluar mulus tanpa alarm palsu.

## 7. Tes & Build

- Tes JVM baru/diperbarui: `NoveraBackupTest` (format nama auto/manual + stempel
  waktu, sanitasi Unicode, hierarki ZIP + gambar + manifest, round-trip restore
  penuh, fallback arsip lama, arsip rusak tidak crash, retensi tidak menyentuh
  manual), `StoreBusTest` (monotonik + observasi), `StoryAutosaveTest` (versi
  gagal tidak dianggap written, retry sampai sukses, anti-timpa revisi lama).
- Gates CI: `check_room_safety` dan `check_ui_contract` tetap hijau; audit statis
  0 blocker. `testDebugUnitTest` + `assembleDebug` + `lintDebug` dijalankan CI.
- Versi: `versionCode 36`, `versionName "0.9.35"` — tetap hanya di
  `app/build.gradle.kts`, dibaca lewat `BuildConfig`.

## Cara Menguji Singkat

1. **Backup manual**: Manajemen Berkas → *Backup Sekarang* → buka folder pilihan
   di PC/ZArchiver: `NoveraBackup_*_manual.zip` + hierarki folder + `Sampul.jpg`.
2. **Clear data → restore**: hapus data aplikasi → buka → pilih folder yang sama
   → dialog *Cadangan ditemukan* → *Restore Latest Backup* → Beranda/Library
   langsung berisi semua Series/Bab + gambar.
3. **Auto-backup**: Cadangan & Cloud → nyalakan Auto-backup + pilih "Setiap 15
   menit" → tunggu; ZIP `*_auto.zip` muncul; retensi memangkas lama, ZIP manual
   aman.
4. **Buat instan**: buat Series/Volume/Season/Arc/Bab dari FAB `+` → item langsung
   muncul di Beranda/Library tanpa pindah tab.
5. **Editor**: ketik → ketuk ✓ kiri atas → keluar tanpa dialog → buka lagi:
   teks utuh. Ketik lagi → tekan Back → dialog muncul → coba Batal / Buang /
   Simpan & Keluar.
