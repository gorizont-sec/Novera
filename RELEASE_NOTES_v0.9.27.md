# Novera v0.9.27 — Catatan rilis

Rilis ini fokus ke **Music**: Repo Sumber kini punya **15 ekstensi** dan **7 yang
benar-benar berfungsi** (sebelumnya 4). Semua sumber baru tanpa API key, HTTPS
saja, dan hanya lagu yang legal. Dynamic Bar, M3 Expressive, dan semua fitur lama
tidak disentuh.

## 1. Ekstensi baru: Wikimedia Commons (unduh lagu penuh)

- Audio **domain publik & Creative Commons** dari commons.wikimedia.org — lagu
  penuh yang legal diunduh, langsung dari arsip Wikimedia.
- Format disimpan **apa adanya** (OGG/FLAC/WAV/MP3 — "Berkas asli" di sheet
  unduhan), tanpa diubah-ubah. MIDI & berkas non-audio disaring.
- Baris hasil menampilkan **artis & lisensi** (mis. "CC BY-SA 3.0") supaya jelas
  asal-usulnya. Berkas di atas 150 MB (rekaman panjang) tidak masuk daftar.
- Bisa diputar, dimasukkan antrean, dan diunduh ke Music/Novera seperti biasa.

## 2. Ekstensi baru: MusicBrainz (metadata global)

- Metadata rekaman resmi dari musicbrainz.org (tanpa key): judul rapi, artis,
  album, tahun — katalog musik terbuka terbesar.
- Rekaman yang punya pasangan di Audius otomatis bisa **diputar versi penuh**
  (pencocokan judul + durasi ketat; yang tidak ketemu pasangan tidak ditampilkan
  — tidak ada baris mati).

## 3. Ekstensi baru: Radio Browser (siaran langsung)

- Ribuan stasiun radio dunia dari directory radio-browser.info — urut berdasarkan
  jumlah vote, hanya stasiun yang aktif dan **HTTPS**.
- Baris stasiun bertanda **"Live"** (bukan durasi); memutar langsung tanpa jeda.
  Sesuai sifat siaran langsung, tombol unduh dimatikan untuk radio.

## 4. Internet Archive kini bisa DICARI

- Sebelumnya Internet Archive hanya muncul di sheet "Download Dari". Kini hasil
  pencariannya juga tampil di Musik Internet (lagu penuh, MP3 dipilih dulu karena
  paling kompatibel).

## 5. Detail kecil yang ikut membaik

- Sheet "Download Dari" kini **membuka chip sumber sesuai asal lagu** — menekan
  unduh di baris Commons langsung memilih Commons, tidak Audius.
- Pemilih sumber pencarian (chip "Semua sumber") kini memuat 7 sumber.
- Ekstensi baru otomatis **terinstal sekali** untuk pengguna lama; setelah itu
  pasang/lepas di Repo Sumber dihormati penuh.
- Teks catatan layar Repo Sumber diperbarui.

## Catatan teknis

- Berkas baru: `util/MusicCommons.kt` (pencarian + unduhan Commons),
  `util/MusicRadio.kt` (pencarian stasiun radio).
- `MusicNet.search` kini menjalankan 7 provider paralel (timeout gabungan 12 dtk);
  sumber baru hanya di mode Lagu (Apple/Deezer tetap satu-satunya sumber album).
- Uji baru: `MusicCommonsTest` & `MusicRadioTest` (fungsi murni JVM);
  `MusicRepoTest` diperbarui (15 entri, 7 sumber nyata).
- Kepatuhan tetap: tanpa API key, HTTPS saja (`httpsConnection` menolak http),
  hanya audio berlisensi terbuka/domain publik yang bisa diunduh.
- Openverse sempat diuji namun dibatalkan: batas anonim hanya 10 pencarian/hari —
  terlalu sempit untuk penggunaan nyata.

## Uji

- `assembleDebug`, `testDebugUnitTest`, dan `lintDebug` lulus di mesin build.
- Belum diuji di perangkat fisik: memutar radio HTTPS, hasil Commons di jaringan
  lambat, dan alur unduhan "Berkas asli" perlu dicoba di HP.
