# Novera — Novel Writing Studio

> *Build worlds. Write stories.* · Android native (Kotlin + XML) · `com.novera.app` · minSdk 24 / targetSdk 34

**Versi saat ini: `0.9.40` (`versionCode 41`)** — nilai ini dibaca dari `versionName` di
[`app/build.gradle.kts`](app/build.gradle.kts). Layar **Tentang Novera** menampilkan
`"Versi ${BuildConfig.VERSION_NAME}"`, jadi nomor versi tidak pernah di-hardcode lagi.

**v0.9.40 = Restore cadangan ZIP yang benar-benar andal + struktur `Novera_Backup/` + Firebase di CI.**
Dua bug fatal dari pengujian nyata ditutup sampai ke akar: (1) **setelah restore "berhasil" Beranda tetap
kosong** sampai aplikasi dibuka ulang — kini `NovelStore.load()` + `StoreBus.bump()` dijalankan di blok
`finally` apa pun hasilnya, jadi Beranda/Library/Manajemen Berkas/Statistik langsung terisi dan dialog
ringkasan menampilkan jumlah nyata (*"Berhasil memulihkan 2 Series, 4 Bab, 2 Karakter, 1 Catatan, 5 Gambar"*);
(2) **semua sampul/foto karakter hilang setelah restore** — akarnya penamaan folder Series saat menulis
ZIP memakai urutan judul (A–Z) sedangkan saat membaca memakai urutan array manifest, sehingga
`Sampul.jpg` tidak pernah cocok; kini manifest schema 2 mencantumkan **jalur relatif eksplisit** untuk
setiap gambar/berkas, pembaca ZIP toleran awalan `Novera_Backup/`/kapitasi/nama lama, ditambah fallback
pemindaian folder dan verifikasi `exists() && length() > 0`. Struktur ZIP diperbarui ke standar
**`Novera_Backup/`** (README_BACKUP.txt, CHECKSUMS.sha256 terverifikasi saat restore, `INFO_SERIES/`,
`PLOT_DAN_STRUKTUR/`, `CATATAN_PENULIS/`, folder per-Volume/Season/Arc lengkap, `TEMPLATE_NOVERA/`,
`PENGATURAN_NOVERA/`, `MEDIA_BERSAMA/`), nama berkas memakai **zona waktu perangkat** (bukan UTC,
sehingga "10:21" tidak lagi tampil "17:21"), dialog cadangan berbahasa Indonesia, tab **Naskah** kini
kontras (emas hangat di atas pil navy), kartu status & daftar naskah ikut menyegar setelah restore/backup,
dan jarak kartu Library diperlonggar. CI/Release kini mendukung **`GOOGLE_SERVICES_JSON_BASE64`**
(templat siap tempel: `release-workflow.yml.txt` dan `ci-workflow.yml.txt`). Memuat seluruh fitur
v0.9.39 berikut:

**v0.9.39 = Sistem notifikasi hybrid tersatukan (WorkManager + AlarmManager + FCM Topics).**
Semua notifikasi kini mengalir ke satu pintu — `util/NotificationDispatcher` — dengan satu
gudang dedupe (`util/NotificationDedupeStore`): tidak ada notifikasi ganda lintas jalur.
AlarmManager (`setAndAllowWhileIdle`, **tanpa izin exact alarm**) menjaga momen yang
waktunya pasti — Tahun Baru 1 Januari 00:00 (menembus Jam Tenang), Ramadan 07:00 & 17:30
("selamat menjalani puasa" / "selamat berbuka"), Idul Fitri & Idul Adha 07:00 — tanggalnya
dihitung Hijriah **Umm al-Qura** real-time, dan seluruh jadwal disusun ulang otomatis saat
perangkat boot, aplikasi diperbarui, zona waktu berubah, atau jam diatur ulang
(`AlarmReceiver` berantai + `BootAndUpdateReceiver`). WorkManager (`GreetingWorker` ±6 jam)
tetap mengirim sapaan kerinduan 3/7/14/30 hari, tips menulis harian, dan kini juga
**cek update GitHub Releases** (hanya versi lebih baru, ringkasan APA YANG BARU maksimal
120 karakter, satu versi = satu notifikasi). **FCM Topics** (`novera_all` /
`novera_updates` / `novera_greetings`) opsional untuk pengumuman online: parser tahan
payload rusak, update lama diabaikan (`silent_if_same_version`), pesan `urgent` boleh
menembus Jam Tenang — dan tanpa `google-services.json` semuanya no-op yang aman.
Prioritas sopan saat tabrakan: **Idul Fitri > Idul Adha > Ramadan > Hari Besar > Update >
Kerinduan > Tips**; Jam Tenang 22:00–06:00; maksimal satu sapaan otomatis per sesi 6 jam.
Layar Notifikasi jadi pusat kendali nyata: status izin Android 13+, 4 saklar kategori
(sinkron topic FCM), Jam Tenang + pemilih jam, tombol **Uji Notifikasi Lokal** yang
benar-benar menyalakan notifikasi, info Ketahanan Baterai (MIUI/HyperOS/ColorOS/OneUI),
dan status Firebase jujur. Memuat seluruh fitur v0.9.38 berikut:

