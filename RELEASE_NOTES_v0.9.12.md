# Novera v0.9.12 — Catatan Rilis

> **DICABUT / DIGANTIKAN:** tag v0.9.12 terbit otomatis dari commit parsial
> (engine motion sudah masuk; layout, jelly sheet, dan dokumen belum). Karena
> workflow rilis bersifat idempoten (release yang sudah ada tidak dibangun ulang),
> gelombang ini diselesaikan lewat **v0.9.13** — lihat `RELEASE_NOTES_v0.9.13.md`
> untuk daftar fitur lengkap. Berkas ini dipertahankan sebagai rekam jejak.

## Apa yang baru
Versi ini adalah gelombang **UI & Animasi Material 3 Expressive** — seluruh aplikasi
kini terasa "kenyal/jelly" dan halus, tanpa mengubah satu pun fitur lama.

- **Scroll elastis (jelly bounce) di semua daftar.** Semua layar yang bisa digulir —
  daftar Lagu, Album, Artis, Playlist, Antrean, Folder, pencarian, Repo Sumber, Hub
  Musik, hingga layar novel (Beranda/Library/Planning, catatan, pencarian) — kini
  memantul lembut ("low-bouncy") saat mencapai tepi. Di Android 12+ (API 31+)
  dipakai **stretch overscroll native** Material 3 (konten benar-benar melar seperti
  karet); di Android 7-11 dipakai bounce spring buatan sendiri yang tenang dan
  konsisten dengan identitas aplikasi. Hanya animasi transformasi GPU (translation) —
  daftar tetap mulus 60fps+, daftar tetap tervirtualisasi, sampul tetap lewat cache.

- **Tombol jelly dengan haptic + morph bentuk pil.** Semua tombol, kartu, baris
  daftar, chip, dan item bottom nav kini mengecil halus saat ditekan (skala ~0.92)
  lalu **melenting kembali dengan spring** saat dilepas (overshoot ~9% — kenyal
  tapi tidak lebay). Tombol/kartu berlatar membulat juga **morph sudutnya menuju
  bentuk pil** saat ditekan lalu kembali. Sentuhan pertama memberi **haptic ringan**.
  Transport Now Playing (Play/Pause, Next, Prev, Acak, Ulang, Favorit) dan kartu Hub
  ikut kenyal — pengaruhnya terasa di seluruh aplikasi lewat satu penginstal global
  (MotionFx), bukan tambal-sulam per layar.

- **Header menyusut saat menggulir (collapsing header).** Judul bar atas layar-layar
  daftar Music (Lagu, Album, Artis, Playlist, Folder, Antrean, Hub, Lirik, Repo
  Sumber, Net, dsb.) mengecil + memudar terkendali mengikuti offset scroll,
  subjudul jumlah item memudar penuh, dan bar mendapat **elevasi (bayangan)**
  begitu konten bergulir — pola "top app bar" Material 3.

- **Transisi antar layar fade-through + scale.** Semua perpindahan layar (buka maupun
  kembali) kini memakai kurva Material (decelerate masuk, accelerate keluar) dengan
  alpha + scale saja — 100% GPU-friendly. Diatur lewat tema
  (`windowAnimationStyle`), jadi seluruh 54 layar otomatis konsisten tanpa satu pun
  panggilan tambahan.

- **Mini player -> Now Playing: shared element + geser-atas.** Sampul mini player
  kini **"terbang" membesar** menjadi sampul besar Now Playing (shared element
  transition, `transitionName "np_cover"` di kedua sisi). Mini player juga bisa
  **digeser ke atas** untuk membuka Now Playing (ambang 60dp + haptic saat lewat);
  ketuk biasa tetap berfungsi. Menutup Now Playing dengan **tarik ke bawah** pada
  sampul: rubber band mengikuti jari, lepas di bawah ambang → **spring snap** kembali;
  lepas di atas ambang 150dp → tutup dengan transisi balik yang membawa sampul pulang
  ke mini player.

- **Pop kenyal pada bottom navigation.** Indikator pil M3 sudah meluncur antar tab
  secara bawaan; kini ditambah pop spring kecil pada item yang baru aktif + haptic,
  sehingga pindah Beranda/Library/Planning/Pengaturan terasa hidup.

- **Bottom sheet ikut kenyal.** Semua sheet (menu titik tiga 12 aksi, sheet unduhan
  dengan pilihan kualitas, sort/saring, timer tidur, menu FAB) menjalankan efek jelly
  pada isinya juga.

## Kejujuran teknis
- **Dynamic Bar TIDAK disentuh** — pil lirik global (MusicOverlay) tetap persis
  seperti sebelumnya; MotionFx secara eksplisit melewatinya.
- **Menghormati pengaturan aksesibilitas.** Bila skala durasi animasi sistem = 0
  ("kurangi gerakan"), seluruh efek (jelly, elastic, collapse) menjadi no-op dan UI
  berfungsi normal.
- Widget interaksi kompleks tidak diberi efek tekan (SeekBar, EditText, switch,
  checkbox) supaya drag/keyboard tidak terganggu.
- Seekbar wavy/squiggly (opsional di proposal) **belum** di gelombang ini —
  dicatat sebagai lanjutan berikutnya.
- Performa: hanya properti transformasi GPU (scale/alpha/translation/corner radius);
  tanpa layout pass; animasi spring dihitung dari kurva osilator teredam murni yang
  diuji unit test (lihat `MotionCurvesTest`).

## Teknis singkat
- `util/MotionCurves.kt` — matematika spring murni (damped oscillator) + konstanta
  durasi/damping; teruji JVM.
- `util/Jelly.kt` — efek tekan (scale + corner morph + haptic), bounce tab, springBack.
- `util/ElasticScroll.kt` — overscroll elastis RecyclerView/NestedScrollView
  (stretch native API 31+, bounce spring di bawahnya).
- `util/CollapseHeader.kt` — penyusutan judul bar mengikuti offset scroll.
- `util/MotionFx.kt` — penginstal global via ActivityLifecycleCallbacks (pola sama
  dengan MusicOverlay); idempoten lewat tag `res/values/ids.xml`.
- `res/anim/novera_*.xml` + `styles.xml` — transisi tema seluruh aplikasi.
- `MotionCurvesTest` — 6 tes baru (total **185 tes JVM**).
- `versionCode 13`, `versionName 0.9.12`.
