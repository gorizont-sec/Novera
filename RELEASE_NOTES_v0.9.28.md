# Rilis v0.9.28 — Novera Music: Material 3 Expressive

Rombakan besar UI & gerak Novera Music (Kotlin + XML Views) dengan tetap setia pada
identitas Dark Navy + Warm Gold dan tanpa menyentuh fitur yang sudah berjalan.

## Baru

- **Shell navigasi 5 tab** (`MusicHomeActivity`): Beranda / Koleksi / Repo / Telusuri /
  Setelan dengan pil indikator gold yang **meluncur elastis** antar tab (spring,
  GPU-friendly) + haptic. Fragment keep-alive (show/hide) — tidak ada flicker atau
  kehilangan posisi scroll saat berpindah tab.
- **Mini-player mengambang** (`M3MiniPlayer` + `view_music_mini_m3`): art rounded,
  judul marquee, play morph gold, next, progress tipis; **tap / tarik ke atas membuka
  Sedang Memutar dengan shared-element sampul** (posisi mengikuti jari, lepas = spring).
- **Beranda editorial**: sapaan berbasis waktu, kartu "Lanjutkan mendengarkan" (gradasi
  navy→gold), pintasan 2x2 (Acak koleksi / Equalizer / Statistik mendengarkan /
  Writing Ambience), Putar cepat, Baru ditambahkan, Untukmu, dan "Sedang ramai"
  (chart resmi Apple RSS) dengan **skeleton shimmer**. "Atur Beranda" menyimpan
  tampil/sembunyi seksi secara persisten.
- **Koleksi terpadu**: 6 kategori (Lagu/Album/Artis/Genre/Playlist/Folder) dalam satu
  halaman dengan chip berhitungan nyata, pencarian lintas-kategori yang jujur (bug
  "Tidak ada hasil untuk \"\"" hilang), sortir/filter/toggle Daftar–Grid, header seksi
  folder, dan kartu Genre dengan pil Putar.
- **Telusuri**: pil pencarian dengan **pemilih sumber di dalam pil** (daftar provider
  TERINSTAL, bukan hardcode), riwayat persisten + debounce ber-token, Hot Songs
  berpindai (PagerSnapHelper + dot indicator), Hot Artists turunan data nyata, hasil
  Lagu/Album/Artis, unduh via sheet kualitas. **Bug spinner ∞ dihilangkan** — loading
  memakai shimmer + keadaan error/empty dengan tombol Coba lagi.
- **Repo**: katalog 15 ekstensi (7 berfungsi + 8 "Segera" yang jujur), badge versi,
  status Terinstal/Pasang/Segera yang benar-benar mengubah pemilih sumber, URL repo
  kustom, dan catatan transparansi sumber.
- **Setelan** dengan semuanya berfungsi nyata & persisten: tema Sistem/Terang/Gelap,
  **AMOLED Hitam Murni**, 9 saklar pemutaran (DataStore), ukuran font + auto-scroll
  lirik, koleksi lokal (pindai ulang / folder dikecualikan / izin), Writing Ambience
  (playlist bawaan, durasi sesi), bar dinamis, dan pencarian setelan.
- **Now Playing premium**: semua fitur v0.9.11–0.9.15 tetap (cover shared-element,
  tarik-ke-bawah, transport pil, WavySeekBar, chip kualitas, volume nyata) + **mode
  Lirik terintegrasi** (crossfade artwork↔lirik, sorotan sinkron gold, ketuk baris =
  lompat, auto-scroll spring, font dari Setelan) + tombol terjemahan yang jujur.

## Sistem gerak

- Fondasi v0.9.12 (Jelly press, ElasticScroll, CollapseHeader, WavySeekBar) dipertahankan
  dan dipasang otomatis di seluruh shell baru (MotionFx).
- Penambahan: pil tab meluncur (spring), fade-through antar kategori, shimmer skeleton
  tanpa layout-shift, crossfade mode lirik, pop pada tab/chip terpilih.
- Semua animasi hanya properti GPU (scale/translation/alpha) dan **menghormati
  "kurangi gerakan"**.

## Kompatibilitas & kejujuran

- `MusicHubActivity` kini redirector tipis — semua pintu masuk lama tetap berfungsi.
- Dynamic Bar (MusicOverlay) tidak disentuh; saklarnya pindah ke Setelan.
- Engine pemutaran, Room, unduhan, dan keystore rilis tidak diubah.
- "Sedang ramai" hanya menampilkan data nyata dari chart resmi; tanpa data palsu.
- 273 tes lama tetap hijau (tidak ada logika teruji yang diubah).
