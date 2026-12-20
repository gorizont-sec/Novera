# Novera v0.9.14 — Catatan Rilis

## Apa yang baru
Versi ini menyempurnakan gelombang animasi Material 3 Expressive dari v0.9.13.
Tidak ada fitur yang diubah atau dihapus — hanya rasa gerak yang dibuat lebih halus.

- **Tarik di tepi daftar kini benar-benar MEMANJANG.** Sebelumnya, di Android 7–11
  efeknya hanya lompatan kecil setelah daftar berhenti. Sekarang konten mengikuti
  jari selama ditarik: memanjang halus sampai **10%** dengan redaman rubber-band
  (tarikan sepanjang apa pun tidak pernah "lepas" dari layar) dan ikut bergeser
  sedikit mengikuti jari. Berlaku di semua daftar dan halaman gulir: Lagu, Album,
  Artis, Playlist, Antrean, Folder, pencarian, Repo Sumber, Hub Musik, layar novel,
  catatan, pengaturan, serta daftar mendatar (chip/baris Hub).

- **Lepas jari = pantulan jelly.** Regangan kembali ke posisi diam memakai spring
  dengan redaman `0.52` (~14,8% overshoot): konten **menyusut sesaat** di bawah
  ukuran aslinya lalu memantul dan mengendap tenang dalam ~520 ms. Terasa kenyal,
  bukan kaku, dan tidak berlebihan.

- **Tombol lebih "squashy".** Saat ditekan, tombol sedikit lebih pendek di sumbu Y
  (skala 0,985) sehingga terasa seperti jelly; saat dilepas pantulan diperkuat
  (redaman 0,55) dengan durasi sama.

- **Collapsing header lebih halus.** Penyusutan judul, pemudaran subjudul, dan
  bayangan bar kini memakai kurva smoothstep, jadi mulai dan berhenti tanpa
  hentakan. Judul juga bergeser 2dp ke kiri secara proporsional.

- **Bounce fling tidak dobel.** Bila pengguna baru saja menarik-lepas di tepi,
  bounce fling otomatis dilewati supaya tidak ada dua animasi yang bertabrakan.

## Yang TIDAK berubah
- **Dynamic Bar (pil lirik global) tetap utuh** — MotionFx tetap melewatinya.
- Android 12+ tetap memakai **stretch overscroll native** (efek buatan tidak
  dipasang di sana supaya regangan tidak berganda).
- **Reduced motion dihormati**: bila skala durasi animasi sistem = 0, seluruh efek
  tarik/pantulan menjadi no-op dan aplikasi berfungsi normal.
- SeekBar, EditText, switch/checkbox, dan BottomNavigationView tetap tidak diberi
  efek tekan; seluruh fitur lama (unduhan, Repo Sumber, Now Playing, dll.) utuh.

## Teknis singkat
- `util/MotionCurves.kt` — tambah `rubber()`, `stretchScale()`, `stretchShift()`,
  `smooth()`, konstanta `STRETCH_MAX`, `STRETCH_DAMP_DP`, `STRETCH_SHIFT_DP`,
  `DAMPING_JELLY`, `DUR_STRETCH_OUT`, `PRESS_SQUASH` (semua murni JVM, teruji).
- `util/ElasticScroll.kt` — `PullStretch` baru: pelacak sentuhan di tepi daftar
  (`OnTouchListener` yang tidak mengonsumsi sentuhan), pivot di tepi yang ditarik,
  `scaleY`/`scaleX` + `translationY`/`translationX` (GPU saja, tanpa layout pass),
  lalu spring jelly saat dilepas.
- `util/Jelly.kt` — squash tekan + spring lepas per-sumbu.
- `util/CollapseHeader.kt` — easing smoothstep + geser 2dp.
- `res/values/ids.xml` — tag `tag_fx_stretch`.
- `MotionCurvesTest` — 3 tes baru (total **188 tes JVM**): regangan monoton & jenuh,
  tarik pendek sudah terasa, pelepasan jelly melewati target lalu tepat 1.
- Dua tes kurva yang sudah merah sejak v0.9.13 diperbaiki: `overshoot()` kini
  mengembalikan puncak relatif target (1,0947 = 9,47% di atas 1) dan batas uji untuk
  redaman 0,4 disesuaikan (puncak sahnya ~1,25). Seluruh 188 tes JVM kini hijau.
- `versionCode 15`, `versionName 0.9.14` — menimpa v0.9.13 tanpa uninstall.

## Catatan instalasi
1. Buka Novera v0.9.13 → dialog "Update Tersedia" → Unduh → Pasang.
2. APK manual: `Novera-v0.9.14.apk` dari aset release ini.
3. Uji di perangkat fisik untuk gelombang ini **belum** dijalankan; hasil build dan
   tes JVM hijau di CI, tetapi rasa tarik/pantulan perlu dirasakan langsung di HP.