**v0.9.38 = Sapaan otomatis yang tahu hari spesial + merindukanmu saat lama tidak dibuka.** `GreetingWorker` (WorkManager, tiap ±6 jam) jalan walau Novera tidak dibuka: tanggal Hijriah dihitung REAL-TIME dari **Umm al-Qura** bawaan Android (`HijrahChronology`; ICU fallback API 24–25), lalu mengirim notifikasi ber-ikon khas per perayaan — Tahun Baru (popper pesta), Natal (pohon), Ramadan (sabit: "selamat menjalani puasa" pagi, "selamat berbuka" sore), **Idul Fitri & Idul Adha** (masjid: "mohon maaf lahir dan batin dari Tim Novera dan Gorizont"), Tahun Baru Hijriah, Maulid, Isra Mi'raj, Kemerdekaan, Kartini, Pahlawan, Malam Tahun Baru, Tahun Baru Imlek — masing-masing SEKALI per tahun dengan variasi teks. Bila pengguna tidak membuka aplikasi 3/7/14/30 hari, Novera mengirim sapaan kerinduan (sekali per bucket). Sambutan pertama kini 3 langkah ramah. Memuat seluruh fitur v0.9.37 berikut:

**v0.9.37 = Unggah gambar nyata (sampul Series/Volume, foto karakter, ikut cadangan) + notifikasi sistem
berlogo Novera + pembersihan tombol palsu.** Pemilih foto sistem (`util/CoverImages.kt`) menyimpan
JPEG terkompresi ke `filesDir/covers/`, pratinjau langsung berubah, `coverPath`/`portraitPath`
tersimpan di Room dan ikut ke ZIP backup/restore. `util/NoveraNotifications.kt` membuat kanal
**Info Novera** & **Cadangan** dengan ikon monogram N + logo besar: sambutan sekali per instalasi,
laporan auto-backup, update tersedia, info akun; layar Notifikasi jadi pengaturan nyata (status izin,
3 saklar kategori, aktivitas nyata). Notifikasi pemutar memakai ikon **Novera Music**. "Mode Uji
Tampilan", "Arsipkan", dan "Sembunyikan Season" (toast palsu) dihapus; "Edit profil" benar-benar
menyimpan nama. **Entri dunia/timeline belum punya kolom gambar** (perlu migrasi skema — v0.9.38).
Memuat seluruh fitur v0.9.36 dan v0.9.35 berikut (layar detail reaktif; cadangan ZIP lossless &
Manajemen Berkas baru + 2 bug data besar beres):

**v0.9.36 = Perbaikan crash Manajemen Berkas + layar Series/Volume/Season/Arc kini reaktif**
(`observeNovelData` di `util/ReactiveUi.kt`: Volume/Season/Arc/Bab baru langsung tampil
tanpa keluar-masuk layar; pengaman tutup-rapi bila data dihapus dari layar lain). Rilis ini
memuat seluruh fitur **v0.9.35** berikut (cadangan ZIP lossless & Manajemen Berkas baru + 2 bug data besar beres):

- **Sistem cadangan ZIP penuh (SAF, atomic, lossless)** — `BackupRunner` + `NoveraBackup`
  + `BackupPrefs` + `BackupWorker`/`BackupScheduler` (WorkManager). ZIP
  `NoveraBackup_YYYYMMDD_HHmmss_auto/manual.zip` ditulis ATOMIK (staging di
  `cacheDir` → verifikasi → stream ke folder SAF pilihan pengguna) berisi
  `Novera_Backup/novera_manifest.json` + hierarki `Series_01_…/Vol_01_…/Season_01_…/Arc_01_…/01_Bab.txt`
  + `Sampul.jpg` (gambar sampul nyata) + `INFO_SERIES/` + `INFO_KARAKTER/` + `WORLDBUILDING/` +
  `TIMELINE/timeline.json` + `CATATAN_PENULIS/` + `Catatan_Cepat/` + `README_BACKUP.txt` +
  `CHECKSUMS.sha256` — rapi dibaca di ZArchiver/PC dan 100% bisa dipulihkan (manifest schema 2
  dengan jalur relatif eksplisit + fallback impor arsip lama). ZIP tetap aman walau data aplikasi
  dihapus/install ulang; memilih folder yang sama langsung menampilkan dialog **Cadangan ditemukan**
  (Pulihkan Cadangan Terbaru / Pilih File Backup… / Lewati) dengan progres nyata, dan
  Beranda/Library/Manajemen Berkas langsung terisi **tanpa restart** (v0.9.40).
- **Pengaturan cadangan NYATA** di Cadangan & Cloud + Manajemen Berkas: auto-backup
  ON/OFF, frekuensi 15 mnt/30 mnt/1 jam/6 jam/12 jam/Harian/Mingguan/Manual saja
  (WorkManager disusun ulang SEKETIKA tiap perubahan), retensi 5/10/20/30/Tanpa batas
  (hanya memangkas `*_auto.zip`; `*_manual.zip` tidak pernah dihapus otomatis — diuji
  di `NoveraBackupTest`), "hanya backup saat berubah" (signature data), dan backup cepat
  saat menulis 5/10/15 menit. Demo `BackupState` → status SharedPreferences (`BackupPrefs`).
- **Manajemen Berkas dirombak**: kartu status folder + izin (peringatan bila dicabut +
  tombol pilih ulang), backup terakhir/jadwal/jumlah-ZIP, tombol Backup Now / Pulihkan /
  Ganti folder, tab **Naskah** vs **Cadangan (ZIP)**, breadcrumb hidup, pencarian lintas
  semua jenis + ZIP, menu sortir (A–Z, Z–A, terbaru, terlama, terbesar), ikon berbeda per
  jenis (sampul nyata, Volume/Season/Arc/Bab `.txt`, ZIP dengan badge AUTO/MANUAL), serta
  menu aksi nyata: Buka / Ubah nama / Info / Ekspor ZIP / Ekspor TXT / Pindah Volume /
  Pindah ke Tempat Sampah / Pulihkan / Lihat Isi Arsip / Bagikan / Hapus.
