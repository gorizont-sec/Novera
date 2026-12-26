# Novera v0.9.33 — Statistik & Kata besar: dasbor beranimasi, Two-Pass bahasa, jam menulis nyata, Recap ala Wrapped

Rilis ini merombak **Statistik & Kata**, memperbaiki akurasi deteksi bahasa secara
mendasar (Two-Pass), menambah **pelacakan riwayat harian + jam menulis nyata**, dan
memperkenalkan **Recap Otomatis ala Wrapped**. Semua angka memakai data nyata yang
tersimpan di perangkat — **tanpa demo, tanpa angka fiktif, tanpa tombol mati**.

## 1. Satukan penghitungan kata (hapus dual counting)

- `NovelStore.countWords` (dulu `split(Regex("\\s+"))`) kini **memakai `WordCountEngine`
  sebagai satu-satunya sumber kebenaran** (mode Kata-kata, per code point Unicode).
- Angka `wordCount` di database Room, Editor (`tvWordCount`), dan layar Statistik
  kini **100% konsisten** — termasuk teks CJK, emoji, angka, dan tanda baca (dulu
  `...` atau `123` ikut terhitung sebagai "kata").
- `StoryAutosave` kini memberi hook `onSaved` dan Editor menyegarkan label hitungan
  setiap simpan berhasil; setiap autosave juga mencatat delta harian (lihat poin 3).

## 2. Akurasi `LanguageEngine` — algoritma Two-Pass

Masalah nyata: novel berbahasa **Indonesia + Rusia** (nama tokoh asing + dialog pendek)
menampilkan palsu `Tidak diketahui (20,3%)`, `Melayu (2,1%)`, `Spanyol (0,7%)`,
`Italia (0,4%)`, `Filipino (0,1%)`, dan `Turki (1 kata)` karena tiap potongan pendek
dinilai sendiri tanpa konteks dokumen.

Solusi:

- **Pass 1 — Profil bahasa dominan dokumen (`Document Prior`)**: skor agregat seluruh
  potongan Latin (mengabaikan potongan < 3 kata), lalu bahasa dominan ditentukan dari
  **volume unit potongan yang terbukti kuat** — satu kata nyasar tidak bisa merebut prior.
- **Pass 2 — Klasifikasi dengan prior & konteks tetangga**:
  - Aksara non-Latin (Sirilik, Kana, Han, Hangul, Arab, Thai, dst.) tetap langsung
    lewat Unicode Script Ranges (hampir nol false positive).
  - Potongan Latin **pendek (< 4 kata) atau ambigu MENGWARISKAN bahasa Latin dominan
    dokumen** — bukan dilabeli Turki/Spanyol/Italia/Filipino hanya karena 1 kata
    kebetulan cocok stopword atau diakritik nama tokoh.
  - **Nama tokoh (Title Case di tengah kalimat) diabaikan** saat menilai stopword/
    diakritik asing — nama karakter tidak lagi dianggap bahasa asing.
  - **Indonesia vs Melayu dipisahkan tegas**: kata irisan (`dan`, `yang`, `di`, `itu`,
    `kita`, ...) diberi bobot RENDAH SETARA untuk keduanya; hanya kata pembeda kuat
    (`tidak/gak/bisa/karena/saja/banget/sih/dong...` vs `kerana/sahaja/awak/macam/
    hendak/ialah/bahawa...`) yang menentukan. Potongan yang beda tipis dari bahasa
    dominan dokumen digabung ke bahasa dominan.
  - **Ambang bahasa sekunder Latin**: baru boleh muncul bila punya **>= 2 kata unik
    khas di luar nama diri DAN margin skor** terhadap bahasa dominan.
  - **Fokus Bahasa Naskah (opsional)**: pilih bahasa novelmu dari tab BAHASA —
    prior constraint nyata, bukan data palsu (default: Deteksi Otomatis, tersimpan).
  - **"Tidak diketahui" menyusut drastis**; ketuk kartunya untuk melihat contoh
    potongan yang belum teridentifikasi (`unknownSamples`).
- Tes baru: novel Indonesia+Rusia dengan nama asing & dialog pendek TIDAK memunculkan
  Turki/Spanyol/Italia/Filipino/Melayu palsu; teks Indonesia+Jepang+Inggris tetap
  proporsional; fokus bahasa memblokir bahasa Latin luar; nama tokoh berulang aman.

## 3. Riwayat harian & jam menulis nyata (file baru)

- **`data/StatsHistoryStore.kt`** — snapshot harian (`YYYY-MM-DD`) nyata: delta &
  total akhir 4 mode (`Literal`, `CJK`, `Kata-kata`, `Semua`), id Series & Bab yang
  dikerjakan, rekor bab terpanjang, hari paling produktif. Tertulis otomatis setiap
  `NovelStore.saveContent` (autosave & simpan manual). **Seed awal otomatis** dari
  tanggal ubah bab yang sudah ada (tanpa angka fiktif, penanda sekali-jalan).
  Tulis atomik (tmp + rename) — aman dari crash.
