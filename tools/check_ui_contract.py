#!/usr/bin/env python3
"""
Novera UI-contract guard (M1).

Melindungi keputusan owner:
  1. FAB + menu adalah referensi R6 (MainActivity.kt + sheet_fab_menu.xml +
     FabMenuLogic.kt); tidak boleh diganti diam-diam menjadi file/branch lain.
     Menu FAB dan menu titik tiga Editor memakai BottomSheetDialog dengan
     pegangan (handle) berukuran TETAP; View polos tanpa LayoutParams membuat
     sheet tampil kosong di perangkat pengguna.
  2. 22 layar Music tetap ada (v0.9.11 menambah MusicRepoActivity, v0.9.28
     menambah MusicHomeActivity sebagai shell M3 Expressive); foundation
     M1 tidak boleh menghapus/menambah layar tanpa keputusan milestone.
  3. Batas lapisan (M2/M3): layar boleh memakai `data.NovelStore` dan
     `util.MusicPrefs` (jembatan resmi), TETAPI tidak boleh mengimpor repository,
     DAO, entity, atau DataStore langsung. Tulis data dari UI lewat store/prefs.

Pemakaian: python3 tools/check_ui_contract.py [root_proyek]
Exit code: 1 bila ada pelanggaran, 0 bila LULUS.
"""
import glob
import os
import re
import sys

ROOT = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else ".")
MAIN_ACTIVITY = os.path.join(ROOT, "app", "src", "main", "java", "com", "novera", "app", "ui", "main", "MainActivity.kt")
MAIN_LAYOUT = os.path.join(ROOT, "app", "src", "main", "res", "layout", "activity_main.xml")
FAB_LAYOUT = os.path.join(ROOT, "app", "src", "main", "res", "layout", "sheet_fab_menu.xml")
FAB_LOGIC = os.path.join(ROOT, "app", "src", "main", "java", "com", "novera", "app", "ui", "main", "FabMenuLogic.kt")
EDITOR_ACTIVITY = os.path.join(ROOT, "app", "src", "main", "java", "com", "novera", "app", "ui", "editor", "EditorActivity.kt")
MUSIC_DIR = os.path.join(ROOT, "app", "src", "main", "java", "com", "novera", "app", "ui", "music")

problems = []
checks = []


def fail(msg):
    problems.append(msg)


def ok(msg):
    checks.append(msg)


def read(path):
    try:
        return open(path, encoding="utf-8").read()
    except OSError:
        return ""


# ---------------------------------------------------------- 1. FAB referensi R6
activity = read(MAIN_ACTIVITY)
if not activity:
    fail("MainActivity.kt tidak ditemukan")
else:
    fab_checks = [
        (r"findViewById<ImageButton>\(R\.id\.fab\)\.setOnClickListener\s*\{\s*fabMenu\(\)\s*\}",
         "FAB memanggil fabMenu()"),
        (r"private\s+fun\s+fabMenu\(\)", "fungsi fabMenu() ada"),
        (r"BottomSheetDialog\(this\)", "menu FAB memakai BottomSheetDialog"),
        (r"R\.layout\.sheet_fab_menu", "menu FAB memakai sheet_fab_menu.xml"),
        (r"R\.id\.rowFabSeries", "baris Buat Series ada"),
        (r"R\.id\.rowFabNote", "baris Buat Catatan ada"),
        (r"R\.id\.rowFabVolume", "baris Buat Volume ada"),
    ]
    for pattern, label in fab_checks:
        if re.search(pattern, activity):
            ok(f"MainActivity: {label}")
        else:
            fail(f"MainActivity: {label} hilang — FAB R6 berubah")
    if os.path.exists(FAB_LOGIC):
        ok("FabMenuLogic.kt ada")
    else:
        fail("FabMenuLogic.kt hilang — menu FAB R6 berubah")
    fab_layout = read(FAB_LAYOUT)
    if re.search(r'android:id="@\+id/fabHandle"[^>]*android:layout_width="40dp"[^>]*android:layout_height="4dp"', fab_layout, re.S):
        ok("sheet_fab_menu.xml: handle 40x4dp eksplisit")
    else:
        fail("sheet_fab_menu.xml: handle 40x4dp eksplisit hilang — sheet FAB bisa kosong lagi")