- **BUG "item baru lambat/hilang" TUNTAS** — akarnya ada dua: (1) `NovelStore` tanpa
  reaktivitas dan layar menggambar sekali di `onViewCreated`; (2) **dual-ID**: cache domain
  memakai ID sendiri sementara Room membuat UUID lain, sehingga item baru bisa "tidak
  ada" sampai muat ulang. Kini SATU ID dipakai sejak awal (upsert eksplisit ber-ID lewat
  `NovelRepository.upsert*`), setiap mutasi menyemburkan `StoreBus.bump()`, dan Beranda /
  Library / Planning / Manajemen Berkas mengoleksi bus itu — item baru tampil < 1 frame.
  Genre/tag/status/sinopsis kini ikut tersimpan (dulu sebagian hilang saat muat ulang).
- **BUG "teks bab hilang setelah keluar editor" TUNTAS** — akarnya: simpanan autosave
  mencari baris Room lewat struktur Volume dan MEMBUANG SENYAP bila bab baru belum masuk
  Room (persist masih berjalan), plus versi GAGAL dianggap "written". Kini
  `NovelStore.saveContent` mencari baris per-ID dengan retry 4 detik dan mengembalikan
  sukses/gagal; `StoryAutosave` hanya menandai versi yang benar-benar masuk disk sebagai
  written + retry otomatis (diuji: `StoryAutosaveTest`, `NoveraBackupTest`, `StoreBusTest`).
- **Editor: tombol ✓ + dialog kembali** — tombol ✓ kiri atas: simpan andal + keluar TANPA
  dialog apa pun. Tombol kembali / gestur back (OnBackPressedCallback prediktif): bila ada
  perubahan muncul dialog "Simpan perubahan sebelum keluar?" dengan **Simpan & Keluar /
  Buang Perubahan / Batal** yang semuanya berfungsi; tanpa perubahan keluar mulus tanpa
  alarm palsu. Penjaga `isInitializing` mencegah TextWatcher menimpa bab dengan string
  kosong saat inisialisasi.

**v0.9.34 = Statistik rapi & 4 bug besar beres**: donut chart `DISTRIBUSI`/`BAHASA`
kini **bulat sempurna** (radius dihitung ketat: setengah tebal stroke + ruang pop
irisan terpilih + padding aman — fungsi geometri murni `outerRadius` diuji di JVM),
`RecapActivity` tidak lagi force close (ringkasan recap dihitung di
`Dispatchers.Default` + keadaan memuat + fallback kosong yang aman + lifecycle
guard), banner `Recap 2026-mu sudah siap` tidak lagi muncul prematur (tahunan hanya
siap sejak 1 Januari tahun berikutnya; bulanan & mingguan setelah periodenya benar-
benar berakhir — diuji deterministik di `RecapManagerTest`), dan pilihan
**Jadwal Recap Otomatis tidak lagi reset ke Tahunan** (akarnya: `RecapManager.bind`
tidak pernah dipanggil sehingga simpan preferensi diam-diam gagal — kini diikat di
`NoveraApp` + dialog selalu membaca ulang storage + `FreqCodec` tahan nilai rusak).
Layar Statistik dirapikan: header ringkas dengan delta hari ini, grid ringkasan 2×2
(Series/Bab/Waktu Menulis/Rata-rata) langsung di bawah grafik, grafik garis dengan
label sumbu Y (`20rb`) & X (`Sen, Sel, Rab…`), dan balok batang raksasa saat data
1–2 item kini dibatasi `maxBarWidth` 36dp tetap di tengah slot. Lihat
RELEASE_NOTES_v0.9.34.md.

**v0.9.33 = Statistik & Recap besar**: sistem Statistik dirombak total menjadi dasbor
analitik beranimasi (Dark Navy + Warm Gold) dan kini ada **Recap Otomatis ala Wrapped**.
Semua angka dari data NYATA di perangkat — tanpa demo, tanpa angka fiktif:

- **Satu sumber kebenaran hitungan kata** — `NovelStore.countWords` (dulu `split(spasi)`)
  kini memakai `WordCountEngine` per code point Unicode: angka di database, Editor
  (`tvWordCount`), dan Statistik 100% konsisten, termasuk teks CJK, emoji, angka, dan
  tanda baca. Delta harian dicatat otomatis setiap autosave.
- **Deteksi bahasa Two-Pass** — `LanguageEngine` kini punya *Document Prior*: profil
  bahasa Latin dominan dokumen dihitung dulu, lalu potongan pendek/ambigu mengwarisi
  konteks dokumen, nama tokoh (Title Case di tengah kalimat) diabaikan, kata irisan
  Indonesia/Melayu diberi bobot rendah setara, dan bahasa sekunder baru muncul bila
  punya >= 2 kata unik + margin skor. Novel Indonesia+Rusia tidak lagi memunculkan
  palsu `Turki (1 kata)`, `Spanyol`, `Italia`, `Filipino`, atau pecahan `Melayu` —
  dan "Tidak diketahui" menyusut drastis (ketuk kartunya untuk contoh potongan).
  Mode **Fokus Bahasa Naskah** (prior constraint nyata) bisa diatur dari tab Bahasa.
