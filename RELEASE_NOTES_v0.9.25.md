# Novera 0.9.25 — Hapus catatan langsung dari daftar Catatan

**versionCode 26** · `com.novera.app` · minSdk 24 / targetSdk 34

Sejak versi ini, catatan bisa dihapus langsung dari **daftar Catatan** tanpa membuka
editornya. Hasilnya sama seperti v0.9.24: catatan pindah ke **Tempat Sampah** dan bisa
dipulihkan. Tema navy + emas dan Dynamic Bar tidak berubah.

## 1. Tombol hapus di kartu catatan

- Setiap kartu di layar **Catatan** mendapat tombol hapus (ikon tempat sampah) di sisi kanan.
- Tombol meminta konfirmasi lebih dulu: "Pindahkan ke Tempat Sampah?".
- Setelah dikonfirmasi, kartu langsung hilang dari daftar, muncul pesan
  "Catatan dipindahkan ke Tempat Sampah", dan catatan ada di Tempat Sampah.
- Ketukan pada kartu (bukan tombol) tetap membuka editor seperti biasa.
- Filter chip (Semua / Tersemat / label) ikut disegarkan setelah penghapusan, jadi daftar
  dan chip tidak menampilkan label yang sudah tidak dipakai.

## 2. Satu jalur hapus

- Layar Catatan memakai `NovelStore.deleteNote` yang sama dengan editor catatan:
  salinan lengkap (judul, isi, Series asal, status pin) ditulis ke tabel `trash_entry`
  lebih dulu, baru baris catatan dihapus.
- Catatan yang masih benar-benar kosong tetap dibuang langsung tanpa baris sampah.
- Daftar catatan di tab Series tidak menampilkan tombol hapus; di sana kartu tetap
  hanya membuka editor.

## 3. Perubahan berkas

| Berkas | Perubahan |
|---|---|
| `res/layout/item_note.xml` | Tombol `btnDelete` di kartu catatan |
| `ui/adapters/Adapters.kt` | `NoteAdapter` menerima `onDelete` opsional; tombol disembunyikan bila tidak ada |
| `ui/notes/NotesActivity.kt` | Konfirmasi hapus, pesan, lalu segarkan chip dan daftar |
| `src/test/.../ui/adapters/NoteAdapterTest.kt` | 2 tes baru: tombol tampil dan memanggil catatan yang benar; tombol tersembunyi bila tidak ada aksi hapus |

## 4. Tidak berubah

- Skema database tetap **v3**; tidak ada migrasi baru.
- Tema, Dynamic Bar, editor autosave, Tempat Sampah, Riwayat, Statistik & Kata,
  Manajemen Berkas, Music, dan cadangan ZIP tidak disentuh.
- Nomor versi tetap hanya di `app/build.gradle.kts` (dibaca lewat `BuildConfig`).

## 5. Hasil pemeriksaan

Build, tes JVM, lint, dan audit statis dijalankan di VM:

- `:app:assembleDebug` + `:app:testDebugUnitTest` + `:app:lintDebug`: BUILD SUCCESSFUL.
- 254 tes JVM di 38 berkas: 0 gagal, 0 error, 0 skip (2 tes baru di `NoteAdapterTest`).
- Lint: 0 error, 1204 warning (angka sama seperti v0.9.24).
- Audit statis, UI-contract (15/15), dan data-safety (9/9): LULUS.
Uji di perangkat fisik (Realme C21, Android 10) belum dijalankan — silakan coba:
buka **Catatan**, tekan ikon hapus pada satu kartu, setujui konfirmasi, lalu buka
**Tempat Sampah** dan tekan **Pulihkan**.
