# Novera v0.9.20 — Layar Statistik & Kata (tahap 3)

Tahap 3 perombakan: layar **Statistik & Kata** kini nyata di sidebar (☰), dengan
tiga sub-tab. Semua hitungan berjalan di background thread. Tema navy + emas,
Dynamic Bar, dan semua fitur lama tidak berubah.

## Yang berubah

### Layar Statistik & Kata (`ui/stats/StatsActivity.kt`)
- Dibuka dari sidebar **Statistik & Kata** — menu ini tidak lagi berlabel
  "Segera hadir".
- **Kartu total** dengan pemilih 4 mode (`Literal`, `CJK`, `Kata-kata`, `Semua`).
  Angka besar langsung berubah saat mode diganti, tanpa memuat ulang data.
  Ringkasan di bawahnya: jumlah bab dihitung, jumlah series, rata-rata kata per bab.

### Sub-tab Tren
- Sepuluh bab terbaru yang berisi naskah, masing-masing satu batang emas.
  Tinggi batang relatif ke bab terpanjang; angka kata di kanan.
- Bab kosong dilewati, bukan ditampilkan sebagai batang nol.

### Sub-tab Distribusi
- Porsi kata per **Series** atau per **Volume** (tombol segmen), lengkap dengan
  persentase dan jumlah kata.
- Volume tanpa kata tidak membuat baris kosong.

### Sub-tab Bahasa
- Memakai `LanguageEngine` v0.9.19: bahasa utama + persentase, total unit,
  karakter huruf, dan karakter netral (angka/emoji/tanda baca).
- Setiap bahasa menampilkan porsi dan rincian konteks (Dialog, Narasi, Monolog,
  Judul & Catatan).
- Analisis berjalan sekali di `Dispatchers.Default` saat layar dibuka; UI tetap
  responsif dan menampilkan status "Menganalisis naskah di latar belakang…".

### Perhitungan murni (`util/StatsReport.kt`)
- `summarize`, `modeTotal`, `byGroup`, dan `trend` — tanpa Android, sehingga diuji
  di JVM. Layar hanya menyusun tampilan dari hasilnya.

## Berkas
- Baru: `ui/stats/StatsActivity.kt`, `util/StatsReport.kt`,
  `res/layout/activity_stats.xml`, `test/.../StatsReportTest.kt`.
- Diubah: `AndroidManifest.xml` (StatsActivity), `ui/main/SidebarMenu.kt`,
  `ui/main/MainActivity.kt`, `res/values/strings.xml`, `res/values/styles.xml`,
  `app/build.gradle.kts`.

## Verifikasi (VM)
- `:app:assembleDebug` — BUILD SUCCESSFUL.
- `:app:testDebugUnitTest` — 232 tes, 0 gagal (9 tes baru untuk laporan statistik).
- `:app:lintDebug` — 0 error.
- `tools/static_audit.py` — LULUS, 0 blocker.
- `tools/check_ui_contract.py` — 15/15; `tools/check_room_safety.py` — 9/9.

## Belum diuji
- Tampilan dan rasa layar Statistik (tab, batang grafik, tombol mode) belum
  dilihat di perangkat fisik. Angka benar secara unit test, tetapi tata letak di
  layar kecil (mis. 360 dp) belum diperiksa.
- Akurasi deteksi bahasa masih memakai kalimat contoh di unit test, belum naskah
  panjang milik pengguna.
