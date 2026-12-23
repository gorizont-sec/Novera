# Novera v0.9.32 — Telusuri Baru: Teleskop, Riwayat Fokus, Skeleton Penuh

Rilis ini merombak total halaman **Telusuri** sesuai spesifikasi UI-UX & Motion:
pemilih sumber ikon teleskop, riwayat pencarian di panel fokus, loading 100%
skeleton shimmer (tanpa spinner), dan seksi Playlist Pilihan.

## Sorotan

- **Pemilih sumber baru (Bagian 1)** — pil teks "Semua sumber" diganti **ikon
  teleskop + chevron** di dalam pil pencarian. Target sentuh 44dp, tekan kenyal
  (jelly) + haptic ringan. Dropdown Dark Navy + Warm Gold dengan animasi
  fade + scale; item terpilih dicentang emas.
- **Placeholder dinamis** — "Cari musik, artis, album…" untuk Semua sumber,
  "Cari di Apple…" untuk sumber tertentu. Ganti sumber = reload skeleton,
  bukan spinner.
- **Riwayat di panel fokus (Bagian 4)** — ketuk pil pencarian (query kosong) ->
  panel riwayat muncul: ikon jam per baris, hapus per item (target 40dp),
  tombol **Bersihkan**. Persisten (maks 8, SharedPreferences). Chip statis
  "Bersihkan | riwayat" di atas eksplorasi DIHAPUS.
- **Header bersih (Bagian 2)** — judul besar "Telusuri" collapsing tetap;
  subtitle panjang dihapus.
- **Hot Artists besar** — avatar lingkaran 108dp (sebelumnya 56dp), nama di
  bawah avatar (2 baris, ellipsis), carousel horizontal, tekan kenyal saat dipilih.
- **Playlist Pilihan (Bagian 2)** — seksi baru: kartu sampul 156dp membulat
  18dp, judul tebal + kurator. Data playlist kurasi RESMI Deezer
  (API publik tanpa key) via `MusicPlaylists` — tap -> sheet Putar/Unduh
  (jalur unduh album yang sudah teruji, termasuk upgrade versi penuh via Audius).
- **Hot Songs** — pager swipe + titik indikator emas (dipertahankan).
- **Loading 100% skeleton shimmer (Bagian 3)** — SEMUA spinner/overlay
  "Memuat…" di Telusuri DIHAPUS. Skeleton Dark Navy per seksi: eksplorasi
  (4 lingkaran 104dp + kartu playlist + 4 baris lagu) dan hasil pencarian
  (6 baris, thumb 48dp membulat -> LINGKARAN saat filter Artis). Pil pencarian
  dan chip filter tetap terlihat saat memuat (query tidak hilang).
  Crossfade 180ms ke hasil tanpa layout shift.

## Teknis

- Berkas baru: `MusicPlaylists.kt` (sumber playlist terpisah, pola jaringan
  MusicNet: HTTPS saja, batas byte 2MB, callback di thread utama),
  `item_m3_pl_card.xml`, `ic_telescope.xml`, `bg_m3_shimmer_oval.xml`,
  `bg_m3_shimmer_bar.xml`, `bg_m3_dropdown.xml`, `bg_m3_cover_round.xml`,
  `anim/m3_popup_in.xml`, `anim/m3_popup_out.xml`, `music_m3_styles.xml`
  (gaya `M3SourcePopup`).
- Berkas dirombak: `M3TelusuriFragment.kt`, `fragment_m3_telusuri.xml`,
  `item_m3_artist_circle.xml`, `M3Adapters.kt` (+`M3PlCardAdapter`, jelly press
  kartu artis), `music_m3_strings.xml` (+11 string, − subtitle panjang).
- Tidak ada perubahan skema Room/DataStore; riwayat tetap SharedPreferences
  `music_m3` (kunci `net_history`, pemisah \u0001) — kompatibel dengan data lama.
- Guard UI: jumlah 21 layar Music, FAB R6, dan batas lapisan UI tidak berubah.
- `versionCode 33`, `versionName "0.9.32"`.
