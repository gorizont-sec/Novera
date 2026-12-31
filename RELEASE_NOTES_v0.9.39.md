# Novera v0.9.39 — Sistem Notifikasi Hybrid Tersatukan

> *Novera kini tahu kapan harus menyapa — pagi, malam, saat puasa, saat Tahun Baru, bahkan
> saat kamu lama tidak membukanya — lewat tiga jalur yang tumpah ke satu pintu yang sama.*

**Novera v0.9.39 merapikan seluruh notifikasi ke satu arsitektur hybrid**: WorkManager untuk
sapaan berkala, AlarmManager untuk momen yang waktunya pasti, dan FCM Topics untuk pengumuman
online — semuanya mengalir ke **satu jalur kirim** (`NotificationDispatcher`) dan **satu gudang
dedupe** (`NotificationDedupeStore`), jadi tidak ada notifikasi ganda, tidak ada yang tumpang
tindih di tengah malam, dan prioritas tetap sopan: perayaan besar mengalahkan hal-hal kecil.

---

## Apa yang baru

### 1) Tiga jalur, satu jantung
`util/NotificationDispatcher.kt` kini satu-satunya pintu pembuatan notifikasi. Apapun
sumbernya — `GreetingWorker` (WorkManager ±6 jam), `AlarmReceiver` (AlarmManager), atau
`NoveraFirebaseMessagingService` (FCM) — semua lewat dispatcher yang menerapkan urutan
yang sama: cek saklar kategori → cek Jam Tenang → bandingkan prioritas → cek dedupe →
rate-limit → baru kirim. Satu hasil: **tidak pernah dua notifikasi untuk hal yang sama**.

### 2) Hari spesial lewat AlarmManager — tanpa izin exact alarm
Momen yang waktunya pasti kini dijaga `AlarmManager.setAndAllowWhileIdle` (API 23+,
**tanpa meminta izin `SCHEDULE_EXACT_ALARM`**, jadi tidak ada izin aneh saat install):

| Momen | Waktu alarm | Keterangan |
|---|---|---|
| Tahun Baru | 1 Januari **00:00** | Menembus Jam Tenang (pengecualian resmi) |
| Ramadan | **07:00** & **17:30** | "selamat menjalani puasa" pagi, "selamat berbuka" menjelang matahari tenggelam |
| Idul Fitri & Idul Adha | **07:00** | Ucapan "mohon maaf lahir dan batin" dari Tim Novera & Gorizont |
| Sapaan harian | **09:00** | Hanya bila tidak ada jadwal khusus pada 3 hari ke depan |

Tanggal Ramadan & Idul dihitung dari kalender Hijriah **Umm al-Qura** bawaan Android
(`HijrahChronology`; fallback ICU untuk API 24–25), berjalan berantai: setiap kali
`AlarmReceiver` menyalakan notifikasi, ia langsung menjadwalkan alarm berikutnya.
`BootAndUpdateReceiver` menyusun ulang semuanya saat perangkat **di-restart**, aplikasi
**diperbarui**, **zona waktu berubah**, atau **jam diatur ulang** — tidak ada jadwal hilang.

### 3) Kerinduan & tips menulis, tetap jalan tanpa membuka aplikasi
`GreetingWorker` (WorkManager ±6 jam, `KEEP`) tetap menjadi denyut nadi: sapaan kerinduan
3/7/14/30 hari, tips menulis harian yang berputar tiap tanggal, dan sapaan hari besar —
semuanya diuji detik demi detik oleh 382 tes JVM.

### 4) Update aplikasi yang tahu diri
`GreetingWorker` juga memeriksa GitHub Releases (`UpdateNotificationFilter`): hanya versi
yang **lebih baru** dari yang terpasang (tag semver `v0.9.39` > `0.9.38`), ringkasan
**APA YANG BARU** dipangkas rapi maksimal 120 karakter, dan **satu versi = satu notifikasi**
(dedupe `update:<tag>`) — walau worker jalan 4x sehari. Notifikasinya punya tombol
**"Lihat Update"** yang membuka dialog update langsung dari manapun.

### 5) FCM Topics — opsional, untuk pengumuman online (v0.9.39+)
Tiga topic siap pakai: `novera_all` (semua pengguna), `novera_updates` (pengumuman update),
`novera_greetings` (sapaan khusus). Pesan data FCM mendukung payload opsional:
`notif_id`, `category`, `title`, `body`, `icon_key`, `version_tag`, `deep_link`,
`silent_if_same_version`, `urgent` — parser tahan payload rusak (tidak pernah crash),
payload update yang versinya ≤ versi terpasang diabaikan, dan pesan `urgent` boleh
menembus Jam Tenang. **Tanpa `google-services.json`, semuanya no-op yang aman** — build
fork tanpa Firebase tetap sukses dan semua tes tetap hijau.

### 6) Dedupe terpusat + prioritas + Jam Tenang
Kunci dedupe (`NotificationDedupeStore`, tahan restart):
`holiday:<kunci>:<tahun>` · `ramadan:<fase>:<tanggal>` · `miss_you:<bucket>:<hari>` ·
`update:<tag>` · `fcm:<notif_id>` · `tip:<tanggal>`.

Urutan prioritas saat beberapa hal terjadi bersamaan:
**Idul Fitri > Idul Adha > Ramadan > Hari Besar lain > Update > Kerinduan > Tips**.
Hanya kandidat tertinggi yang dikirim per giliran; sisanya menunggu giliran berikutnya.

