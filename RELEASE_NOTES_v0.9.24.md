# Novera 0.9.24 — Hapus catatan ke Tempat Sampah

**versionCode 25** · `com.novera.app` · minSdk 24 / targetSdk 34

Catatan kini punya tombol hapus di editornya, dan catatan yang dihapus ikut masuk
**Tempat Sampah** sehingga bisa dipulihkan seperti bab. Tidak ada data contoh.

## 1. Tombol hapus di editor catatan

- Editor catatan (`NoteEditActivity`) mendapat tombol **Hapus catatan** (ikon tempat sampah)
  di bar atas, di samping tombol pin dan hubungkan.
- Tombol meminta konfirmasi lebih dulu: "Pindahkan ke Tempat Sampah?".
- Setelah dikonfirmasi, catatan hilang dari daftar Catatan dan dari editor, lalu muncul
  pesan "Catatan dipindahkan ke Tempat Sampah".
- Catatan yang masih benar-benar kosong (judul dan isi kosong) dibuang langsung tanpa
  membuat baris sampah, supaya Tempat Sampah tidak penuh catatan kosong.
- Catatan yang diperbarui setelah pemulihan tetap menyimpan isinya: editor tidak lagi
  menyimpan ulang catatan yang sudah dihapus.

## 2. Catatan di Tempat Sampah

- Daftar Tempat Sampah sekarang berisi **Bab dan Catatan**. Baris catatan memakai ikon
  catatan dan keterangan "Catatan · potongan isi".
- **Pulihkan** membuat catatan baru dengan judul, isi, dan status pin yang sama.
  Bila Series asal catatan sudah dihapus, catatan dipulihkan tanpa Series — tidak ada
  pemulihan yang gagal karena relasi lama.
- **Hapus permanen** dan **Kosongkan** tetap meminta konfirmasi, dan sekarang menghapus
  kedua jenis item sekaligus.
- Batas jujur: Series, Volume, Season, Arc, karakter, dan entri worldbuilding masih
  dihapus langsung (cascade), belum masuk Tempat Sampah.

## 3. Perbaikan penting: ID catatan

- Sebelumnya baris catatan di Room dibuat dengan ID baru dari repository, berbeda dari ID
  yang dipakai layar. Akibatnya tombol hapus/ubah bisa mengenai baris yang salah.
  Sejak v0.9.24, `NovelStore.addNote` menulis baris Room dengan **ID yang sama** dengan
  objek yang tampil di layar.

## 4. Perubahan database (schema v3)

- Tabel `trash_entry` mendapat tiga kolom baru: `ownerId` (TEXT), `seriesId` (TEXT), dan
  `pinned` (INTEGER NOT NULL DEFAULT 0).
- Migrasi eksplisit `MIGRATION_2_3` di `data/db/Migrations.kt`; `version = 3`,
  `exportSchema = true`, dan **tidak ada** `fallbackToDestructiveMigration`.
- Baris Tempat Sampah lama (khusus Bab) tetap sah: kolom baru bernilai NULL/0.

## 5. Berkas yang berubah

| Berkas | Perubahan |
|---|---|
| `ui/notes/NoteEditActivity.kt` | Tombol hapus + konfirmasi + toast |
| `res/layout/activity_note_edit.xml` | `btnDelete` di bar atas |
| `data/NovelStore.kt` | `deleteNote` = pindah ke sampah; pemulihan catatan; ID catatan sama dengan Room |
| `data/db/entity/TrashEntryEntity.kt` | Kolom `ownerId`, `seriesId`, `pinned` |
| `data/db/Migrations.kt`, `NoveraDatabase.kt` | Schema v3 + migrasi 2→3 |
| `data/repository/NovelRepository.kt`, `RoomNovelRepository.kt` | `note(noteId)` untuk salinan sampah |
| `data/Models.kt` | `TrashItem.kind` |
| `ui/trash/TrashActivity.kt` | Ikon per jenis, pesan pulihkan per jenis |
| `res/values/strings.xml` | 5 string baru + teks Tempat Sampah diperbarui |
| `src/test/.../NoveraDatabaseTest.kt` | 1 tes: catatan di Tempat Sampah menyimpan isi, Series, dan pin |

## 6. Tidak berubah

- Tema navy + emas dan Dynamic Bar (pil lirik global) tidak disentuh.
- Semua fitur lama tetap ada: Riwayat, Statistik & Kata, Manajemen Berkas, Music 21 layar,
  editor autosave, cadangan ZIP.
- Nomor versi tetap hanya di `app/build.gradle.kts` (dibaca lewat `BuildConfig`).

## 7. Hasil pemeriksaan

Build, tes JVM, lint, dan audit statis dijalankan di VM; hasilnya ada di README.
Uji di perangkat fisik (Realme C21, Android 10) belum dijalankan — silakan coba:
buka satu catatan, tekan hapus, buka Tempat Sampah, lalu Pulihkan.
