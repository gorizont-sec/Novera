# Rilis v0.9.29 — Perbaikan QA Novera Music M3

Rilis ini memperbaiki bug interaksi, duplikasi layar/komponen, kebocoran format
string, dan glitch animasi yang ditemukan saat menguji v0.9.28 di perangkat.
Desain Dark Navy + Warm Gold dan semua fitur lama tidak diubah.

## Perbaikan

- **Mini-player (satu komponen untuk seluruh aplikasi).** `M3MiniPlayer` sekarang
  dipakai di shell Music **dan** Beranda/Editor Novel. Mini-player lama
  (`view_music_mini_player.xml`) dihapus.
  - Marquee judul tidak lagi bergetar/terpotong: teks, artis, dan sampul hanya
    diikat saat lagu berganti (`boundId`). Tick 250 ms hanya memperbarui progress
    dan ikon play/pause, jadi offset marquee tidak di-reset.
  - TAP di area sampul/judul/artis kini benar-benar membuka Sedang Memutar.
    Sebelumnya `ACTION_UP` tanpa geser hanya melakukan spring-back.
  - Tarik ke atas tetap berjalan; gesture horizontal tipis tidak dianggap drag.
  - Tombol Play/Pause dan Next punya handler sendiri, tidak bentrok dengan tap.
- **Satu layar pencarian internet.** Ikon globe di header Beranda/Editor dihapus.
  `MusicNetActivity` lama beserta 5 layout eksklusifnya dihapus; tab **Telusuri**
  di Novera Music menjadi satu-satunya layar pencarian internet. Pintasan musik
  di Beranda langsung membuka `MusicHomeActivity`.
- **Kebocoran format string.** `"%1$d lagu"` pada dialog Statistik diganti baris
  "Total durasi" yang terisi. Toast pemutaran dari Telusuri/Beranda kini mengirim
  judul lagu ke `%1$s` dan memakai toast biasa (bukan label "Demo").
- **Telusuri.** Pencarian aktif memakai skeleton shimmer berbentuk baris lagu
  (bukan spinner ∞ di layar kosong). Hasil diurutkan dengan `MusicSearchRank`:
  kecocokan judul/artis dan sumber musik nyata di atas rekaman kata kamus
  (`LL-Q…`, `En-us-…`) serta podcast panjang. Hot Artists dan tab Artis memakai
  album art sebagai avatar bila tersedia; bila tidak, inisial di avatar gradient.
- **Now Playing.** Mode Lirik memakai artwork lagu yang sama sebagai latar
  (blur nyata di Android 12+, tint + scrim Dark Navy di versi lama). Durasi
  preview Apple/Deezer ditulis jelas: "Preview 30 dtk dari 1:15".
- **Beranda Music.** Seksi Putar cepat / Baru ditambahkan / Untukmu tidak lagi
  menampilkan lagu yang sama berulang saat perpustakaan kecil; seksi kosong
  disembunyikan dan ada fallback deterministik.
- **Versi** di Setelan tetap dibaca dari `BuildConfig.VERSION_NAME` (tidak
  di-hardcode). Versi kini `0.9.29` (`versionCode 30`).

## Catatan pengujian

Build, unit test JVM (termasuk `MusicSearchRankTest`), lint, dan audit repo
dijalankan di CI/lokal. Pengujian gesture di perangkat fisik tetap perlu
dilakukan pengguna (lihat daftar uji di laporan QA).
