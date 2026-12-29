# RELEASE NOTES — v0.9.36 (versionCode 37)

**Tema rilis:** dua perbaikan langsung dari laporan pengguna v0.9.35 —
(1) **force close saat membuka Manajemen Berkas** dan (2) **Volume/Season/Arc/Bab baru
tidak langsung muncul di layar Series/Volume/Season/Arc** (harus keluar-masuk dulu).

## 1. Force close di Manajemen Berkas — TUNTAS

- **Gejala:** mengetuk *Manajemen Berkas* saat sudah ada Series dan Bab → aplikasi
  langsung tertutup (force close).
- **Akar masalah:** lima teks format metadata (mis. `%1$d dokumen · %2$d kata`) memakai
  `%d`, padahal jumlah kata dikirim sebagai teks berpemisah ribuan (`"4.250"`, hasil
  `Ext.fmt`). `String.format` menolak `%d` untuk `String` → `IllegalFormatConversionException`.
  Perbaikan sudah masuk ke kode sumber pada commit terakhir v0.9.35, tetapi APK yang
  terbit dibangun dari commit sebelum perbaikan itu.
- **Perbaikan:** format kata kini `%s` (`bk_info_series`, `bk_info_chapter`,
  `files_series_meta`, `files_volume_meta`, `files_chapter_meta`); warna breadcrumb
  diubah dari ID resource ke warna terurai (`ContextCompat.getColor`); `view!!` pada
  Beranda/Planning diganti `requireView()`. Lint Android CI: 0 error.

## 2. Layar detail kini REAKTIF — item baru muncul seketika

- **Gejala:** membuat Volume di dalam Series → Volume baru hanya muncul setelah keluar
  dari Series dan masuk lagi. Sama untuk Season, Arc, dan Bab.
- **Akar masalah:** `NovelStore` sudah memasukkan item ke memori seketika dan memberi
  sinyal lewat `StoreBus`, tetapi **hanya** Beranda/Library/Planning/Manajemen Berkas
  yang mendengarkan sinyal itu. `SeriesActivity`, `VolumeActivity`, `SeasonActivity`,
  dan `ArcActivity` digambar satu kali di `onCreate` dan tidak pernah digambar ulang.
- **Perbaikan:** helper baru `observeNovelData { render() }` (`util/ReactiveUi.kt`)
  membuat Activity menggambar ulang setiap kali data novel berubah — termasuk saat
  kembali dari layar pembuatan. Dipasang di keempat layar detail:
  - **Series:** header (jumlah Volume/dokumen/kata), daftar Volume di Overview, tab
    Structure (pohon Volume → Season → Arc → Bab), Characters, World, Timeline, Notes.
    Pencarian karakter kini memasang watcher satu kali (dulu ikut terpasang ulang
    setiap render).
  - **Volume:** progres dokumen, daftar Season, daftar Bab langsung (mode tanpa
    Season), dan roster karakter.
  - **Season:** Prolog, daftar Arc, Bab tanpa Arc, Epilog.
  - **Arc:** daftar Bab di Arc (termasuk Bab yang baru dipindahkan ke Arc).
- **Pengaman:** bila Series/Volume/Season/Arc dihapus dari layar lain saat layar
  detailnya terbuka, layar menutup dengan rapi (`finish()`), bukan crash `!!`.

## 3. Build & tes

- `testDebugUnitTest`: 339 tes, 0 gagal (Robolectric/Room disertakan).
- `assembleRelease` berhasil; Android CI menjalankan `testDebugUnitTest`,
  `assembleDebug`, kompilasi androidTest, dan `lintDebug`.
- Versi: `versionCode 37`, `versionName "0.9.36"` — hanya di `app/build.gradle.kts`,
  dibaca lewat `BuildConfig`.

## Cara menguji di perangkat

1. Perbarui dari v0.9.35 lewat dialog pembaruan dalam aplikasi (atau pasang APK ini).
2. Buka **Manajemen Berkas** dengan beberapa Series dan Bab: daftar tampil tanpa
   force close; metadata "N dokumen · 4.250 kata" tampil benar.
3. Buka Series → *Tambah Volume* → buat → kembali ke Series: **Volume baru langsung
   terlihat** di Overview dan Structure tanpa keluar-masuk.
4. Buka Volume → buat Season → kembali: Season langsung tampil. Buka Season →
   *Buat Arc* → Arc langsung tampil. Buka Arc / Volume (tanpa Season) → tambah Bab →
   Bab langsung tampil.
5. Buka Arc, pilih *Tambah Bab* → "Pakai Bab yang ada": Bab langsung berpindah ke
   daftar Arc.
