# Novera 0.9.23 — Riwayat & Tempat Sampah

**versionCode 24** · `com.novera.app` · minSdk 24 / targetSdk 34

Dua menu sidebar yang sebelumnya bertanda **"Segera hadir"** kini aktif dengan layar nyata
yang membaca dan menulis **Room**. Tidak ada data contoh, tidak ada tombol palsu.

## 1. Riwayat

- Menu **Riwayat** di sidebar membuka `HistoryActivity`.
- Isi daftar berasal dari `updatedAt` di Room: 20 Series terakhir, 40 Bab terakhir, dan
  20 Catatan terakhir. Maksimal 60 baris ditampilkan, terbaru di atas.
- Baris dikelompokkan per hari: **Hari ini**, **Kemarin**, **Minggu ini**, **Lebih lama**.
  Pengelompokan memakai awal hari, jadi perubahan pukul 23.50 kemarin tetap masuk
  "Kemarin" saat aplikasi dibuka pagi ini.
- Label waktu: jam (`14:05`) untuk hari ini, tanggal (`17 Des`) untuk hari lain.
- Ketuk baris untuk membuka Bab (editor), Catatan (editor catatan), atau Series.
  Bila item sudah tidak ada, muncul pesan "Item ini sudah tidak ada" — bukan layar kosong.
- Kosong berarti memang belum ada perubahan tersimpan; layar menampilkan penjelasan.

## 2. Tempat Sampah

- Menu **Tempat Sampah** membuka `TrashActivity`.
- Menghapus Bab dari pohon struktur (menu titik tiga → **Hapus…**) sekarang **memindahkan**
  Bab ke Tempat Sampah. Salinan lengkap — judul, naskah, status, sinopsis, jumlah kata,
  Season/Arc asal — ditulis lebih dulu ke tabel Room baru `trash_entry`.
- Setiap baris menampilkan judul, keterangan (jenis bab · Volume · jumlah kata), dan waktu
  hapus. Ada dua aksi: **Pulihkan** dan **Hapus permanen**.
- **Pulihkan** membuat Bab baru di Volume asal. Bila Season/Arc asalnya sudah dihapus,
  Bab dibuat tanpa keduanya. Bila Volume asal sudah tidak ada, pemulihan ditolak dan
  pengguna diberi tahu — tidak ada Bab "menggantung".
- **Hapus permanen** dan **Kosongkan** meminta konfirmasi lebih dulu.
- Batas jujur: hanya **Bab** yang masuk Tempat Sampah. Hapus Series/Volume tetap
  menghapus langsung (cascade), dan Catatan belum punya tombol hapus.

## 3. Perubahan database (schema v2)

- Tabel baru `trash_entry` + indeks `deletedAt`. Tidak ada kolom lama yang diubah.
- Migrasi eksplisit `MIGRATION_1_2` di `data/db/Migrations.kt`; `version = 2`,
  `exportSchema = true`, dan **tidak ada** `fallbackToDestructiveMigration`
  (dijaga `tools/check_room_safety.py`).

## 4. Berkas yang berubah

| Berkas | Perubahan |
|---|---|
| `ui/history/HistoryActivity.kt` | **Baru** — daftar Riwayat dikelompokkan per hari |
| `ui/trash/TrashActivity.kt` | **Baru** — daftar Tempat Sampah + pulihkan/hapus permanen |
| `util/HistoryTimeline.kt` | **Baru** — pengelompokan hari murni Kotlin (tanpa Android) |
| `src/test/.../HistoryTimelineTest.kt` | **Baru** — 8 tes JVM |
| `res/layout/activity_history.xml`, `activity_trash.xml` | **Baru** — dua layar |
| `data/db/entity/TrashEntryEntity.kt`, `dao/TrashDao.kt` | **Baru** — tabel dan DAO |
| `data/db/NoveraDatabase.kt`, `Migrations.kt` | Schema v2 + migrasi 1→2 |
| `data/repository/NovelRepository.kt`, `RoomNovelRepository.kt` | Query riwayat, Tempat Sampah, cek Volume |
| `data/NovelStore.kt` | `history` dan `trash`; hapus bab = pindah ke sampah; pulihkan/hapus permanen |
| `data/Models.kt` | `HistoryItem` dan `TrashItem` |
| `ui/main/SidebarMenu.kt`, `MainActivity.kt` | Riwayat dan Tempat Sampah aktif |
| `ui/adapters/TreeAdapter.kt` | Hapus Bab benar-benar memindahkan ke Tempat Sampah |
| `res/values/strings.xml` | 20 string baru |
| `AndroidManifest.xml` | Dua activity baru (`exported=false`) |

## 5. Tidak berubah

- Tema navy + emas dan Dynamic Bar (pil lirik global) tidak disentuh.
- Semua fitur lama tetap ada: Pengaturan dua tab, Statistik & Kata, Manajemen Berkas,
  Music 21 layar, editor autosave, cadangan ZIP.
- Nomor versi tetap hanya di `app/build.gradle.kts` (dibaca lewat `BuildConfig`).

## 6. Hasil pemeriksaan

Lihat bagian akhir ringkasan rilis di README (build, tes JVM, lint, dan audit statis).
Uji tampilan di perangkat fisik (Realme C21, Android 10) belum dijalankan — silakan coba:
hapus satu bab, buka Tempat Sampah, pulihkan, lalu periksa Riwayat.