**Jam Tenang 22:00–06:00** (bisa diatur di layar Notifikasi) menahan semua notifikasi
otomatis — kecuali Tahun Baru 00:00, perayaan berprioritas kritis, dan FCM `urgent`.
Satu sesi waktu (6 jam) maksimal satu sapaan otomatis, supaya Novera tetap terasa
seperti sahabat, bukan spammer.

### 7) Layar Notifikasi jadi pusat kendali yang nyata
- **Status izin** jujur: tombol izin Android 13+ (`POST_NOTIFICATIONS`) yang membuka dialog
  sistem, atau langsung ke Pengaturan bila izin ditolak permanen.
- **4 saklar kategori** — Sapaan & Hari Spesial, Update Aplikasi, Pengingat Menulis &
  Kangen, Pengumuman Online — tersimpan lokal dan langsung menyinkronkan langganan
  topic FCM.
- **Jam Tenang** + pemilih jam mulai & selesai.
- **Tombol "Uji Notifikasi Lokal"** yang benar-benar menyalakan notifikasi (bukan toast).
- **Info Ketahanan Baterai**: panduan satu ketuk untuk MIUI/HyperOS, ColorOS, dan OneUI
  (izinkan autostart + tanpa batasan baterai) supaya alarm & WorkManager tidak dibunuh OEM.
- **Status Firebase** menampilkan apa adanya: terpasang / tidak (build tanpa Firebase).

### 8) Firebase opsional untuk pemilik repo & fork
`google-services.json` **tidak pernah di-commit** (dijaga `.gitignore`). Plugin
`com.google.gms.google-services` hanya aktif bila berkas ada — jadi build & 382 tes
tetap sukses tanpa Firebase. Untuk mengaktifkan notifikasi online:

1. Buat proyek di [Firebase Console](https://console.firebase.google.com) → tambahkan
   aplikasi Android dengan package **`com.novera.app`**.
2. Unduh `google-services.json`, lalu encode: `base64 -w0 google-services.json`.
3. GitHub → Settings → Secrets and variables → Actions → New repository secret →
   nama **`GOOGLE_SERVICES_JSON_BASE64`**, isi hasil encode tadi.
4. Tempel langkah **"Firebase opsional (google-services.json dari secret)"** ke
   `.github/workflows/android-ci.yml` dan `.github/workflows/release.yml` tepat setelah
   langkah Checkout — potongan YAML siap salin ada di README bagian **Firebase opsional**.
   (Token App GitHub integrasi belum punya izin Workflows, jadi berkas workflow ditempel
   manual sekali — pola yang sama dipakai `release.yml` sejak v0.9.9. Untuk build lokal,
   cukup taruh berkasnya di `app/`.)
5. Aktifkan **Cloud Messaging** lalu kirim tes ke topic `novera_all` dari Console.

Lewati semua langkah ini dan Novera tetap dibangun sempurna tanpa Firebase.

---

## Hasil pengujian

- **382 tes JVM, 0 gagal** — termasuk **24 kasus baru v0.9.39**:
  `NotificationDedupeStoreTest` (kunci lintas sumber, prioritas, rate-limit),
  `AlarmPlannerTest` (Tahun Baru 00:00, Ramadan 07:00/17:30, Idul 07:00, Jam Tenang
  deterministik Asia/Jakarta), `UpdateNotificationFilterTest` (semver, ringkasan 120
  karakter), dan `FcmPayloadParserTest` (payload rusak tidak pernah crash).
- **Build tanpa Firebase sukses**: `testDebugUnitTest` + `assembleRelease` hijau tanpa
  `google-services.json`; dengan berkas (dummy) `processReleaseGoogleServices` juga sukses.
- CI & Release idemponen terhadap Firebase: plugin google-services hanya aktif bila
  berkasnya ada (kondisional di `app/build.gradle.kts`), dengan atau tanpa secret.

## Uji cepat di perangkat

1. **Notifikasi langsung**: Novera → tab Lainnya → Notifikasi → **"Kirim Uji Notifikasi
   Lokal"** — notifikasi nyata muncul dalam sekejap.
2. **Alarm momen spesial**: ganti tanggal perangkat ke **31 Desember 23:59** → tunggu
   00:00 → sapaan Tahun Baru muncul walau Jam Tenang aktif. (Kalender Hijriah & Idul diuji
   otomatis oleh 382 tes; uji manual ikuti pola yang sama.)
3. **Tahan restart**: restart ponsel → tanpa membuka Novera, jadwal alarm tersusun ulang
   sendiri (boot receiver).
4. **Update**: bila ada release lebih baru di GitHub, worker mengirim notifikasi
   "Update Tersedia" sekali per versi; ketuk **"Lihat Update"** → dialog update langsung.
5. **Kerinduan**: biarkan aplikasi tidak dibuka 3 hari → sapaan kerinduan pertama muncul
   lewat WorkManager, tanpa perlu membuka Novera.

## Catatan pemasangan

APK ditandatangani keystore tetap — **pasang langsung di atas v0.9.38 tanpa uninstall**.
Kanal notifikasi baru dibuat otomatis saat aplikasi pertama dibuka; pengaturan
notifikasi lama tetap dipertahankan.

*Salam hangat, Tim Novera & Gorizont.*
