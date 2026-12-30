# RELEASE NOTES — v0.9.37 (versionCode 38)

**Tema rilis:** unggah gambar yang benar-benar bekerja (sampul Series/Volume, foto karakter,
ikut cadangan), notifikasi sistem sungguhan dengan logo Novera (sambutan, cadangan, pembaruan,
dan Novera Music), serta pembersihan tombol/saklar palsu yang tersisa.

## 1. Unggah gambar nyata — langsung tampil, tersimpan, ikut backup

- **Sebelumnya:** tombol "Unggah gambar" di buat/edit Series dan Volume hanya membuka dialog
  "belum tersedia". Kolom `coverPath`/`portraitPath` tidak pernah ditulis saat edit, dan
  tidak ada satu pun pemilih gambar di aplikasi.
- **Sekarang (`util/CoverImages.kt` + `CoverImagePicker`):**
  - Photo Picker sistem (tanpa izin penyimpanan; perangkat lama otomatis memakai pemilih dokumen).
  - Gambar dikompresi ke JPEG (sisi terpanjang maks 1200 px) di `filesDir/covers/`, lalu
    **pratinjau langsung berubah** — tidak perlu menunggu apa pun.
  - Disimpan ke Room lewat `coverPath` (Series, Volume) dan `portraitPath` (karakter) saat
    Simpan/Buat; tombol berubah menjadi **Ganti gambar**, dengan pilihan **Hapus gambar**
    untuk kembali ke gaya bawaan (gradien). Tombol "Ganti gaya sampul" dinonaktifkan
    sementara selama gambar nyata dipakai, supaya tidak menyesatkan.
  - Foto karakter ada di layar **Edit Karakter** (pratinjau + tombol), tampil di **profil
    karakter** dan di semua **avatar daftar karakter/roster** (lingkaran). Berkas lama
    dihapus saat diganti; berkas ikut dibersihkan saat Series/Volume/karakter dihapus.
- **Cadangan ZIP:** gambar nyata sudah dibaca `BackupRunner.coverBytes/portraitBytes` dan
  dipulihkan ke `filesDir/covers/` dengan kolom jalurnya — verifikasi di rilis ini.
- **Jujur:** entri **dunia (world) & timeline belum mendukung gambar** — keduanya tidak punya
  kolom gambar di database (perlu migrasi skema); teks di lembar detail diperbarui agar tidak
  lagi menyatakan "unggah belum tersedia" untuk semua jenis. Rencana: v0.9.38.
- **Gaya sampul bawaan** (gradien 4 varian) tetap tersedia dan bekerja.

## 2. Notifikasi nyata dengan identitas Novera

- `util/NoveraNotifications.kt`: kanal **Info Novera** dan **Cadangan** dibuat sejak aplikasi
  mulai; **ikon kecil monogram "N"** (`ic_stat_novera`) + **ikon besar logo Novera** di atas
  lingkaran navy. Izin `POST_NOTIFICATIONS` sudah diminta sejak v0.9.26 — kini hasilnya nyata:
  - **Sambutan** sekali per instalasi begitu izin diberikan ("Selamat datang di Novera" + tips).
  - **Auto-backup**: notifikasi *Cadangan otomatis selesai* (nama + ukuran) atau *gagal*
    (alasan). Backup manual hanya dicatat ke aktivitas (pengguna sudah melihat hasilnya).
  - **Update tersedia** kini memakai logo Novera (bukan ikon unduhan generik) dan tercatat.
  - **Info akun lokal** bisa dikirim dari layar Profil.
- **Layar Notifikasi** bukan lagi "activity center simulasi": status izin sistem + tautan ke
  pengaturan, **tiga saklar kategori** (Info & tips / Cadangan / Pembaruan) yang benar-benar
  dipakai pengirim, dan **Aktivitas terbaru** dari kejadian nyata, bisa dibersihkan.
- **Novera Music**: notifikasi pemutar (Media3) memakai ikon **N + nada** dan nama kanal
  "Novera Music"; artwork lagu tetap menjadi ikon besar.

## 3. Pembersihan palsu/demo

- "Mode Uji Tampilan" (tiga saklar yang hanya menampilkan toast) **dihapus** dari Pengaturan,
  manifest, dan kode.
- Menu Series: "Arsipkan" (toast palsu) dihapus; "Ekspor" kini **benar-benar menulis ZIP
  Series** (hierarki Volume/Season/Arc/Bab) ke folder SAF — atau mengarahkan memilih folder.
- Menu Season: "Sembunyikan Season" (toast palsu) dihapus — mode tanpa Season sudah ada nyata
  di layar Volume.
- Profil: "Edit profil" **benar-benar menyimpan nama** (`ProfilePrefs`, dipakai Beranda,
  sidebar, Pengaturan); "Kelola akun Google" kini jujur menjelaskan akun lokal.
- Teks "Unggah gambar belum tersedia" dihapus dari semua layar.

## 4. Build & tes

- `testDebugUnitTest`: 339 tes, 0 gagal; `assembleRelease` berhasil; Android CI menjalankan
  `testDebugUnitTest`, `assembleDebug`, kompilasi androidTest, dan `lintDebug`.
- Versi: `versionCode 38`, `versionName "0.9.37"` — hanya di `app/build.gradle.kts`.

## Cara menguji di perangkat

1. **Sampul**: Series → Edit metadata → *Pilih gambar sampul* → pilih foto → pratinjau
   langsung berubah → Simpan → kembali ke Series/Beranda: sampul nyata tampil. Ulangi untuk
   Volume. Coba *Ganti gambar → Hapus gambar* untuk kembali ke gradien.
2. **Karakter**: Characters → buka karakter → *Edit* → *Pilih foto* → Simpan: foto tampil di
   profil dan avatar daftar.
3. **Backup gambar**: Manajemen Berkas → *Backup Sekarang* → buka ZIP di PC: `Sampul.jpg`
   berisi foto yang dipilih. Hapus data → pilih folder → *Restore Latest Backup*: gambar kembali.
4. **Notifikasi**: izinkan notifikasi saat diminta → notifikasi *Selamat datang di Novera*
   muncul dengan logo N. Pengaturan → Notifikasi: matikan "Cadangan" → auto-backup berikutnya
   tidak lagi menampilkan notifikasi (tetap tercatat di aktivitas).
5. **Musik**: putar lagu → notifikasi pemutar memakai ikon Novera Music.
