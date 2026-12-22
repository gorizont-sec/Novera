# Rilis v0.9.30 — Telusuri, loading, scroll Koleksi, dan label bersih

Rilis ini menindaklanjuti uji perangkat v0.9.29. Fokus: aksi Telusuri yang jujur,
tata letak Hot Artists/Hot Songs, satu loading penuh layar, scroll Koleksi yang
tidak melompat, dan penghapusan label "Demo/Prototype/Simulasi" dari UI.

## Perbaikan

- **Telusuri — toast aksi nyata.** Unduh album Audius, tambah ke antrean, dan
  mulai unduh tidak lagi memakai label "(Demo)". Semua memakai toast biasa.
- **Telusuri — Hot Artists di atas, Hot Songs di bawah.** Urutan seksi dibalik
  dan tinggi halaman Hot Songs ditetapkan 288dp, cukup untuk 4 baris. Baris
  keempat tidak lagi terpotong.
- **Loading penuh layar.** Skeleton per bagian diganti satu overlay penuh layar
  (indikator + "Memuat…") untuk eksplorasi dan pencarian. Tidak ada lagi kotak
  skeleton setengah jadi dengan bentuk berbeda antar bagian.
- **Koleksi — scroll tidak melompat.** Tick pemutar tidak lagi membangun ulang
  daftar setiap 250 ms. Daftar hanya digambar ulang saat status favorit berubah,
  dan posisi scroll dikembalikan ke baris yang sedang dilihat.
- **Label demo dihapus.** `Ext.demoToast` kini toast biasa. Teks "(Demo)",
  "Simulasi", "Prototype", dan "tahap engineering" dihapus dari Setelan, Backup,
  Import/Export, Storage, Profil, Privasi, Editor, Series, dan dialog akun.
  Menu "Mode Demo Prototype" menjadi "Mode Uji Tampilan".
- **Lirik lagu internet lebih cepat.** Permintaan LRCLIB memakai timeout pendek
  (6/8 dtk), dengan dua variasi pencarian: artis+judul lalu judul saja. Kandidat
  disaring dengan toleransi durasi 12 dtk. Lirik juga dipanaskan saat lagu mulai
  dan saat Now Playing dibuka, jadi tab Lirik tidak menunggu dari nol.
- **Versi** `0.9.30` (`versionCode 31`), dibaca dari `BuildConfig`.

## Batas yang tetap jujur

- **Lagu penuh.** Audius, Internet Archive, dan Wikimedia Commons memutar serta
  mengunduh lagu penuh legal. Apple Music/Deezer hanya menyediakan preview resmi
  30 detik; aplikasi tidak bisa mengubahnya menjadi lagu penuh.
- **Ekstensi "Segera"** (Spotify, YouTube Music, Tidal, Qobuz, SoundCloud,
  JioSaavn, Beatport, Jellyfin) belum punya API publik legal tanpa kunci. Status
  "Segera" tetap ditampilkan; tidak ada integrasi palsu.

## Catatan pengujian

Build, unit test JVM, lint, dan audit repo dijalankan sebelum rilis. Uji gesture
dan tampilan di perangkat fisik tetap perlu dilakukan pengguna.