- **Grafik beranimasi murni Kotlin Canvas** — `LineChartView` (garis bezier + gradasi
  emas + path progress + geser hari sebelumnya + tooltip delta), `BarChartView`
  (staggered grow, rounded top, tap buka bab), `DonutChartView` (sweep berurutan,
  tap irisan, pusat total/persen) — filter 7/14/30 hari/Bulan Ini/Semua.
- **Riwayat harian & jam menulis nyata** — `StatsHistoryStore` (snapshot delta 4 mode
  per hari, id bab/series, rekor bab terpanjang, seed dari tanggal ubah bab) dan
  `UsageTracker` (durasi aktif via lifecycle + layar mati, per hari/bulan/tahun dan
  per Series saat di Editor).
- **Recap Otomatis ala Wrapped** — `RecapManager` + `RecapActivity` 6 slide story:
  pembuka berpartikel emas, waktu bersama (count-up jam menulis), total kata + hari
  terproduktif, Series andalan (reveal), bahasa & gaya (mini donut + Dialog/Narasi/
  Monolog), kartu poster + **Bagikan Gambar** (PNG → Share Sheet asli). Jadwal
  Mingguan/Bulanan/Tahunan/Nonaktif di menu ⚙️; banner Recap **hanya muncul bila
  recap periode baru sudah jadi & ada data nyata** — tanpa tombol kosong, dan arsip
  hanya berisi periode yang benar-benar berisi data. Lihat RELEASE_NOTES_v0.9.33.md.

**v0.9.32 = Telusuri baru: teleskop, riwayat fokus, skeleton penuh**: pil "Semua sumber"
diganti **ikon teleskop + chevron** di dalam pil pencarian (target 44dp, jelly press +
haptic) yang membuka dropdown Dark Navy + Warm Gold dengan animasi fade + scale dan
centang emas di sumber terpilih; placeholder dinamis per sumber ("Cari di Apple…").
Riwayat pencarian pindah ke **panel fokus**: ketuk pil saat query kosong -> panel
dengan ikon jam, hapus per item, tombol Bersihkan (maks 8, persisten) — chip statis
"Bersihkan | riwayat" dihapus. Header besar "Telusuri" tanpa subtitle panjang, avatar
Hot Artists dibesarkan jadi 108dp dengan nama di bawah, seksi baru **Playlist Pilihan**
(kartu 156dp, kurasi resmi Deezer via API publik tanpa key), dan loading kini **100%
skeleton shimmer Dark Navy** — semua spinner/overlay "Memuat…" di Telusuri dihapus,
pil pencarian + chip filter tetap terlihat saat memuat, crossfade 180ms ke hasil.
Lihat RELEASE_NOTES_v0.9.32.md.

**v0.9.31 = YouTube Music berfungsi + lagu internet selalu versi terbaik**: ekstensi
**YouTube Music** kini benar-benar berfungsi di Repo Sumber (streaming lagu PENUH dari
katalog YouTube Music via jaringan Piped publik — streaming saja, tanpa unduhan, tanpa
API key). Semua jalur pemutaran internet (auto-next, previous, loncat antrean) kini
melewati persiapan terpusat: preview 30 detik otomatis di-upgrade ke versi penuh dan
URL stream Audius/YouTube Music selalu segar — lagu internet di antrean tidak pernah
"mati" lagi. Unduhan Radio Browser & YouTube Music dimatikan secara jujur (streaming
saja). Halaman Hot Songs tidak lagi terpotong di skala font besar, dan sisa tulisan
Demo/Prototype/Simulasi dibersihkan dari seluruh UI (sisa terakhir: login, backup,
consent, ToS, FAQ, Timeline, Privacy, Profil). Lihat RELEASE_NOTES_v0.9.31.md.

**v0.9.30 = Telusuri & Koleksi**: toast aksi nyata (tanpa "Demo"), Hot Artists di atas
Hot Songs dengan baris tidak terpotong, satu loading penuh layar, scroll Koleksi tidak
melompat saat lagu berjalan, lirik internet lebih cepat, dan label Demo/Simulasi/
Prototype dihapus dari UI. Lihat RELEASE_NOTES_v0.9.30.md.

**v0.9.29 = Perbaikan QA Novera Music M3**: satu mini-player bersama (marquee mulus,
ketuk membuka Now Playing), ikon globe & layar "Musik Internet" lama dihapus (Telusuri
jadi satu-satunya), kebocoran format string diperbaiki, ranking hasil pencarian, avatar
artis, latar lirik, dan deduplikasi Beranda. Lihat RELEASE_NOTES_v0.9.29.md.

**v0.9.28 = Rombakan Music ke Material 3 Expressive (Kotlin + XML)**: shell 5 tab
`MusicHomeActivity` (Beranda/Koleksi/Repo/Telusuri/Setelan) dengan pil indikator gold
yang meluncur elastis + fragment keep-alive; mini-player mengambang yang membuka
Sedang Memutar via shared-element; Beranda editorial (sapaan waktu, Lanjutkan
mendengarkan, pintasan 2x2, chart "Sedang ramai" + skeleton shimmer); Koleksi
terpadu 6 kategori; Telusuri dengan pemilih sumber di dalam pil dan pengganti
spinner ∞ (shimmer + tombol Coba lagi); Repo dengan badge versi & status
Terinstal/Pasang/Segera; Setelan lengkap & persisten (termasuk AMOLED Hitam Murni);
mode Lirik sinkron ber-highlight gold di Now Playing. Identitas Dark Navy + Warm
Gold dan semua fitur lama dipertahankan. Lihat RELEASE_NOTES_v0.9.28.md.

