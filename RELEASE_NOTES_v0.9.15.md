# Novera v0.9.15 — Catatan Rilis

Fokus rilis ini: indikator progres bergelombang, perbaikan flicker & layout dari
rekaman layar, dan transisi tab yang lebih halus. Tema gelap navy + emas tidak
berubah, Dynamic Bar tidak disentuh, semua fitur lama tetap ada.

## 1. Seekbar bergelombang (Now Playing + bar volume)
- Seekbar Now Playing dan bar volume memakai `WavySeekBar`: bagian progres digambar
  sebagai gelombang emas tipis, lengkap dengan glow halus.
- Gelombang hanya bergerak saat lagu diputar; saat jeda gelombang diam di posisi
  progres terakhir (hemat baterai).
- Amplitudo gelombang diredam di kedua ujung garis (tidak "menjulur" keluar track).
- Menghormati **reduced motion**: bila animasi sistem dimatikan, gelombang tampil
  tetapi tidak bergerak. Thumb, level, dan perilaku seek tidak berubah.

## 2. Library: tanpa flicker & pull-to-refresh yang rapi
- Pindah tab tidak lagi me-reset state loading. Tab utama kini **keep-alive**
  (show/hide), jadi kartu proyek langsung tampil tanpa flash "Memuat data…".
- Pull-to-refresh **tidak menghapus kartu** yang sudah ada. Indikator ∞ berputar di
  **area header** dengan ruang khusus, sehingga tidak menimpa border kartu.
- Saat selesai, konten kembali ke tempatnya dengan spring jelly (bukan potong).

## 3. FAB & padding bawah
- Tombol FAB "+" **disembunyikan di tab Pengaturan** dengan animasi scale + fade
  (tidak menimpa baris Privasi, Tentang, atau Keluar akun). Muncul kembali dengan
  animasi yang sama di tab lain.
- Padding bawah konten Library disamakan (88dp) di atas mini-player + bottom nav.

## 4. Transisi tab & bottom navigation
- Perpindahan Beranda / Library / Planning / Pengaturan memakai transisi ringan
  berbasis GPU (alpha + geser 2%), tanpa full re-mount — tetap mulus di 60–120fps.
- Indikator pil bottom nav tetap meluncur antar item (Material 3) dan item aktif
  mendapat pop kenyal.
- Sisa ripple/highlight dibersihkan setelah jari dilepas atau navigasi berpindah.

## 5. Glitch layout Library & Detail Series
- Kartu series: tombol ⋮ pindah ke baris judul; judul dibatasi 2 baris dengan
  ellipsis + jarak kanan, jadi tidak bertabrakan atau terpotong.
- Detail Series: label tab (OVERVIEW … NOTES) auto-scroll ke tengah secara halus
  saat dipilih; konten tab masuk dengan fade + geser kecil.
- Tab CHARACTERS: tombol "+ Tambah Karakter" tidak lagi duplikat (satu aksi utama).
- Tab NOTES: daftar catatan kini bisa digulir, dan catatan tanpa judul/isi tetap
  menampilkan teks pengganti — tidak lagi hanya tanggal.

## Perbaikan kualitas
- `WavyProgress` (matematika gelombang) dan `WavySeekBar` baru; 6 tes JVM baru.
- Efek elastic overscroll stretch & tombol jelly tetap konsisten di semua tab.

## Pasang
1. Pembaruan dalam aplikasi: buka **Tentang Novera → Periksa pembaruan**, atau
   unduh APK dari release ini (menimpa instalasi v0.9.14 tanpa uninstall).
2. APK manual: `Novera-v0.9.15.apk` dari aset release ini.
- `versionCode 16`, `versionName 0.9.15`.

Catatan jujur: rasa gelombang dan mulusnya transisi BELUM diuji di perangkat fisik;
verifikasi di VM hanya build, tes JVM, dan lint.
