# Novera v0.9.21 — Manajemen Berkas (tahap 4) + folder penyimpanan ZIP

Tahap 4 perombakan: menu sidebar **Manajemen Berkas** kini nyata. Satu layar
menampilkan hierarki naskah **Series → Volume → Season → Arc → Bab**, bisa dicari,
diganti namanya, dan Bab bisa dipindahkan ke Volume lain.

Rilis ini juga menambah **folder penyimpanan pilihan pengguna** (Storage Access
Framework). Pada pembukaan pertama setelah onboarding, Novera meminta folder itu.
Folder dipakai untuk **cadangan ZIP** dan **impor ZIP** berisi berkas `.txt`
sesuai hierarki. Tema navy + emas, Dynamic Bar, dan semua fitur lama tidak berubah.

## Yang berubah

### Layar Manajemen Berkas (`ui/files/FileManagerActivity.kt`)
- Dibuka dari sidebar **Manajemen Berkas** — menu ini tidak lagi berlabel
  "Segera hadir".
- Pohon nyata: Series → Volume → (Season → Arc) → Bab. Prolog dan Epilog ikut
  tampil di urutan bacanya. Volume/Season/Arc hanya muncul bila dipakai.
- Baris bisa dibuka-tutup (▸/▾) tanpa memuat ulang data. Series terbuka otomatis
  saat layar pertama dibuka.
- **Pencarian** di atas: menampilkan hasil datar (Series, Volume, Season, Arc, Bab)
  beserta jalur induknya. Bab dari hasil pencarian langsung membuka editor.
- **Ubah nama** lewat tekan-lama pada Series, Volume, Season, Arc, atau Bab.
- **Pindahkan bab**: tekan-lama Bab → pilih "Pindahkan bab" → pilih Volume tujuan
  di Series yang sama. Season/Arc lama dilepas karena milik Volume lama (aturan M1).

### Folder penyimpanan (`util/LibraryFolder.kt`)
- Baru: `ui/files/FolderSetupActivity.kt` muncul **sekali setelah onboarding**.
  Pengguna diminta memilih folder; izin SAF disimpan permanen (tahan restart).
- Langkah boleh dilewati. Permintaan yang sama tersedia lagi dari kartu folder di
  Manajemen Berkas.
- Nama folder dan statusnya tampil di kartu atas layar Manajemen Berkas.

### Cadangan ZIP (`util/NovelArchive.kt`, `util/LibraryArchive.kt`)
- Tombol **Cadangkan ZIP** menulis satu berkas di folder pilihan, nama
  `Novera-backup-yyyyMMdd-HHmm.zip`. Berkas dengan nama sama diganti, bukan menumpuk.
- Isi ZIP mengikuti hierarki nyata, satu dokumen satu berkas `.txt`:

  ```
  01 - Nama Series/Vol 01 - Nama Volume/Season 01 - Nama Season/Arc 01 - Nama Arc/01 - Bab 01 - Judul.txt
  ```

  Prolog dan Epilog menjadi `Prolog.txt` dan `Epilog.txt`. Karakter nama berkas yang
  tidak sah (`/ \ : * ? " < > |`) diganti tanda hubung.

### Impor ZIP
- Tombol **Impor ZIP** membuka pemilih berkas sistem. Novera membaca `.txt` di dalam
  ZIP, lalu membuat Series/Volume/Season/Arc/Bab sesuai jalur folder.
- Batas aman: 5.000 berkas dan 32 MB total. Berkas non-teks dan berkas di luar
  hierarki dilewati. Pesan hasil menyebut jumlah bab yang dibuat.
- Impor selalu **menambah** data baru; impor berulang membuat Series bernama sama
  lagi. Belum ada penggabungan otomatis.

### Perubahan kecil
- `NovelStore`: `moveChapter()` dan `importRows()` (tulis berurutan supaya
  ForeignKey Series/Volume terpenuhi, lalu muat ulang cache).
- `NoveraApp`: `LibraryFolder.bind()` saat start.
- `OnboardingActivity`: setelah selesai, lanjut ke Folder Setup bila folder belum
  dipilih.
- Tema, Dynamic Bar, dan mesin hitung kata/bahasa tidak disentuh.

## Verifikasi

- `:app:assembleDebug` — BUILD SUCCESSFUL.
- `:app:testDebugUnitTest` — **238 tes, 0 gagal** (6 tes baru untuk format ZIP:
  penamaan folder, isi arsip, pembacaan balik, dan penolakan berkas di luar hierarki).
- `:app:lintDebug` — BUILD SUCCESSFUL, 0 error.
- Audit statis: `static_audit.py` 0 blocker, `check_ui_contract.py` 15/15,
  `check_room_safety.py` 9/9.

## Batas yang jujur

- **Belum diuji di perangkat fisik.** Alur SAF (pilih folder, tulis ZIP, baca ZIP)
  hanya diperiksa lewat build, lint, dan tes JVM murni. Mohon coba di HP:
  pilih folder, cadangkan, lalu impor berkas ZIP-nya.
- Metadata di luar naskah (status, sinopsis, karakter, world, catatan) belum masuk
  ZIP. Format ZIP ini khusus naskah per bab.
- Belum ada cadangan otomatis terjadwal.