**v0.9.27 = Ekstensi musik baru di Repo Sumber (12 → 15, berfungsi 4 → 7)**:
**Wikimedia Commons** (unduh lagu penuh legal — OGG/FLAC/WAV domain publik & CC, format
disimpan apa adanya, artis & lisensi ditampilkan), **MusicBrainz** (metadata rekaman global
— judul/artis/album rapi, versi penuh otomatis dicocokkan via Audius), **Radio Browser**
(ribuan stasiun radio dunia, siaran langsung bertanda "Live", unduh dimatikan untuk radio),
dan **Internet Archive kini bisa dicari** langsung dari Musik Internet. Sheet "Download Dari"
kini membuka chip sumber sesuai asal lagu. Semua tanpa API key, HTTPS saja. Dynamic Bar,
M3 Expressive, dan semua fitur lama tidak diubah. Lihat RELEASE_NOTES_v0.9.27.md.
(Fitur v0.9.26: `RELEASE_NOTES_v0.9.26.md`.)

Angka aktual: **211 berkas Kotlin, 54 berkas tes (388 tes JVM), 117 layout,
187 drawable, 61 activity (21 layar Music), 1 MediaSessionService,
1 NoveraFirebaseMessagingService (FCM, opsional), 1 update download
service, 1 FileProvider.**
Build, tes JVM, lint, dan 5 audit statis terverifikasi di VM. Uji perangkat belum dijalankan —
lihat [`docs/KNOWN_LIMITATIONS.md`](docs/KNOWN_LIMITATIONS.md).

Dokumentasi: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md),
[`docs/TEST_PLAN.md`](docs/TEST_PLAN.md), [`docs/PRIVACY_BACKUP.md`](docs/PRIVACY_BACKUP.md),
[`docs/MUSIC_RELIABILITY.md`](docs/MUSIC_RELIABILITY.md), [`ENGINEERING_HANDOFF.md`](ENGINEERING_HANDOFF.md).

## Fitur yang sudah berjalan

| Area | Keadaan nyata |
|---|---|
| Novel: Volume / Season / Arc / Bab | Tersimpan di **Room** (`NovelStore`, SATU ID domain=Room sejak v0.9.35); layar reaktif — item baru & hasil restore langsung tampil |
| Editor | Autosave serial + debounce + anti-timpa versi + retry otomatis; tombol ✓ simpan-keluar + dialog "Simpan perubahan sebelum keluar?" 3 pilihan (v0.9.35) |
| Statistik & Kata v0.9.20 | 3 sub-tab (Tren / Distribusi / Bahasa) + pemilih 4 mode hitung; `WordCountEngine` & `LanguageEngine` offline berjalan di `Dispatchers.Default` |
| Notifikasi hybrid v0.9.39 | Tiga jalur (WorkManager ±6 jam, AlarmManager, FCM Topics opsional) → satu `NotificationDispatcher` + dedupe terpusat (`NotificationDedupeStore`); Tahun Baru 00:00, Ramadan 07:00/17:30, Idul Fitri & Idul Adha 07:00 lewat `setAndAllowWhileIdle` **tanpa izin exact**, rantai otomatis + susun ulang saat boot/update/zona waktu/jam diubah; prioritas Idul Fitri > Idul Adha > Ramadan > Hari Besar > Update > Kerinduan; Jam Tenang 22:00–06:00 (Tahun Baru & FCM `urgent` dikecualikan); layar Notifikasi: izin Android 13+, 4 saklar kategori (sinkron topic FCM), jam tenang, tombol uji nyata, info baterai OEM |
| Cadangan ZIP v0.9.40 | ZIP atomik `NoveraBackup_*_auto/manual.zip` ke folder SAF dengan standar `Novera_Backup/` (manifest schema 2 berisi jalur relatif, naskah .txt, gambar, `README_BACKUP.txt`, `CHECKSUMS.sha256`); auto-backup WorkManager 15 mnt…Mingguan; retensi hanya `*_auto.zip`; dialog "Cadangan ditemukan" + restore dengan progres nyata, verifikasi checksum, dan **reload store di `finally`** sehingga layar langsung terisi tanpa restart |
| Manajemen Berkas v0.9.40 | Tab Naskah (pohon berikon + breadcrumb + pencarian + sortir 5 mode) & tab Cadangan (ZIP AUTO/MANUAL: Pulihkan/Lihat Isi Arsip/Bagikan/Hapus); kartu status folder + izin + cadangan terbaru; tab aktif kontras emas; kartu & daftar menyegar setelah restore/backup; Ekspor ZIP/TXT per item; Pindah ke Tempat Sampah |
| Riwayat v0.9.23 | 60 perubahan terakhir dari Room (bab, catatan, Series), dikelompokkan Hari ini / Kemarin / Minggu ini / Lebih lama; ketuk untuk membuka item |
| Tempat Sampah v0.9.24 | Hapus Bab atau Catatan = pindah ke tabel Room `trash_entry`; Bab pulih ke Volume asal, Catatan pulih dengan isi dan pin; hapus permanen dengan konfirmasi |
| Pengaturan v0.9.22 | Tab **Opsi** (mode hitung kata awal tersimpan, saklar Kurangi gerakan, pintasan berkas, grup preferensi) + tab **FAQs** (14 tanya jawab, 5 kategori, pencarian langsung); baris Backup & Cloud menampilkan status cadangan nyata |
| Catatan (Notes) | Tersimpan di Room, pencarian, pin, editor dengan simpan otomatis; hapus dari daftar (v0.9.25) atau dari editor = pindah ke Tempat Sampah |
| Music: pemutaran | **AndroidX Media3** `NoveraMediaService` + ExoPlayer; kontrol dari notifikasi, lock screen, dan headset |
| Music: antrean | Tambah, putar berikutnya, hapus, kosongkan, pindah; playlist sesi ikut berubah **tanpa memutus lagu yang berjalan** |
| Music: preferensi | Shuffle, repeat, dan pengaturan efek persisten lewat DataStore |
| Music: playlist / favorit / riwayat | Tersimpan di Room |
| Music: internet | Streaming HTTPS, cache artwork berbasis byte, parser lirik M4A |
| Music: Now Playing v0.9.11 | Cover BESAR selebar layar, transport pil kapsul, chip kualitas/sumber, bar volume (bisa disembunyikan), menu titik tiga 12 aksi dalam 3 grup kartu — Dynamic Bar tetap ada |
| Music: Repo Sumber v0.9.11 | Layar katalog ekstensi (chip Semua/Metadata/Unduhan, status Terinstal/Pasang/Segera); sumber dilepas → hilang nyata dari pencarian & sheet unduhan |
| Music: ekstensi baru v0.9.27 | Repo Sumber kini 15 ekstensi — 7 berfungsi: + **Wikimedia Commons** (unduh lagu penuh legal OGG/FLAC/WAV), **MusicBrainz** (metadata global → versi penuh via Audius), **Radio Browser** (siaran radio dunia, tombol Live), dan **Internet Archive kini bisa dicari**; migrasi terinstal otomatis untuk pengguna lama |
| Music: unduh v0.9.11 | Sheet "Download Dari" beranimasi dari bawah: chip sumber (Audius/Internet Archive/Commons) + Pilih Kualitas (MP3 320 / FLAC Hi-Res / FLAC Lossless / MP3 VBR / Berkas asli) — masuk Music/Novera otomatis |
| UI & Animasi M3 Expressive v0.9.14 | Scroll elastis semua daftar (stretch native API 31+ / bounce spring di bawahnya), tombol jelly (scale 0.92 + spring balik + haptic + morph pil), collapsing header, transisi fade-through tema, mini player → Now Playing shared element + geser-atas, tarik-ke-bawah tutup + spring snap, jelly di semua bottom sheet, tarik-tepi memanjang + pantulan jelly v0.9.14 — Dynamic Bar & semua fitur lama utuh; reduced motion dihormati |
| Perpustakaan perangkat | Pemindaian MediaStore + rekonsiliasi indeks |
| Ikon resmi & splash | Adaptive icon + animasi splash 4 fase (2.500 ms) + video sinematik `novera_splash.mp4` |
| Pembaruan otomatis (v0.9.10) | Deteksi versi terbaru dari GitHub Releases saat aplikasi dibuka; dialog "Update Tersedia" (Saat ini → Baru) + ringkasan **APA YANG BARU** dari catatan rilis (bisa digulir, v0.9.16) → tombol **Unduh** → progres bergelombang + loader ∞ + MB/persen → langsung pasang APK; sejak v0.9.39 worker juga mengirim **notifikasi update** (sekali per versi, tombol "Lihat Update" membuka dialog langsung) |
| Infinity Loader | Lemniskat Gerono global + pull-to-refresh `InfinityRefreshLayout` yang sadar nested scroll |
| Keamanan | `allowBackup=false`, aturan ekstraksi data, HTTPS saja, validasi extras Intent, batas ukuran respons |
| Login, Google Drive, import/export berkas | **Simulasi** (tombol menampilkan dialog) — belum tersambung ke layanan nyata |

