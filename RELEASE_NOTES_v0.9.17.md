# Novera v0.9.17 — Sleep timer dijalankan oleh service pemutaran

Rilis ini memperbaiki satu masalah nyata: sleep timer dulu hanya berjalan lewat
`Handler` di proses aplikasi. Saat layar mati atau aplikasi ke latar, hitungan bisa
berhenti dan musik (termasuk notifikasi) tetap berbunyi.

## Yang berubah

### Sleep timer pindah ke MediaSession / service pemutaran
- Timer sekarang hidup di `NoveraMediaService` (Media3 `MediaSession` + ExoPlayer).
  UI hanya mengirim **custom command** berisi batas akhir waktu; service yang
  menjadwalkan dan **menjeda pemutar sendiri** saat waktunya habis.
- Karena ExoPlayer memegang wake lock selama memutar, timer tetap tepat saat layar
  mati atau aplikasi di latar belakang. Notifikasi media ikut berubah menjadi
  "dijeda" — tidak lagi berbunyi setelah timer selesai.
- Batas akhir disimpan sebagai **waktu dinding** (`SleepTimerStore`), jadi:
  - hitungan tetap benar setelah proses ditutup sistem;
  - timer dipulihkan otomatis saat service dibuat ulang;
  - sisa waktu di layar dihitung dari batas akhir yang sama, bukan pengurangan per
    detik yang bisa melenceng.
- Jeda, lanjut, tambah 10 menit, dan batal tetap berfungsi dan ikut menyinkronkan
  jadwal di service. Timer yang dijeda menyimpan sisa waktunya.
- Bila `MediaController` belum tersambung (mis. sesaat setelah proses baru dibuka),
  timer memakai cadangan lokal supaya tidak hilang, lalu pindah ke service saat siap.
- Aksi "Hentikan pemutaran & akhiri sesi menulis" tetap berlaku: sesi menulis
  diakhiri setelah timer habis.

### Keterangan di sheet
- Catatan di sheet Sleep Timer sekarang menjelaskan bahwa timer dijalankan oleh
  service pemutaran, bukan simulasi. Teks "(demo)" dihapus.

## Tidak berubah
- Tema navy + emas, Dynamic Bar, gelombang slider/unduhan, dan seluruh fitur lama.
- Aturan versi: nomor versi hanya di `app/build.gradle.kts` dan dibaca lewat
  `BuildConfig`.

## Verifikasi (VM)
- `:app:testDebugUnitTest` — **199 tes, 0 gagal** (termasuk 5 tes baru
  `SleepTimerLogicTest`: batas akhir waktu dinding, pembulatan sisa detik,
  penambahan menit, clamp 1–600 menit).
- `:app:lintDebug` — 0 error.
- `tools/static_audit.py` — LULUS, 0 blocker.
- `tools/check_ui_contract.py` — 15/15 lulus.

## Belum diuji
- Uji rasa di perangkat fisik (Realme C21, Android 10): timer 1 menit, kunci layar,
  tunggu sampai habis, lalu periksa notifikasi berhenti. Belum dijalankan di sini.
