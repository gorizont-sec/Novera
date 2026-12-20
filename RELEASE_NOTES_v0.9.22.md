# Novera v0.9.22 — Pengaturan lengkap (tahap 5): tab Opsi & FAQs

Rilis ini menuntaskan tahap 5 perombakan: layar **Pengaturan** kini punya dua tab.
Semua pengaturan di tab **Opsi** benar-benar tersimpan dan dipakai layar lain.

## Tab Opsi

- **Mode hitung kata awal** — pilih Literal / CJK / Kata-kata / Semua. Pilihan disimpan
  di `SharedPreferences` (`novera_options`) dan langsung terpilih saat **Statistik & Kata**
  dibuka.
- **Kurangi gerakan** — saklar nyata. Saat aktif, efek tekan jelly dan overscroll menjadi
  no-op. Pengaturan animasi sistem tetap dihormati (sistem mati = efek mati).
- **Manajemen Berkas** — baris baru di grup *Data & Layanan* menuju folder penyimpanan,
  cadangan ZIP, dan impor ZIP.
- Grup lain tetap ada: Tampilan (tema), Editor, Penyimpanan, Backup, Import/Export,
  Notifikasi, Mode Demo, Privasi, Tentang, dan Keluar akun.
- Semua baris memakai ikon, judul, dan subjudul yang sama seperti sebelumnya; tidak ada
  perubahan tema navy + emas dan Dynamic Bar tidak disentuh.

## Tab FAQs

- 14 tanya jawab dalam 5 kategori: Dasar, Naskah & Struktur, Hitungan Kata,
  Berkas & Cadangan, Privasi.
- **Pencarian langsung** menyaring pertanyaan, jawaban, dan nama kategori.
- Ketuk satu baris untuk membuka atau menutup jawabannya.
- Isi FAQ ada di `util/FaqCatalog.kt` (murni Kotlin, bisa diuji di JVM).

## Berkas baru dan berubah

| Berkas | Perubahan |
|---|---|
| `util/AppOptions.kt` | **Baru** — baca/tulis preferensi `reduce_motion` dan `default_count_mode` |
| `util/FaqCatalog.kt` | **Baru** — 14 item FAQ + `search()` + `grouped()` |
| `util/Jelly.kt` | `reducedMotion()` juga membaca saklar Kurangi gerakan |
| `ui/stats/StatsActivity.kt` | Mode awal dibaca dari `AppOptions.defaultMode()` |
| `ui/main/SettingsFragment.kt` | Tab Opsi/FAQs, kartu mode hitung kata, saklar gerak, baris Manajemen Berkas |
| `res/layout/fragment_settings.xml` | TabLayout + dua area scroll (Opsi, FAQs) + kolom pencarian |
| `res/values/strings.xml` | 14 string baru `settings_*` |
| `src/test/.../FaqCatalogTest.kt` | **Baru** — 5 tes JVM |

## Hasil pemeriksaan

- `:app:assembleDebug` — **BUILD SUCCESSFUL**.
- `:app:testDebugUnitTest` — **243 tes, 0 gagal, 0 skip** (5 tes baru FAQ).
- `:app:lintDebug` — **BUILD SUCCESSFUL**, 0 error, 1198 warning.
- `tools/static_audit.py` — 0 blocker. `check_ui_contract.py` — 15/15.
  `check_room_safety.py` — 9/9.
- Angka repo: 156 berkas Kotlin, 36 berkas tes, 105 layout, 162 drawable.

## Yang belum diuji

- Tampilan dan rasa dua tab di perangkat fisik **belum dijalankan**. Yang perlu dicoba:
  buka Pengaturan → ganti mode hitung kata → buka Statistik & Kata, lalu cek mode awal.
  Aktifkan Kurangi gerakan dan tekan beberapa tombol. Cari kata di tab FAQs.
- Nomor versi hanya ada di `app/build.gradle.kts` (`versionName = "0.9.22"`,
  `versionCode = 23`).