## Status ringkas

| Area | Status |
|---|---|
| Resource linking, compile Kotlin, APK debug | Lolos di CI (build asli, bukan hanya heuristik) |
| Crash awal (`SeriesAdapter`), NPE Library, `ivPin` | Diperbaiki; perlu uji ulang di perangkat |
| Lint | 0 error, 1360 warning (triase di handoff) |
| Unit test JVM | 388 tes, 0 gagal (termasuk 9 tes spring v0.9.14, 6 tes gelombang v0.9.15, 5 tes sleep timer v0.9.17, 24 tes hitung kata & bahasa v0.9.19, 9 tes laporan statistik v0.9.20, 6 tes format ZIP v0.9.21, 5 tes FAQ v0.9.22, 8 tes Riwayat v0.9.23, 1 tes Tempat Sampah catatan v0.9.24, 2 tes tombol hapus di daftar Catatan v0.9.25, 12 tes ekstensi musik v0.9.27, 4 tes ranking pencarian v0.9.29, +18 tes v0.9.33: Two-Pass bahasa, snapshot harian, jadwal recap, +21 tes v0.9.34: kelayakan periode Recap & geometri donut, +13 tes v0.9.35: round-trip cadangan ZIP, retensi tanpa menyentuh manual, bus reaktif, anti-timpa & retry autosave, +22 tes v0.9.38: sapaan hari spesial Masehi & Hijriah Umm al-Qura, kerinduan, +24 tes v0.9.39: dedupe terpusat lintas jalur, AlarmPlanner Tahun Baru/Ramadan/Idul + jam tenang deterministik, filter update semver, parser payload FCM tahan rusak, +6 tes v0.9.40: jalur relatif manifest, restore saat urutan Series berbeda, toleransi awalan/kapitasi, fallback pemindaian gambar, checksum SHA-256, ringkasan RestoreResult) |
| Notifikasi hybrid v0.9.39 | Aktif: WorkManager + AlarmManager berantai (susun ulang otomatis saat boot/update/zona waktu/jam diubah); FCM Topics opsional — no-op aman tanpa `google-services.json`; layar Notifikasi = pusat kendali nyata |
| Audit statis `tools/` | LULUS (static 0 blocker, member 0, unresolved 0, room 9/9, UI 15/15) |
| Pembaruan dalam aplikasi | Aktif (v0.9.10): cek otomatis di `MainActivity`; dialog menampilkan catatan rilis dari body GitHub Release; unduhan ke `filesDir/updates` + pasang via FileProvider; rilis otomatis `release.yml` |
| APK menimpa versi lama | Keystore debug tetap; **uninstall sekali** saat pemasangan pertama |
| Pelapor crash debug | Dialog "Salin" saat aplikasi dibuka setelah crash (khusus build debug) |
| Gradle Wrapper resmi | Dibuat sekali lewat workflow `generate-gradle-wrapper.yml`; JAR belum ada di repo |

