# Novera v0.9.19 — Mesin hitung kata 4 mode + deteksi bahasa offline

Tahap 2 perombakan. Mesin berjalan di background thread, murni Kotlin, tanpa jaringan.
Tema navy + emas, Dynamic Bar, dan semua fitur lama tidak berubah.

## Yang berubah

### Mesin hitung kata 4 mode (`util/WordCountEngine.kt`)
- **Literal** — jumlah karakter, dengan pilihan hitung spasi atau tidak.
- **CJK** — Hanzi/Kanji, Hiragana, Katakana, dan Hangul dihitung per karakter.
- **Kata-kata** — token kata untuk Latin, Sirilik, Arab, dst. Angka murni, tanda
  baca, dan emoji **tidak** dihitung sebagai kata.
- **Semua** — gabungan kata non-CJK + karakter CJK.
- Satu lintasan menghitung keempat angka sekaligus; emoji/karakter di luar BMP
  dihitung per code point, jadi satu emoji = satu karakter.
- Token teks besar bisa dihitung lewat `statsAsync` / `countAsync` di
  `Dispatchers.Default`, sehingga UI tidak berhenti.

### Language Analytics Engine offline (`util/LanguageEngine.kt`)
- **Tahap 1 — aksara:** Jepang (kana menang atas Kanji), Mandarin, Korea, Rusia,
  Ukraina, Bulgaria, Arab, Persia, Urdu, Thai, Hindi/Devanagari, Yunani, Ibrani,
  Bengali, Tamil, Myanmar, Khmer.
- **Tahap 2 — bahasa beraksara Latin:** stopword + diakritik khas (Vietnam, Turki,
  Polandia, Jerman, Spanyol, Prancis, Portugis) + partikel romaji Jepang. Indonesia
  dibedakan dari Melayu, dan dipilih saat skor seri.
- **Tahap 3 — teks campuran:** satu baris dipotong menjadi "lari" aksara, jadi
  `Dia berkata 「こんにちは」 lalu pergi` dihitung proporsional (Indonesia + Jepang),
  bukan satu label untuk seluruh baris.
- **Klasifikasi konteks:** Dialog, Narasi, Monolog, Judul & Catatan — dihitung
  per bahasa.
- Token netral (angka, URL, emoji, tanda baca) dikumpulkan terpisah di
  `neutralChars` supaya persentase bahasa tidak melenceng.
- `analyzeAsync` / `detectAsync` menjalankan analisis di `Dispatchers.Default`.

### Editor
- Penghitung kata di footer editor dan `Chapter.words` sekarang memakai
  `WordCountEngine`, bukan `split(" ")`. Teks CJK dan teks berangka tampil benar.

## Berkas
- Baru: `util/WordCountEngine.kt`, `util/LanguageEngine.kt`,
  `test/.../WordCountEngineTest.kt`, `test/.../LanguageEngineTest.kt`.
- Diubah: `ui/editor/EditorActivity.kt`, `app/build.gradle.kts`.

## Verifikasi (VM)
- `:app:assembleDebug` — BUILD SUCCESSFUL.
- `:app:testDebugUnitTest` — 223 tes, 0 gagal (24 tes baru: 10 hitung kata,
  14 bahasa, termasuk teks campuran Indonesia + Jepang + Rusia).
- `:app:lintDebug` — 0 error.
- `tools/static_audit.py`, `tools/check_ui_contract.py` — lulus.

## Belum diuji
- Mesin belum dipakai di layar Statistik (tahap 3) dan belum dicoba di perangkat
  fisik. Akurasi deteksi bahasa diuji dengan kalimat contoh di unit test, belum
  dengan naskah panjang milik pengguna.
