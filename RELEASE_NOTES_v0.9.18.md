# Novera v0.9.18 — Sidebar ☰, Pengaturan di dasar, bottom bar lebih ringkas

Tahap 1 perombakan navigasi. Tema navy + emas dan Dynamic Bar tidak berubah.

## Yang berubah

### Sidebar (drawer) dari kiri
- Tombol **☰** ada di kiri atas header **Beranda**, **Library**, dan **Planning**.
- Drawer ditarik dari tepi kiri layar (gesture drag mengikuti jari), ditutup dengan
  geser ke kiri, ketukan scrim, atau tombol **kembali** — tombol kembali menutup
  sidebar lebih dulu sebelum keluar layar.
- Header sidebar: avatar, nama penulis, status **Lokal · tersimpan di perangkat**,
  dan ringkasan nyata (jumlah proyek + total kata dari `NovelStore`).
- Menu yang sudah berfungsi: Beranda, Library, Planning, Catatan Cepat, Cadangan,
  Impor/Ekspor, Privasi & Keamanan, Tentang Novera.
- Menu yang layarnya belum dibangun (Manajemen Berkas, Statistik & Kata, Riwayat,
  Tempat Sampah) tampil redup dengan label **Segera hadir** dan tidak bisa diklik,
  jadi tidak ada tombol yang membuka layar kosong.
- Ikon ☰ dan semua baris menu memakai efek tekan jelly yang sudah ada (reduced
  motion tetap dihormati).

### Pengaturan menempel di dasar sidebar
- Baris **Pengaturan** berada di luar area scroll, di bawah garis pemisah tipis,
  dengan ikon gear dan warna gold. Selalu terlihat walau daftar menu panjang.
- **Pengaturan dihapus dari Bottom Navigation Bar.** Bottom bar sekarang hanya
  Beranda, Library, Planning; indikator pil tetap meluncur seperti sebelumnya.
- Setelah membuka Pengaturan dari sidebar, ketukan pada tab bottom bar tetap
  membawa kembali ke tab itu (listener "item dipilih ulang" ditambahkan).

### FAB
- FAB `+` tetap muncul di Beranda, Library, dan Planning.
- FAB disembunyikan dengan scale + fade di **Pengaturan**, karena halaman itu tidak
  butuh aksi tambah. Halaman lain yang tidak butuh tambah (Statistik, Riwayat,
  Tempat Sampah) akan ikut aturan ini saat layarnya dibangun.

## Berkas
- Baru: `res/drawable/ic_menu.xml`, `ui/main/SidebarMenu.kt`.
- Diubah: `res/layout/activity_main.xml` (DrawerLayout + sidebar), `res/menu/menu_bottom_nav.xml`,
  `ui/main/MainActivity.kt`, `ui/main/HomeFragment.kt`, `ui/main/LibraryFragment.kt`,
  `ui/main/PlanningFragment.kt`, `res/layout/fragment_home.xml`,
  `res/layout/fragment_library.xml`, `res/layout/fragment_planning.xml`,
  `res/values/strings.xml`, `app/build.gradle.kts`.

## Verifikasi (VM)
- `:app:assembleDebug` — BUILD SUCCESSFUL.
- `:app:testDebugUnitTest` — 199 tes, 0 gagal.
- `:app:lintDebug` — 0 error.
- `tools/static_audit.py` — LULUS, 0 blocker (atribut `fitsSystemWindows` ditambahkan ke
  daftar atribut Android yang terverifikasi).
- `tools/check_ui_contract.py` — 15/15 lulus.

## Belum diuji
- Tampilan dan rasa sidebar di perangkat fisik belum dilihat. Yang perlu diperiksa:
  lebar drawer di layar kecil (296dp), posisi tombol ☰ di tiga header, dan apakah
  baris Pengaturan benar-benar menempel di dasar saat menu di-scroll.
