# RELEASE NOTES — v0.9.38 (versionCode 39)

**Tema rilis:** notifikasi yang lebih hidup — sapaan otomatis untuk hari spesial (Masehi & Hijriah)
dengan ikon khas per perayaan, sapaan kerinduan bila pengguna lama tidak membuka aplikasi, dan
sambutan pertama yang lebih hangat. Semua muncul **walau Novera tidak sedang dibuka**.

## 1. Hari spesial — terdeteksi otomatis, sekali per tahun

- **Mesin aturan** `GreetingEngine` (murni JVM, diuji): Tahun Baru, Natal, Kemerdekaan RI, Kartini,
  Hari Pahlawan, Malam Tahun Baru, Tahun Baru Imlek (kalender Cina bawaan), dan hari Hijriah:
  **Idul Fitri** (1–2 Syawal), **Idul Adha**, **Ramadan**, Tahun Baru Hijriah, Maulid Nabi, Isra Mi'raj.
- **Tanggal Hijriah REAL-TIME** dari **Umm al-Qura** bawaan Android (`java.time.chrono.HijrahChronology`,
  API 26+; fallback ICU `IslamicCalendar` di API 24–25). Tidak ada tabel hard-code — bila ada
  pergeseran penetapan 1 hari, aplikasi mengikuti kalender perangkat saat itu.
- **Ramadan harian**: 1 Ramadan "Marhaban ya Ramadan"; pagi "Selamat menjalani puasa"; sore
  (17–20) "Selamat berbuka puasa" — satu sapaan per jenis per hari.
- **Idul Fitri**: "Selamat Hari Raya Idul Fitri 1448 H — mohon maaf lahir dan batin dari kami di
  Tim Novera dan Gorizont, pemilik Novera." Teks bervariasi tiap tahun (2 variasi, deterministik).
- **Prioritas** bila perayaan bertumpuk: Idul Fitri > Idul Adha > Ramadan > Tahun Baru Hijriah >
  Maulid > Isra Mi'raj > Tahun Baru > Natal > Kemerdekaan > Imlek > hari nasional.
- **Ikon khas per perayaan** (bukan hanya logo N): ikon status bar monokrom (popper pesta, pohon Natal,
  bulan sabit, masjid, bendera, bintang, kilau, hati, buku) + ikon besar lingkaran berwarna.
- Tiap ucapan **hanya sekali per perayaan/tahun** (kunci dedupe tersimpan), dicatat ke Aktivitas
  layar Notifikasi, dan menghormati saklar "Info & tips" + izin sistem.

## 2. Jalan tanpa membuka aplikasi

- `GreetingWorker` + `GreetingScheduler`: WorkManager periodik **±6 jam** (tahan restart/force-stop
  sampai batas sistem). Dijadwalkan saat aplikasi dibuka pertama kali setelah pembaruan.
- Contoh: buka Novera sekali setelah memasang 0.9.38 → pada **1 Januari 2027** notifikasi
  "Selamat Tahun Baru 2027" dari Tim Novera & Gorizont muncul otomatis.

## 3. Sapaan kerinduan

- Waktu terakhir aplikasi dibuka dicatat di setiap activity start. Bila pengguna tidak membuka
  Novera **3 / 7 / 14 / 30 hari**, dikirim sapaan ramah (hati/buku) — masing-masing bucket sekali,
  jarak minimal 3 hari antar sapaan, dan tidak di hari spesial (tidak ada dua notifikasi sekaligus).

## 4. Sambutan pertama yang lebih baik

- Judul "Selamat datang di Novera, Penulis" + tiga langkah mulai (buat Series, tulis & ketuk ✓,
  aktifkan Auto-backup ZIP), ditutup semangat dari Tim Novera dan Gorizont. Sekali per instalasi.

## 5. Build & tes

- Tes baru: `GreetingEngineTest` (16 kasus: setiap perayaan, prioritas, variasi, kerinduan,
  sambutan) dan `HijriDatesAndRunnerTest` (6 kasus Robolectric: konversi Umm al-Qura nyata,
  dedupe, izin, kerinduan). Total **361 tes, 0 gagal**; `assembleRelease` berhasil.
- Versi: `versionCode 39`, `versionName "0.9.38"` — hanya di `app/build.gradle.kts`.

## Cara menguji di perangkat

1. **Uji cepat tanpa menunggu tanggal**: ubah tanggal sistem ke 1 Januari 2027 → buka Novera
   sekali (untuk menjadwalkan) → dalam ±6 jam (atau setelah reboot yang memicu WorkManager)
   muncul notifikasi Tahun Baru 2027 ber-ikon pesta. Ulangi dengan 25 Desember (Natal) dan
   17 Agustus (Kemerdekaan). Kembalikan tanggal sistem setelah uji.
2. **Ramadan/Idul Fitri**: atur tanggal sistem ke pertengahan Februari 2027 (Ramadan 1448) atau
   ±10 Maret 2027 (1 Syawal) → sapaan sesuai muncul. Hijriah dihitung Umm al-Qura dari perangkat.
3. **Sekali saja**: buka Novera beberapa kali di tanggal yang sama → sapaan tidak berulang.
4. **Kerinduan**: atur "terakhir dibuka" dengan maju tanggal sistem 4 hari tanpa membuka aplikasi →
   sapaan "Novera merindukanmu".
5. **Saklar**: Pengaturan → Notifikasi → matikan "Info & tips" → tidak ada sapaan baru.