editor = read(EDITOR_ACTIVITY)
if re.search(r"private\s+fun\s+moreMenu\(\)", editor) and "BottomSheetDialog(this)" in editor:
    ok("EditorActivity: menu titik tiga memakai BottomSheetDialog")
else:
    fail("EditorActivity: menu titik tiga harus memakai moreMenu() dengan BottomSheetDialog")
if re.search(r"LinearLayout\.LayoutParams\(dip\(40\),\s*dip\(4\)\)", editor):
    ok("EditorActivity: sheetGrab berukuran tetap 40x4dp")
else:
    fail("EditorActivity: sheetGrab harus punya LayoutParams 40x4dp — sheet Editor bisa kosong")

layout = read(MAIN_LAYOUT)
if re.search(r'android:id="@\+id/fab"', layout):
    ok("activity_main.xml: id fab ada")
else:
    fail("activity_main.xml: id fab hilang")

# ------------------------------------------------------- 2. jumlah layar Music
music_files = sorted(glob.glob(os.path.join(MUSIC_DIR, "*Activity.kt")))
music_activities = []
for path in music_files:
    text = read(path)
    if re.search(r"^class\s+\w+Activity\b", text, flags=re.M):
        music_activities.append(os.path.basename(path))
# v0.9.11 (keputusan rilis eksplisit): +1 layar — MusicRepoActivity ("Repo Sumber").
# v0.9.28 (keputusan rilis eksplisit): +1 layar — MusicHomeActivity (shell M3
#  Expressive 5 tab). MusicHubActivity DIPERTAHANKAN sebagai redirector tipis agar
#  semua pintu masuk lama tetap berfungsi.
# v0.9.29 (keputusan rilis eksplisit): −1 layar — MusicNetActivity lama dihapus;
#  pencarian internet kini HANYA tab Telusuri di MusicHomeActivity.
if len(music_activities) == 21:
    ok("21 layar Music tetap ada (v0.9.29: MusicNetActivity lama dihapus, Telusuri jadi satu-satunya)")
else:
    fail(
        "jumlah layar Music berubah: "
        f"{len(music_activities)} (diharapkan 21). "
        "Perbarui guard ini hanya dengan keputusan milestone yang eksplisit."
    )

# ----------------------- 3. batas lapisan: UI hanya lewat NovelStore/MusicPrefs
ui_dir = os.path.join(ROOT, "app", "src", "main", "java", "com", "novera", "app", "ui")
repo_imports = []
for path in glob.glob(os.path.join(ui_dir, "**", "*.kt"), recursive=True):
    text = read(path)
    if re.search(
        r"^import\s+com\.novera\.app\.data\.(repository|db|prefs)\.",
        text,
        flags=re.M,
    ):
        repo_imports.append(os.path.relpath(path, ROOT))
if repo_imports:
    for path in repo_imports:
        fail(f"UI mengimpor repository/DB/DataStore langsung (pakai NovelStore): {path}")
else:
    ok("UI hanya memakai NovelStore/MusicPrefs (tidak impor repository langsung)")

# ---------------------------- 4. layar novel tidak lagi membaca MockData.world
mock_users = []
for path in glob.glob(os.path.join(ui_dir, "**", "*.kt"), recursive=True):
    text = read(path)
    if re.search(r"MockData\.world", text):
        mock_users.append(os.path.relpath(path, ROOT))
if mock_users:
    for path in mock_users:
        fail(f"layar masih memakai MockData.world (M2: pakai NovelStore): {path}")
else:
    ok("layar novel memakai NovelStore, bukan MockData.world")

# --------------------------------------------------------------------- output
print("NOVERA UI-CONTRACT GUARD")
for line in checks:
    print(f"  OK   {line}")
for line in problems:
    print(f"  FAIL {line}")
if problems:
    print(f"\nHASIL: GAGAL — {len(problems)} pelanggaran, {len(checks)} pemeriksaan lolos")
    sys.exit(1)
print(f"\nHASIL: LULUS — {len(checks)} pemeriksaan, 0 pelanggaran")