## Cara build

### 1) GitHub Actions — jalur utama
1. Push isi repo ini ke GitHub. **Root repository = folder ini** (`settings.gradle.kts`, `app/`, `.github/` di root).
2. Sekali saja: tab **Actions → "Generate Gradle Wrapper (sekali saja)" → Run workflow**.
   Ini membuat dan meng-commit `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar` (Gradle 8.7 resmi).
3. Jalankan **"Android CI — Build APK"** (otomatis saat push ke `main`/`master`, atau manual lewat *Run workflow*).
4. Ambil APK: halaman run → **Artifacts → `novera-debug-apk`**.
   Jika merah: artifact **`novera-reports`** berisi `build.log`, `lint.log`, dan laporan HTML.

### 2) Rilis otomatis (v0.9.9 ke atas)
Saat versi baru masuk `main`, workflow **"Release — Build APK & publish GitHub Release"** (`release.yml`)
membaca `versionName`, membangun APK release (ditandatangani keystore debug tetap), dan membuat
GitHub Release **final** dengan aset `Novera-v<versi>.apk` bila tag tersebut belum ada —
idempoten. Aset inilah yang diunduh fitur pembaruan otomatis di dalam aplikasi.

### 3) Firebase opsional (untuk pemilik repo & fork)
Novera berjalan penuh **tanpa Firebase**: `google-services.json` tidak pernah di-commit
(dijaga `.gitignore`) dan plugin `com.google.gms.google-services` hanya aktif bila berkasnya
ada (kondisional di `app/build.gradle.kts`). Untuk mengaktifkan notifikasi online
(FCM Topics `novera_all`, `novera_updates`, `novera_greetings`):

