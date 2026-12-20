# Peta layar Novera (dihasilkan otomatis dari kode)

Sumber: `AndroidManifest.xml` + pemanggilan `Ext.go(...)`/`Fragment()` di kode. Diperbarui pada Milestone 0 revisi 5.

| Layar | Layout | Dibuka oleh |
|---|---|---|
| AboutActivity | programatik (SimpleSettingsActivity) | SettingsFrag |
| AppearanceActivity | activity_appearance | SettingsFrag |
| ArcActivity | activity_arc | PlanningFrag, Season, TreeAdapter |
| BackupActivity | activity_backup | Profile, SettingsFrag |
| CharacterProfileActivity | activity_character_profile | Adapters, Arc, Search, Series, Volume |
| ConsentActivity | activity_consent | **— tidak ada —** |
| CreateChapterActivity | activity_create_chapter | Arc, Season, TreeAdapter, Volume |
| CreateSeasonActivity | activity_create_season | Volume |
| CreateSeriesActivity | activity_create_series | Adapters, HomeFrag, LibraryFrag, Main, PlanningFrag, Series |
| CreateVolumeActivity | activity_create_volume | Main, Series, Volume |
| DemoStateActivity | programatik (SimpleSettingsActivity) | SettingsFrag |
| EditCharacterActivity | activity_edit_character | CharacterProfile, Series |
| EditorActivity | activity_editor | Arc, CreateChapter, HomeFrag, PlanningFrag, Search, Season, TreeAdapter, Volume |
| EditorSettingsActivity | activity_editor_settings | SettingsFrag |
| HistoryActivity | activity_history | Main (sidebar Riwayat) |
| HomeFragment | fragment_home | Main |
| ImportExportActivity | activity_import_export | Privacy, SettingsFrag |
| LibraryFragment | fragment_library | Main |
| LoginActivity | activity_login | Profile, SettingsFrag |
| MainActivity | activity_main | Consent, Notifications, Onboarding |
| NoteEditActivity | activity_note_edit | Notes, PlanningFrag, Search, Series, Volume |
| NotesActivity | activity_notes | HomeFrag, Main |
| NotificationsActivity | programatik (SimpleSettingsActivity) | HomeFrag, SettingsFrag |
| OnboardingActivity | activity_onboarding | Splash |
| PlanningFragment | fragment_planning | Main |
| PrivacyActivity | programatik (SimpleSettingsActivity) | SettingsFrag |
| ProfileActivity | programatik (SimpleSettingsActivity) | HomeFrag, SettingsFrag |
| SearchActivity | activity_search | HomeFrag, LibraryFrag, Notes, WorldList |
| SeasonActivity | activity_season | TreeAdapter, Volume |
| SeriesActivity | activity_series | HomeFrag, LibraryFrag, PlanningFrag, Search |
| SettingsFragment | fragment_settings | Main |
| SplashActivity | activity_splash (splash sinematik video 8 dtk; cadangan native 4 fase, 2500 ms) | (launcher) |
| StorageActivity | programatik (SimpleSettingsActivity) | SettingsFrag |
| TimelineActivity | activity_timeline | Series, Volume |
| TrashActivity | activity_trash | Main (sidebar Tempat Sampah) |
| VolumeActivity | activity_volume | Series, TreeAdapter |
| VolumeCharactersActivity | activity_volume_characters | Volume |
| WorldHubActivity | activity_world_hub | **— tidak ada —** |
| WorldListActivity | activity_world_list | Search, Series, WorldHub |

## Catatan keterjangkauan
- `WorldHubActivity` **tidak dibuka dari mana pun**. Fungsinya (grid kategori World → daftar entri) sudah tersedia di **Series → tab World**; layar standalone dibiarkan (tidak dihapus) menunggu keputusan owner.
- Alur masuk belum nyata (temuan E2 → Milestone 2): Onboarding langsung ke Main. `LoginActivity` hanya terjangkau lewat Profil/Pengaturan → Keluar; **`ConsentActivity` tidak dibuka dari mana pun** (belum tersambung ke Login). Keduanya dilaporkan *belum terhubung* sampai Milestone 2.
- Tab Series (Overview, Structure, Characters, World, Timeline, Notes) memakai `TabLayout` `scrollable`: enam tab terjangkau dengan menggeser tab bar ke kiri.

