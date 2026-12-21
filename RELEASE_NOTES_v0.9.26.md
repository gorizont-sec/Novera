# Novera v0.9.26 — Catatan rilis

Rilis ini menambah hapus catatan dari tab **Notes** di layar Series dan memperbarui
proses update agar unduhan tidak pernah hilang di tengah jalan.

## 1. Hapus catatan juga dari tab Notes (Series)

- Kartu catatan di tab **Notes** layar Series kini punya tombol hapus yang sama
  dengan layar Catatan (ikon tempat sampah di kanan atas kartu).
- Menekan tombol itu meminta konfirmasi lebih dulu. Setelah disetujui, catatan
  pindah ke **Tempat Sampah** (tabel Room `trash_entry`) dan bisa dipulihkan.
- Satu jalur hapus: layar Catatan dan tab Notes sama-sama memakai
  `NovelStore.deleteNote`, jadi isi catatan, label, dan status pin ikut tersimpan.

## 2. Deteksi update + notifikasi

- Saat aplikasi dibuka, versi terbaru di GitHub Releases dicek seperti biasa.
- Bila ada versi baru, Novera kini juga menampilkan notifikasi
  **"Update tersedia — Novera vX siap diunduh"**. Ketuk notifikasi untuk membuka
  dialog pembaruan.
- Android 13+ akan meminta izin notifikasi saat pertama kali. Bila ditolak,
  unduhan tetap berjalan, hanya notifikasinya tidak tampil.

## 3. Unduhan tidak lagi terputus

- Unduhan APK berjalan di **layanan latar depan** (`UpdateDownloadService`) dengan
  notifikasi progres (persen + MB). Menutup dialog, berpindah layar, atau keluar
  dari aplikasi **tidak membatalkan unduhan**, dan unduhan tidak diulang dari awal.
- Dialog pembaruan tidak lagi tertutup saat area di luar menu ditekan
  (`setCanceledOnTouchOutside(false)`). Tombol **Batal** tetap ada dan hanya itu
  yang menghentikan unduhan.
- Setelah unduhan selesai, notifikasi berubah menjadi **"Update selesai diunduh"**.
  Ketuk notifikasi untuk langsung membuka pemasang APK.

## 4. Menu "Update belum terpasang"

- Bila pemasangan dibatalkan atau pengguna keluar dari pemasang, aplikasi
  mengingat status itu. Saat Novera dibuka lagi, muncul menu **"Update belum
  terpasang"** dengan dua pilihan: **Pasang** (memakai APK yang sudah ada) atau
  **Unduh ulang** (membuka dialog unduhan biasa).
- Menu ini muncul **sekali saja** per versi unduhan.
- Setelah update benar-benar terpasang, APK tersimpan di penyimpanan internal
  dihapus otomatis agar tidak memenuhi memori, dan menu itu tidak muncul lagi.

## Catatan teknis

- Berkas baru: `util/UpdateState.kt` (logika murni + preferensi status),
  `util/UpdateNotifications.kt`, `util/UpdateDownloads.kt`,
  `service/UpdateDownloadService.kt`, `ui/main/UpdateInstallActivity.kt`.
- Izin baru di manifest: `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE_DATA_SYNC`.
  Layanan update `exported=false`.
- Kunci APK tetap memakai `filesDir/updates` dan `FileProvider` yang sudah ada;
  tidak ada kredensial atau keystore baru di repo.
- Tampilan dan rasa (dark navy + warm gold), Dynamic Bar, dan fitur lama tidak
  diubah.

## Uji

- `assembleDebug`, `testDebugUnitTest`, dan `lintDebug` lulus di mesin build.
- Tes baru `UpdatePendingLogicTest` memeriksa status pending, menu sekali per
  versi, dan pembersihan APK setelah terpasang.
- Belum diuji di perangkat fisik: alur notifikasi, unduhan saat aplikasi
  ditutup, dan pemasangan dari notifikasi perlu dicoba di HP (mis. Realme C21,
  Android 10).