1. Buat proyek di [Firebase Console](https://console.firebase.google.com) → tambahkan aplikasi
   Android dengan package **`com.novera.app`**.
2. Unduh `google-services.json`, lalu encode: `base64 -w0 google-services.json`.
3. GitHub → **Settings → Secrets and variables → Actions → New repository secret** →
   nama `GOOGLE_SERVICES_JSON_BASE64`, isi hasil encode.
4. Tempel isi **`release-workflow.yml.txt`** ke `.github/workflows/release.yml` dan
   **`ci-workflow.yml.txt`** ke `.github/workflows/android-ci.yml` (keduanya di root repo,
   siap salin-tempel). Token App GitHub integrasi **tidak punya izin Workflows**, jadi
   langkah ini ditempel manual sekali oleh akun dengan akses workflows — pola yang sama
   dipakai `release.yml` sejak v0.9.9. Untuk build lokal cukup taruh `google-services.json`
   di `app/`.

Langkah kuncinya di kedua workflow (setelah *Checkout*):

```yaml
      - name: Firebase opsional (google-services.json dari secret)
        env:
          GOOGLE_SERVICES_JSON_B64: ${{ secrets.GOOGLE_SERVICES_JSON_BASE64 }}
        shell: bash
        run: |
          if [ -n "$GOOGLE_SERVICES_JSON_B64" ]; then
            echo "$GOOGLE_SERVICES_JSON_B64" | base64 -d > app/google-services.json
            echo "google-services.json ditulis dari secret — build terhubung ke Firebase."
          else
            echo "Secret GOOGLE_SERVICES_JSON_BASE64 tidak diatur — build TANPA Firebase (plugin google-services dilewati)."
          fi
```

5. Aktifkan **Cloud Messaging** di Console lalu kirim pesan tes ke topic `novera_all`.
   Payload data opsional: `notif_id`, `category` (greetings/updates/reminders/announcements),
   `title`, `body`, `icon_key`, `version_tag`, `deep_link`, `silent_if_same_version`,
   `urgent`. Tanpa secret, CI & Release tetap hijau tanpa Firebase.

### 4) Android Studio
`File → Open` → pilih folder ini → tunggu sync (AGP 8.5.2, Gradle 8.7, JDK 17) → Run pada perangkat/emulator Android 7.0+.

### 5) Termux (catatan jujur)
Termux cocok untuk edit, `git`, dan pemeriksaan statis. **Build APK lokal di Termux tidak dijamin**
(binary `aapt2` x86_64 dari Maven tidak berjalan di ARM). Gunakan GitHub Actions untuk build.

### Pemeriksaan statis (preflight)
```bash
python3 tools/static_audit.py .      # resource, atribut/enum/induk style ala AAPT2, import, id, tipe view, argumen
python3 tools/member_scan.py .       # anggota yang tidak ada pada model data
python3 tools/unresolved_scan.py .   # parameter konstruktor yang dipakai di metode, variabel tak dideklarasikan
python3 tools/check_room_safety.py . # BLOCKING: no destructive migration, exportSchema, allowBackup=false
python3 tools/check_ui_contract.py . # BLOCKING: FAB inline R6, 21 layar Music, batas wiring UI M1
```
Heuristik tanpa compiler; dijalankan otomatis (informatif) di awal CI. **Bukan pengganti build Gradle.**

## Struktur repository (aktual)

```
.
├── .github/workflows/
│   ├── android-ci.yml                 # build + unit test + lint + unggah APK/log
│   ├── android-instrumented-tests.yml # manual: tes UI Espresso di emulator (API 33)
│   ├── release.yml                    # rilis otomatis Novera-v<versi>.apk saat push main
│   └── generate-gradle-wrapper.yml    # sekali jalan: buat & commit Gradle Wrapper resmi
├── app/
│   ├── build.gradle.kts  proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml    # 61 <activity>, allowBackup=false, cleartext ditolak
│       │   ├── java/com/novera/app/   # 211 file Kotlin
│       │   │   ├── NoveraApp.kt       # tema DayNight, container DI lazy, MusicOverlay, MotionFx, BackupPrefs + jadwal auto-backup
│       │   │   ├── data/              # model, mock, db/ (Room v3: + kolom catatan di trash_entry), prefs/ (DataStore), repository/, di/, StatsHistoryStore
│       │   │   ├── media/             # NoveraMediaService (Media3 MediaSessionService)
│       │   │   ├── push/              # NoveraFirebaseMessagingService + TopicSubscriber (FCM Topics, opsional & aman tanpa Firebase)
│       │   │   ├── util/              # Ext, States, WordCountEngine, LanguageEngine (Two-Pass), StatsReport, RecapManager, UsageTracker, StoreBus (reaktivitas), NoveraBackup + BackupRunner + BackupPrefs + BackupWorker + BackupScheduler (cadangan ZIP schema 2), NotificationDispatcher + NotificationDedupeStore + AlarmPlanner + AlarmScheduler + AlarmReceiver + BootAndUpdateReceiver + UpdateNotificationFilter + FcmPayload (notifikasi hybrid v0.9.39), GreetingWorker/GreetingRunner/GreetingEngine/GreetingPrefs/HijriDates (sapaan v0.9.38), Music*, Motion* (MotionCurves/Jelly/ElasticScroll/CollapseHeader/MotionFx), QueueDiff, IntentExtras, Dialogs, AppUpdate, NoveraFileProvider
│       │   │   └── ui/                # adapters, auth, characters, discover, editor, files, history, main,
│       │   │                          # notes, series, settings, stats (+4 chart & Recap), timeline, tools, trash, world, music
│       │   └── res/                   # 117 layout, 187 drawable, anim, menu, mipmap, color, values, xml
│       ├── test/                      # 54 berkas tes JVM (388 tes; Room/DataStore via Robolectric)
│       └── androidTest/               # LibraryFlowTest (Espresso, manual)
├── docs/                              # handoff PDF, master prompt, SCREEN_MAP, DATA_MODEL, TEST_PLAN
├── gradle/wrapper/gradle-wrapper.properties           # Gradle 8.7 (JAR dibuat workflow)
├── tools/                             # static_audit, member_scan, unresolved_scan, check_room_safety, check_ui_contract
├── release-workflow.yml.txt           # templat release.yml v0.9.40 (langkah Firebase dari secret)
├── ci-workflow.yml.txt                # templat android-ci.yml v0.9.40 (langkah Firebase dari secret)
├── build.gradle.kts  settings.gradle.kts  gradle.properties
└── ENGINEERING_HANDOFF.md  README.md  .gitignore
```

Komponen: **61 Activity** terdaftar di Manifest + **9 Fragment** Music M3 (Beranda, Koleksi, Repo, Telusuri, Setelan) + **4 Fragment** novel (Home, Library, Planning, Settings)
+ 1 base class abstrak (`SimpleSettingsActivity`, induk 6 layar pengaturan)
+ **1 NoveraFirebaseMessagingService** (FCM Topics v0.9.39).

## Dokumen acuan
- Desain/produk: [`docs/Novera_Design_Handoff.pdf`](docs/Novera_Design_Handoff.pdf) (spesifikasi layar A–AC, design system, user flow).
- Engineering: [`docs/Novera_Claude_Engineering_Master_Prompt.txt`](docs/Novera_Claude_Engineering_Master_Prompt.txt) (aturan, milestone 0–9, kriteria penerimaan).

## Konvensi yang berlaku
1. **Naskah pengguna adalah prioritas.** Tidak boleh ada penimpaan diam-diam, hapus berantai, atau migrasi destruktif.
2. **Status simpan jujur, 4 keadaan:** tersimpan lokal · menunggu sinkronisasi · tersinkron ke cloud · gagal/offline.
3. Warna/spasi hanya dari tokens (`values/colors.xml`, `values-night/colors.xml`, `dimens.xml`); jangan hard-code hex baru.
4. String UI baru wajib di `strings.xml`.
5. Hapus Arc/Season **tidak** menghapus Bab. Hapus karakter dari roster Volume **tidak** menghapus profil global.
6. Tindakan destruktif selalu lewat `Dialogs.confirm` dengan penjelasan dampak.
7. Jangan menyimpan kredensial/keystore di repo (lihat `.gitignore`); `google-services.json` juga tidak pernah di-commit.
8. Nomor versi hanya di `app/build.gradle.kts`; UI membacanya lewat `BuildConfig`.