- **`util/UsageTracker.kt`** — durasi aktif pengguna di Novera via
  `ActivityLifecycleCallbacks` (resumed–paused) + **jeda otomatis saat background/
  layar mati**, simpan inkremental tiap ±30 detik (force-stop tidak membuang waktu).
  Total detik per hari/bulan/tahun + **durasi per Series** selama Editor bab itu
  terbuka. Semua dipakai nyata oleh Statistik & Recap.

## 4. Rombak total `StatsActivity` — dasbor elegan & beranimasi

- **Header kartu total**: angka besar **count-up** saat dibuka/mode diubah +
  chip ringkas `Jumlah Bab`, `Series Aktif`, `Rata-rata/Bab`, `Waktu Menulis`.
- **TREN**: filter `7 Hari | 14 Hari | 30 Hari | Bulan Ini | Semua`;
  **LineChartView** (custom Canvas): kurva bezier halus, gradasi emas transparan di
  bawah kurva, **path progress animation** mengalir kiri→kanan mengikuti data nyata,
  **geser horizontal** untuk hari-hari sebelumnya, tooltip tanggal+jumlah+delta
  (`+N`/`-N`); **BarChartView**: **staggered grow** naik satu per satu (decelerate),
  rounded top, batang tertinggi disorot emas terang, toggle `Per hari`/`Per bab`,
  tap batang membuka bab terkait di Editor.
- **DISTRIBUSI**: pil `Series | Volume | Bab`; **DonutChartView**: sweep angle
  animation berurutan, pusat menampilkan total & persen irisan tersentuh, tap irisan
  memunculkan efek pop; legenda berurutan dengan progress bar tipis, persentase
  akurat 1 desimal, **klik untuk langsung membuka** Series/Volume/Bab.
- **BAHASA**: donut bahasa (emas utama, biru es untuk Rusia, pastel elegan untuk
  lainnya), tombol **Fokus Bahasa** (ikon filter), kartu tiap bahasa berisi persen,
  jumlah unit, *context pills* (`Dialog`, `Narasi`, `Monolog`, `Judul`) dengan mini
  stacked bar, dan klik untuk rincian; saat analisis berjalan di
  `Dispatchers.Default` tampil garis progres berkedip halus.
- Transisi sub-tab fade + slide, indikator tab mengikuti TabLayout, warna seluruhnya
  dari tema **Dark Navy + Warm Gold** (day/night aman).

## 5. Recap Otomatis ala Wrapped (fitur baru)

- **`util/RecapManager.kt`** — jadwal Recap tersimpan persisten (Mingguan siap tiap
  pergantian pekan, Bulanan tiap awal bulan, Tahunan `Recap 2026` siap di akhir
  tahun sejak 26 Des, Nonaktif); penjadwal murni Kotlin (dites JVM). Recap dihitung
  dari `StatsHistoryStore` + `UsageTracker` + `NovelStore` + `LanguageEngine`.
- **Aturan kemunculan TANPA tombol kosong**: banner bercahaya emas di atas
  Statistik **hanya tampil bila recap periode baru sudah jadi & punya data nyata
  & belum dilihat** (contoh: *"✨ Recap 2026-mu sudah siap — Lihat kilas balik
  menulismu"*). Belum ada recap siap = ruang otomatis rapi tanpa kotak kosong.
  Arsip periode lama (hanya yang berisi data nyata) ada di menu ⚙️ kanan atas.
- **`ui/stats/RecapActivity.kt`** — layar story 6 slide full-screen:
  1. Pembuka *"Kilas Balik <Periode>-mu di Novera"* + partikel glow Warm Gold
     (`ParticlesView`).
  2. Total waktu bersama Novera — **count-up** `X jam Y menit` dari UsageTracker.
  3. Total kata (count-up) + jumlah bab + **tanggal & rekor hari terproduktif**.
  4. Series Andalanmu — reveal card scale+glow + top 3 (judul, bab, persen).
  5. Bahasa & Gaya Menulis — mini donut beranimasi + rasio Dialog/Narasi/Monolog.
  6. Kartu ringkasan bergaya poster + tombol **Bagikan Gambar** (render view →
     PNG → Android Share Sheet asli, via FileProvider) + **Selesai** (tandai dilihat).
  - Progres segmen di atas: tap kanan = lanjut, tap kiri = kembali, **tahan = jeda**,
    `×` = tutup; auto-maju tiap ±6,5 detik.

## Teknis & jaminan

- **Tetap murni Kotlin**: tanpa C++/NDK, tanpa JavaScript, tanpa jaringan/cloud,
  tanpa library baru; semua grafik digambar dengan `Canvas` bawaan Android.
- Versi hanya di `app/build.gradle.kts` (`0.9.33` / versionCode 34) dan dibaca via
  `BuildConfig`; tidak ada kredensial/keystore yang disentuh.
- Guard repo tetap: 21 layar Music tidak berubah, batas lapisan UI (tanpa import
  repository/DAO/entity/DataStore langsung dari UI) dijaga — data baru lewat
  `data.StatsHistoryStore` / `util.UsageTracker` / `util.RecapManager`.
- Tes JVM: `WordCountEngineTest`, `LanguageEngineTest` (+5 kasus Two-Pass),
  `StatsReportTest`, `StoryAutosaveTest`, **+ `StatsHistoryStoreTest` (8 kasus)**,
  **+ `RecapManagerTest` (10 kasus penjadwalan)**.
