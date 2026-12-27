# Novera v0.9.34 — Statistik Rapi, Donut Bulat Sempurna, Recap Anti-Crash

Rilis ini memperbaiki **empat bug utama** fitur Statistik & Recap Otomatis
(v0.9.33), merapikan tata letak Statistik agar grafik langsung terlihat tanpa
scroll jauh, dan menambah tes deterministik untuk aturan Recap & geometri donut.
Akurasi deteksi bahasa Two-Pass (`Indonesia + Rusia` tanpa false positive)
**tidak disentuh** — tetap seperti v0.9.33.

## Empat Bug Utama (root cause + perbaikan)

### 1. Donut chart terpotong datar di empat sisi (DISTRIBUSI & BAHASA)
- **Root cause**: inset gambar lama (`dp(8)`) lebih kecil dari
  `setengah tebal stroke + ruang pop irisan terpilih`, sehingga busur keluar
  batas Canvas dan tampak "dipotong" di atas/bawah/kiri/kanan.
- **Perbaikan** (`DonutChartView`): radius luar kini dihitung oleh fungsi
  geometri **murni** `outerRadius(shortest, safePaddingPx, expandExtraPx)`
  dengan syarat `r + ring/2 + pop ≤ shortest/2 − safePad − expandExtra`.
  Hasilnya donut **utuh 100% bulat** di semua ukuran layar — saat tenang
  maupun saat irisan "pop" — tanpa `clipChildren`. Fungsi murni diuji di
  `DonutChartViewTest` (6 kasus, termasuk pop-out dan view ekstrem kecil).

### 2. RecapActivity force close / layar gelap lalu FC
- **Root cause**: `RecapManager.build()` (analisis bahasa Two-Pass atas
  SELURUH naskah periode — berat) dipanggil langsung di **main thread**
  `onCreate` → UI beku (gelap kosong) → ANR/force close. Ditambah cast tag
  lambda slide waktu yang salah tipe sehingga count-up tak pernah jalan.
- **Perbaikan** (`RecapActivity`): ringkasan dihitung di `Dispatchers.Default`
  lewat `lifecycleScope`, ada **keadaan memuat** beranimasi, **fallback kosong
  yang ramah** bila periode tak berisi data, guard `isDestroyed/isFinishing`,
  count-up slide waktu diperbaiki, dan semua animator dibatalkan di
  `onDestroy`. Manifest sudah mendaftarkan activity (diverifikasi).

### 3. Banner "Recap 2026-mu sudah siap" muncul prematur (27 Des 2026)
- **Root cause**: aturan "pra-tayang akhir tahun" di `yearlyPeriods` v0.9.33
  menghadirkan recap tahun berjalan padahal tahun belum selesai.
- **Perbaikan** (`RecapManager.Schedule`): **Tahunan** siap hanya sejak
  1 Januari Y+1; **Bulanan** hanya setelah bulannya berakhir (1 bulan
  berikutnya); **Mingguan** hanya setelah Senin pagi. Tahun/bulan/minggu
  berjalan tidak pernah masuk banner maupun arsip. Diuji deterministik di
  `RecapManagerTest` (jam disuntik: belum siap 27 Des 2026 → siap 1 Jan 2027;
  batas tepat 31 Des 23:59:59.999 vs 1 Jan 00:00).

### 4. Pilihan "Jadwal Recap Otomatis" selalu reset ke Tahunan
- **Root cause**: `RecapManager.bind()` **tidak pernah dipanggil** di
  `NoveraApp` — `saveFrequency()` jadi no-op diam-diam, jadi pilihan
  Mingguan/Bulanan tidak pernah tersimpan dan selalu kembali ke default
  Tahunan saat dialog dibuka lagi.
- **Perbaikan**: `RecapManager.bind(this)` di `NoveraApp.onCreate` (+ bind
  idempoten di `StatsActivity`/`RecapActivity`), dialog `setSingleChoiceItems`
  **selalu membaca ulang storage**, banner & arsip langsung menyegarkan setelah
  ganti jadwal, dan persistensi dilindungi `FreqCodec` (murni, tahan nilai
  rusak/null → default YEARLY, diuji di `RecapManagerTest`).

## Statistik lebih rapi & ringkas

- **Header ringkas**: angka besar count-up + satuan mode + **delta hari ini**
  (`+N kata hari ini`, data snapshot nyata) + picker mode satu baris — kartu
  atas jauh lebih pendek sehingga grafik langsung terlihat.
- **Grid ringkasan 2×2** di tab TREN: `Jumlah Series` | `Jumlah Bab` /
  `Waktu Menulis` | `Rata-rata / Bab` (semua dari data nyata).
- **Grafik garis**: label sumbu Y rapi (`20rb`, `10rb`, `0`) + label hari
  Indonesia di sumbu X (`Sen, Sel, Rab…` untuk rentang 7/14 hari, `MM/DD`
  untuk rentang panjang); geser horizontal ke hari sebelumnya tetap ada.
- **Grafik batang**: balok raksasa saat data 1–2 item diperbaiki — lebar
  dibatasi `maxBarWidth` 36dp dan tetap di tengah slotnya; staggered grow
  & tooltip tetap.
- Donut `DISTRIBUSI` & `BAHASA` + legenda/kartu bahasa tetap lengkap dengan
  konteks Dialog/Narasi/Monolog/Judul.

## Tes & infra

- Tes baru: `RecapManagerTest` (15 kasus aturan periode + codec jadwal) dan
  `DonutChartViewTest` (6 kasus geometri) — murni JVM, jam & input disuntik.
- `tools/static_audit.py`: allowlist atribut diperluas `fromXDelta`/`toXDelta`
  (anim geser story Recap, R.attr API 1).
- Versi: `versionCode 35`, `versionName "0.9.34"` (hanya di
  `app/build.gradle.kts`, dibaca `BuildConfig` — tanpa kredensial/keystore).

## Cara menguji di perangkat

1. **Donut**: Statistik → DISTRIBUSI & BAHASA → donut bulat penuh di semua
   ukuran; tap irisan → "pop" tanpa terpotong.
2. **Recap aman**: buka recap dari banner/arsip → layar memuat halus → 6 slide
   → tahan = jeda, tap kanan/kiri = navigasi → Bagikan Gambar (PNG ke Share
   Sheet) → Selesai.
3. **Banner tidak prematur**: 27 Des 2026 tanpa jadwal mingguan → tidak ada
   banner Recap 2026; pilih Mingguan → banner minggu lalu muncul bila ada data.
4. **Jadwal persisten**: Pengaturan Statistik → Recap Otomatis → Mingguan →
   tutup → buka lagi → tetap Mingguan (dan banner langsung mengecek mingguan).
5. **Grafik**: TREN → label `20rb` & `Sen/Sel/Rab`, geser hari sebelumnya,
   tap titik (delta ±), toggle Per hari/Per bab — balok tak lagi raksasa.