## Sumber data setelah gelombang 2

Seluruh layar novel di atas (Series, Volume, Season, Arc, Editor, Character, Roster,
Worldbuilding, Timeline, Notes, Search) sekarang membaca **`data.NovelStore`** (Room),
bukan `MockData.world`. Tidak ada perubahan navigasi atau layout pada gelombang ini.
Layar Music memakai `util.MusicPrefs` (DataStore) untuk toggle dan tetap memakai
`MusicMockData` untuk koleksi in-memory.

## Gelombang 3 (M5–M7)

Tidak ada layar baru. Perubahan perilaku pada layar yang ada:

- **Music Song/Favorit/Playlist/Recent** (lewat `TrackAdapter`): baris lagu yang hilang dari
  perangkat menampilkan **"File tidak ditemukan"** dan diredupkan; item tidak dihapus.
- **Music Internet**: tombol unduh nonaktif untuk preview 30 detik/stream, dengan keterangan
  alasan di baris dan di lembar detail.
- **Music Playlists/Playlist Detail/Playlist Edit/Now Playing**: data ditulis ke Room
  (bertahan setelah restart).
- **Now Playing**: transport memakai Media3; pemutaran berlanjut saat layar ditutup.
- 20 layar Music tetap sama seperti daftar di atas.

## Gelombang 4 (identitas visual)

Tidak ada layar baru. Perubahan perilaku:

- **SplashActivity**: splash sistem AndroidX + animasi 4 fase (kosmos → emblem → sapuan emas →
  tipografi NOVERA / NOVEL WRITING STUDIO), total 2500 ms, lalu Onboarding.
- **LibraryFragment**: tarik ke bawah untuk memuat ulang `NovelStore`; indikator ∞ di atas,
  overlay loader ∞ di tengah layar sampai data siap.
- **Semua keadaan loading** (`States.loading`), **Music Hub scan sheet**, dan **Music Internet**:
  spinner lingkaran diganti loader ∞. Indikator progres karya/target/lagu tidak berubah.
- **Ikon peluncur**: memakai master artwork resmi dari `assets_source/novera_official_logo.png`.

## Gelombang 5 (sinkronisasi & keamanan)

Tidak ada layar baru. Perubahan perilaku:

- **Notifikasi Media / Lock Screen / headset**: Next dan Previous kini ikut mengubah Now Playing,
  Mini Player, dan Dynamic Bar (indeks antrean dicocokkan lewat `mediaId`).
- **LibraryFragment**: tarikan hanya aktif saat daftar berada di puncak; gulir RecyclerView tidak
  terambil alih. Saat memuat ulang hanya ada SATU loader ∞ (overlay tengah layar).
- **Loader ∞**: bentuk delapan kini simetris (lebar 2×0,42 sisi, tinggi 0,5×lebar).

## Gelombang 6 (rilis 0.9.4)

Tidak ada layar baru. **AboutActivity** menampilkan emblem resmi (`splash_logo`) + versi dari
`BuildConfig.VERSION_NAME`; **Dynamic Lyrics Bar** mengikuti inset status bar/cutout lewat
`WindowInsetsCompat`.

## Gelombang 7 (splash sinematik)

- **SplashActivity**: memutar `res/raw/novera_splash.mp4` (8 dtk, tanpa suara) lewat `MediaPlayer` +
  `TextureView`; timeout surface 5 dtk lalu timeout frame pertama 8 dtk sejak `prepareAsync`;
  ketuk = lewati; selesai → Onboarding. Splash native 4 fase tetap ada sebagai cadangan
  (video gagal) dan untuk *reduced motion*; log diagnostik tag `NoveraSplash`. Tidak ada layar baru.
