# Novera v0.9.16 — Catatan Rilis

Fokus rilis ini: gelombang yang sama dipakai di slider Pengaturan Editor, progres
unduhan bergelombang + loader ∞, perbaikan sleep timer yang tidak menghentikan
notifikasi, dan dialog pembaruan dengan catatan rilis yang bisa digulir.
Tema gelap navy + emas tidak berubah, Dynamic Bar tidak disentuh, semua fitur lama
tetap ada.

## 1. Pengaturan Editor: slider bergelombang
- Slider **Ukuran Font** dan **Line Spacing** kini memakai `WavySeekBar` yang sama
  dengan Now Playing dan bar volume.
- Gelombang berjalan selagi jari menggeser slider, lalu diam saat dilepas.
- Menghormati **reduced motion**: gelombang tampil tetapi tidak bergerak.
- Hanya properti gambar (Canvas + fase animator); tidak ada layout shift.

## 2. Unduhan: progres bergelombang + loader ∞
- **Dialog pembaruan**: bar progres biasa diganti bar bergelombang, dan simbol ∞
  berputar di sebelah kiri teks "Mendownload…".
- **Unduh Album** (sheet album internet): teks progres kini punya loader ∞ di kiri
  dan bar bergelombang di bawahnya, mengikuti jumlah lagu yang selesai.
- Gelombang/∞ berhenti otomatis saat unduhan selesai, gagal, atau dibatalkan —
  tidak ada animasi yang tertinggal.
- Loader ∞ kini juga diam saat **reduced motion** aktif.

## 3. Sleep timer terhubung ke notifikasi
- `MusicPlayer.stop()` sekarang menjeda **semua** engine: MediaPlayer cadangan dan
  MediaSession (notifikasi/lock screen). Sebelumnya hanya engine cadangan yang
  dijeda, sehingga saat sleep timer selesai mini player berhenti tetapi notifikasi
  masih memutar lagu.
- Efeknya: sleep timer selesai → musik benar-benar berhenti dan notifikasi ikut
  menunjukkan status jeda.

## 4. Dialog pembaruan: catatan rilis bisa digulir
- Kotak "Apa yang baru" tidak lagi memotong teks panjang (dulu dibatasi 7 baris).
- Catatan rilis sekarang berada di dalam area gulir dengan tinggi maksimum ±190dp,
  jadi tombol aksi tetap terlihat di layar kecil.
- Tombol dialog memakai efek jelly yang sama dengan komponen lain.

## Perbaikan kualitas
- `WavyBarDrawable` diekstrak dari `WavySeekBar` supaya seekbar dan bar progres
  baca-saja (`WavyProgressBar`) menggambar gelombang dengan kode yang sama.

## Pasang
1. Pembaruan dalam aplikasi: buka **Tentang Novera → Periksa pembaruan**, atau
   unduh APK dari release ini (menimpa instalasi v0.9.15 tanpa uninstall).
2. APK manual: `Novera-v0.9.16.apk` dari aset release ini.
- `versionCode 17`, `versionName 0.9.16`.

Catatan jujur: rasa gelombang, animasi gulir catatan rilis, dan perbaikan sleep
timer BELUM diuji di perangkat fisik; verifikasi di VM hanya build, tes JVM, dan lint.
