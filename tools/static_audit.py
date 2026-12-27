#!/usr/bin/env python3
"""
Novera static preflight audit (tanpa Gradle/Kotlin compiler).

Memeriksa secara heuristik:
  1. XML well-formed (layout, drawable, values, manifest)
  2. Referensi R.<type>.<name> di Kotlin vs resource yang ada
  3. Referensi @type/name dan ?attr/name di XML vs resource yang ada
  4. Import Kotlin yang hilang (kelas proyek, kelas framework yang dikenal, fungsi top-level)
  5. R.id di tiap file Kotlin vs id pada layout yang di-inflate file tsb
  6. Kelas custom view / fragment di layout, kelas di Manifest
  7. Keseimbangan kurung Kotlin
  8. Warna hex hard-coded di layout/Kotlin
  9. (CI run #1) AAPT2 TIDAK menoleransi induk implisit style bertitik yang tak ada ("Shape.Novera not found"),
     nama atribut yang salah (cornerTopLeftSize, cardStrokeWidth) dan nilai enum numerik (labelVisibilityMode=1).
     Pemeriksaan #13-#14 menangkap ketiganya memakai daftar atribut TERVERIFIKASI. Atribut baru yang belum ada
     di daftar akan ditandai: periksa dokumentasi resmi lalu tambahkan ke ANDROID_ATTR_OK / APP_ATTR_OK.
 10. Nama kelas proyek yang bentrok dengan java.lang/kotlin (mis. Character) wajib di-import.
 11. Praktik lint-fatal/crash runtime: id ganda per layout (DuplicateIds), layout_width/height hilang
     (InflateException; ukuran dari style= diperhitungkan), R.color dipakai sebagai warna langsung (ResourceAsColor).

PENTING: ini BUKAN pengganti build Gradle. Skrip ini tidak dapat memeriksa tipe,
overload, nullability, atau atribut XML. Build resmi tetap lewat ./gradlew.

Pemakaian:  python3 tools/static_audit.py [root_proyek]   (default: direktori kerja)
Exit code:  1 bila ada temuan BLOCKER, 0 bila tidak ada.
"""
import os
import re
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict

ROOT = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else ".")
MAIN = os.path.join(ROOT, "app", "src", "main")
RES = os.path.join(MAIN, "res")
SRC = os.path.join(MAIN, "java")
MANIFEST = os.path.join(MAIN, "AndroidManifest.xml")

blockers, warnings = [], []


def blk(msg):
    blockers.append(msg)


def warn(msg):
    warnings.append(msg)


def rel(p):
    return os.path.relpath(p, ROOT)


# ------------------------------------------------------------------ 1. XML
xml_files = []
for base, _, files in os.walk(MAIN):
    for f in files:
        if f.endswith(".xml"):
            xml_files.append(os.path.join(base, f))
for p in sorted(xml_files):
    try:
        ET.parse(p)
    except ET.ParseError as e:
        blk(f"XML tidak well-formed: {rel(p)}: {e}")

# --------------------------------------------------------- 2. resource index
res = defaultdict(set)  # type -> {normalized names}
VALUE_TAGS = {
    "string": "string", "color": "color", "dimen": "dimen", "integer": "integer",
    "bool": "bool", "style": "style", "string-array": "array", "integer-array": "array",
    "array": "array", "plurals": "plurals", "attr": "attr", "drawable": "drawable",
}
custom_attrs = set()


def norm(n):
    return n.replace(".", "_")


for d in sorted(os.listdir(RES)):
    full = os.path.join(RES, d)
    if not os.path.isdir(full):
        continue
    rtype = d.split("-")[0]
    if rtype == "values":
        for f in os.listdir(full):
            if not f.endswith(".xml"):
                continue
            try:
                root = ET.parse(os.path.join(full, f)).getroot()
            except ET.ParseError:
                continue
            for el in root:
                name = el.get("name")
                if not name:
                    continue
                if el.tag == "item" and el.get("type"):
                    res[el.get("type")].add(norm(name))
                elif el.tag == "declare-styleable":
                    for a in el:
                        if a.get("name"):
                            custom_attrs.add(norm(a.get("name")))
                            res["attr"].add(norm(a.get("name")))
                elif el.tag in VALUE_TAGS:
                    res[VALUE_TAGS[el.tag]].add(norm(name))
                    if el.tag == "attr":
                        custom_attrs.add(norm(name))
    else:
        for f in os.listdir(full):
            stem = os.path.splitext(f)[0]
            res[rtype].add(norm(stem))
            # file di color/ juga adalah resource bertipe color; drawable-* sudah tergabung
# ids
id_decl = set()
layout_ids = {}      # layout name -> set(ids)
layout_includes = {}  # layout name -> set(layout names)
layout_files = {}
for p in xml_files:
    txt = open(p, encoding="utf-8").read()
    for m in re.finditer(r"@\+id/([\w]+)", txt):
        id_decl.add(m.group(1))
    # values/*.xml: deklarasi id ala <item name="x" type="id"/> (kedua urutan atribut),
    # standar AAPT2 untuk id tanpa view (dipakai tag efek Motion FX v0.9.12).
    for m in re.finditer(r'<item\s+name="(\w+)"\s+type="id"\s*/?>', txt):
        id_decl.add(m.group(1))
    for m in re.finditer(r'<item\s+type="id"\s+name="(\w+)"\s*/?>', txt):
        id_decl.add(m.group(1))
    parts = rel(p).split(os.sep)
    if "layout" in parts[-2] and parts[-2].startswith("layout"):
        name = os.path.splitext(parts[-1])[0]
        layout_files[name] = p
        layout_ids[name] = set(re.findall(r"@\+id/(\w+)", txt))
        inc = set(re.findall(r'<include[^>]*layout="@layout/(\w+)"', txt))
        inc |= set(re.findall(r'android:layout="@layout/(\w+)"', txt))
        layout_includes[name] = inc
res["id"] = set(id_decl)
menu_ids = set()
_menu_dir = os.path.join(RES, "menu")
if os.path.isdir(_menu_dir):
    for _f in os.listdir(_menu_dir):
        menu_ids |= set(re.findall(r"@\+id/(\w+)", open(os.path.join(_menu_dir, _f), encoding="utf-8").read()))


def layout_closure(name, seen=None):
    seen = seen if seen is not None else set()
    if name in seen or name not in layout_ids:
        return set()
    seen.add(name)
    ids = set(layout_ids[name])
    for inc in layout_includes.get(name, ()):
        ids |= layout_closure(inc, seen)
    return ids


# ------------------------------------------------- 3. XML @refs / ?attr refs
KNOWN_ATTR_PREFIXES = ()  # atribut tema Material/AppCompat diperiksa manual
attr_refs = defaultdict(set)
ref_re = re.compile(r"@(\+?)([a-z]+)/([\w.]+)")
for p in sorted(xml_files):
    txt = open(p, encoding="utf-8").read()
    # hapus komentar XML agar referensi di komentar tidak dihitung
    txt_nc = re.sub(r"<!--.*?-->", lambda m: re.sub(r"[^\n]", " ", m.group(0)), txt, flags=re.S)
    for m in ref_re.finditer(txt_nc):
        plus, rtype, name = m.groups()
        if txt_nc[max(0, m.start() - 8):m.start()].endswith("android:") or "@android:" in txt_nc[max(0, m.start() - 1):m.end()]:
            continue
        if plus:
            continue
        if rtype in ("null", "empty", "undefined"):
            continue
        if rtype == "android":
            continue
        n = norm(name)
        if rtype not in res:
            warn(f"Tipe resource tak dikenal @{rtype}/{name} di {rel(p)}")
            continue
        if n not in res[rtype]:
            line = txt_nc[:m.start()].count("\n") + 1
            blk(f"Resource hilang @{rtype}/{name} dirujuk di {rel(p)}:{line}")
    for m in re.finditer(r"\?(?!android:)attr/([\w.]+)", txt_nc):
        attr_refs[m.group(1)].add(rel(p))

# --------------------------------------------------- Kotlin source stripping


def strip_kotlin(s):
    n = len(s)

    def code(i, in_tpl):
        out = []
        depth = 0
        while i < n:
            c = s[i]
            two = s[i:i + 2]
            if two == "//":
                j = s.find("\n", i)
                j = n if j < 0 else j
                out.append(" " * (j - i))
                i = j
                continue
            if two == "/*":
                d, j = 1, i + 2
                while j < n and d > 0:
                    if s[j:j + 2] == "/*":
                        d += 1
                        j += 2
                    elif s[j:j + 2] == "*/":
                        d -= 1
                        j += 2
                    else:
                        j += 1
                out.append(re.sub(r"[^\n]", " ", s[i:j]))
                i = j
                continue
            if s[i:i + 3] == '"""':
                j = i + 3
                out.append('  "')
                while j < n and s[j:j + 3] != '"""':
                    if s[j] == "$" and s[j + 1:j + 2] == "{":
                        inner, j = code(j + 2, True)
                        out.append(" " + inner + " ")
                    else:
                        out.append("\n" if s[j] == "\n" else " ")
                        j += 1
                out.append('"  ')
                i = j + 3
                continue
            if c == '"':
                j = i + 1
                out.append('"')
                while j < n and s[j] != '"':
                    if s[j] == "\\":
                        out.append("  ")
                        j += 2
                        continue
                    if s[j] == "$" and s[j + 1:j + 2] == "{":
                        inner, j = code(j + 2, True)
                        out.append(" " + inner + " ")
                        continue
                    if s[j] == "$" and re.match(r"[A-Za-z_]", s[j + 1:j + 2] or ""):
                        m = re.match(r"\$([A-Za-z_]\w*)", s[j:])
                        out.append(" " + m.group(1) + " ")
                        j += len(m.group(0))
                        continue
                    out.append("\n" if s[j] == "\n" else " ")
                    j += 1
                out.append('"')
                i = j + 1
                continue
            if c == "'":
                m = re.match(r"'(\\u[0-9a-fA-F]{4}|\\.|[^'\\])'", s[i:])
                if m:
                    out.append(" " * len(m.group(0)))
                    i += len(m.group(0))
                    continue
            if in_tpl:
                if c == "{":
                    depth += 1
                elif c == "}":
                    if depth == 0:
                        return "".join(out), i + 1
                    depth -= 1
            out.append(c)
            i += 1
        return "".join(out), i

    return code(0, False)[0]


kt_files = []
for base, _, files in os.walk(SRC):
    for f in files:
        if f.endswith(".kt"):
            kt_files.append(os.path.join(base, f))
kt_files.sort()

raw, code_of, pkg_of, imports_of = {}, {}, {}, {}
for p in kt_files:
    t = open(p, encoding="utf-8").read()
    raw[p] = t
    code_of[p] = strip_kotlin(t)
    m = re.search(r"^package\s+([\w.]+)", t, re.M)
    pkg_of[p] = m.group(1) if m else ""
    imps = {}
    wild = set()
    for im in re.finditer(r"^import\s+([\w.]+(?:\.\*)?)(?:\s+as\s+(\w+))?\s*$", t, re.M):
        fq, alias = im.group(1), im.group(2)
        if fq.endswith(".*"):
            wild.add(fq[:-2])
        else:
            imps[alias or fq.split(".")[-1]] = fq
    imports_of[p] = (imps, wild)

# ----------------------------------------------- 2b. R.* in Kotlin vs resources
r_re = re.compile(r"(?<![\w.])R\.([a-z]+)\.(\w+)")
for p in kt_files:
    c = code_of[p]
    for m in r_re.finditer(c):
        rtype, name = m.groups()
        line = c[:m.start()].count("\n") + 1
        if rtype not in res:
            if rtype not in ("styleable",):
                warn(f"R.{rtype}.{name} tipe tak dikenal di {rel(p)}:{line}")
            continue
        if name not in res[rtype]:
            blk(f"R.{rtype}.{name} tidak ada resource-nya ({rel(p)}:{line})")
    # R dipakai tapi tidak diimpor
    if re.search(r"(?<![\w.])R\.[a-z]+\.", c):
        if "R" not in imports_of[p][0] and pkg_of[p] != "com.novera.app":
            blk(f"'R' dipakai tanpa import com.novera.app.R: {rel(p)}")

# ------------------------------- 4. Kotlin: import yang hilang (heuristik)
KOTLIN_DEFAULT = set("""
String Int Long Double Float Boolean Char Byte Short Any Unit Nothing List MutableList Map MutableMap
Set MutableSet Collection MutableCollection Iterable MutableIterable Iterator Pair Triple Array IntArray
LongArray BooleanArray CharArray FloatArray DoubleArray Exception RuntimeException Throwable Error
StringBuilder Math Runnable Regex Comparator Sequence Number Result Lazy Thread System Integer Character
Class Enum Comparable CharSequence IllegalArgumentException IllegalStateException NullPointerException
NumberFormatException UnsupportedOperationException IndexOutOfBoundsException ClassCastException
Override Suppress JvmStatic JvmField JvmOverloads JvmName Deprecated Throws Volatile Synchronized
Process Object Void Nullable Float Double Boolean Byte Short Long CharSequence Appendable Iterable
ArrayList HashMap HashSet LinkedHashMap LinkedHashSet Collections StringBuffer AssertionError
Companion Triple Function Lambda OptIn RequiresApi Unit
""".split())

KNOWN_FRAMEWORK = {
    "View": "android.view.View", "ViewGroup": "android.view.ViewGroup",
    "LayoutInflater": "android.view.LayoutInflater", "Gravity": "android.view.Gravity",
    "MotionEvent": "android.view.MotionEvent", "KeyEvent": "android.view.KeyEvent",
    "Window": "android.view.Window", "WindowManager": "android.view.WindowManager",
    "Menu": "android.view.Menu", "MenuItem": "android.view.MenuItem",
    "TextView": "android.widget.TextView", "EditText": "android.widget.EditText",
    "ImageView": "android.widget.ImageView", "ImageButton": "android.widget.ImageButton",
    "Button": "android.widget.Button", "LinearLayout": "android.widget.LinearLayout",
    "FrameLayout": "android.widget.FrameLayout", "RelativeLayout": "android.widget.RelativeLayout",
    "ScrollView": "android.widget.ScrollView", "HorizontalScrollView": "android.widget.HorizontalScrollView",
    "ProgressBar": "android.widget.ProgressBar", "CheckBox": "android.widget.CheckBox",
    "Switch": "android.widget.Switch", "RadioButton": "android.widget.RadioButton",
    "RadioGroup": "android.widget.RadioGroup", "Spinner": "android.widget.Spinner",
    "ViewFlipper": "android.widget.ViewFlipper", "Toast": "android.widget.Toast",
    "ArrayAdapter": "android.widget.ArrayAdapter", "AdapterView": "android.widget.AdapterView",
    "Space": "android.widget.Space", "SeekBar": "android.widget.SeekBar",
    "Intent": "android.content.Intent", "Context": "android.content.Context",
    "Bundle": "android.os.Bundle", "Handler": "android.os.Handler", "Looper": "android.os.Looper",
    "Build": "android.os.Build", "Uri": "android.net.Uri", "Color": "android.graphics.Color",
    "Typeface": "android.graphics.Typeface", "Canvas": "android.graphics.Canvas",
    "Paint": "android.graphics.Paint", "Path": "android.graphics.Path", "Rect": "android.graphics.Rect",
    "RectF": "android.graphics.RectF", "Drawable": "android.graphics.drawable.Drawable",
    "GradientDrawable": "android.graphics.drawable.GradientDrawable",
    "ColorDrawable": "android.graphics.drawable.ColorDrawable",
    "LinearGradient": "android.graphics.LinearGradient", "Shader": "android.graphics.Shader",
    "Spannable": "android.text.Spannable", "SpannableString": "android.text.SpannableString",
    "SpannableStringBuilder": "android.text.SpannableStringBuilder", "Editable": "android.text.Editable",
    "TextWatcher": "android.text.TextWatcher", "InputType": "android.text.InputType",
    "StyleSpan": "android.text.style.StyleSpan", "UnderlineSpan": "android.text.style.UnderlineSpan",
    "BackgroundColorSpan": "android.text.style.BackgroundColorSpan",
    "ForegroundColorSpan": "android.text.style.ForegroundColorSpan",
    "TypedValue": "android.util.TypedValue", "AttributeSet": "android.util.AttributeSet",
    "Log": "android.util.Log", "SharedPreferences": "android.content.SharedPreferences",
    "AppCompatActivity": "androidx.appcompat.app.AppCompatActivity",
    "AppCompatDelegate": "androidx.appcompat.app.AppCompatDelegate",
    "AlertDialog": "androidx.appcompat.app.AlertDialog", "Fragment": "androidx.fragment.app.Fragment",
    "ContextCompat": "androidx.core.content.ContextCompat", "ViewCompat": "androidx.core.view.ViewCompat",
    "WindowCompat": "androidx.core.view.WindowCompat",
    "FileProvider": "androidx.core.content.FileProvider",
    "RecyclerView": "androidx.recyclerview.widget.RecyclerView",
    "LinearLayoutManager": "androidx.recyclerview.widget.LinearLayoutManager",
    "GridLayoutManager": "androidx.recyclerview.widget.GridLayoutManager",
    "TabLayout": "com.google.android.material.tabs.TabLayout",
    "BottomNavigationView": "com.google.android.material.bottomnavigation.BottomNavigationView",
    "BottomSheetDialog": "com.google.android.material.bottomsheet.BottomSheetDialog",
    "MaterialButton": "com.google.android.material.button.MaterialButton",
    "Snackbar": "com.google.android.material.snackbar.Snackbar",
    "ConstraintLayout": "androidx.constraintlayout.widget.ConstraintLayout",
    "Dialog": "android.app.Dialog", "Activity": "android.app.Activity",
    "InputMethodManager": "android.view.inputmethod.InputMethodManager",
    "Locale": "java.util.Locale", "Date": "java.util.Date", "Calendar": "java.util.Calendar",
    "UUID": "java.util.UUID", "SimpleDateFormat": "java.text.SimpleDateFormat",
    "DecimalFormat": "java.text.DecimalFormat", "DecimalFormatSymbols": "java.text.DecimalFormatSymbols",
}

# deklarasi proyek: nama -> set(package)
decl = defaultdict(set)
top_funs = defaultdict(set)   # nama fun top-level -> {(pkg, is_ext)}
for p in kt_files:
    c = code_of[p]
    for m in re.finditer(r"\b(?:class|object|interface|typealias)\s+([A-Z]\w*)", c):
        decl[m.group(1)].add(pkg_of[p])
    for m in re.finditer(r"^(?:internal\s+|public\s+|inline\s+)*fun\s+(?:<[^>]+>\s*)?(?:([\w.<>?]+)\.)?(\w+)\s*\(", c, re.M):
        top_funs[m.group(2)].add((pkg_of[p], bool(m.group(1))))

all_imported = {}
for p in kt_files:
    for k, v in imports_of[p][0].items():
        all_imported.setdefault(k, set()).add(v)

ident_re = re.compile(r"(?<![\w.@])([A-Z][a-z]\w*)\b")
for p in kt_files:
    c = code_of[p]
    imps, wild = imports_of[p]
    pkg = pkg_of[p]
    # tanggalkan baris import/package dari analisis
    body = "\n".join("" if re.match(r"\s*(import|package)\s", ln) else ln for ln in c.split("\n"))
    declared_here = set(re.findall(r"\b(?:class|object|interface|typealias)\s+([A-Z]\w*)", body))
    # parameter tipe generik (mis. <T : Foo>) tidak relevan karena 1 huruf
    seen = {}
    for m in ident_re.finditer(body):
        name = m.group(1)
        if name in seen:
            continue
        seen[name] = body[:m.start()].count("\n") + 1
    for name, line in seen.items():
        if name in KOTLIN_DEFAULT and name in decl and name not in imps and name not in declared_here \
                and pkg not in decl[name]:
            blk(f"Nama '{name}' bentrok dengan java.lang/kotlin; kelas proyek harus di-import "
                f"({sorted(decl[name])[0]}.{name}) di {rel(p)}:{line}")
            continue
        if name in imps or name in declared_here or name in KOTLIN_DEFAULT:
            continue
        # sepaket
        if pkg in decl.get(name, ()):
            continue
        # impor wildcard yang menjangkau kelas ini
        fq_guess = KNOWN_FRAMEWORK.get(name)
        if fq_guess and fq_guess.rsplit(".", 1)[0] in wild:
            continue
        if name in decl:
            blk(f"Import hilang: '{name}' (proyek: {sorted(decl[name])[0]}.{name}) dipakai di {rel(p)}:{line}")
        elif name in KNOWN_FRAMEWORK:
            blk(f"Import hilang: '{name}' (tambah: import {KNOWN_FRAMEWORK[name]}) di {rel(p)}:{line}")
        elif name in all_imported:
            blk(f"Import hilang: '{name}' (diimpor file lain sbg {sorted(all_imported[name])[0]}) di {rel(p)}:{line}")
        else:
            warn(f"Identifier tipe tak terselesaikan (periksa manual): '{name}' di {rel(p)}:{line}")

# fungsi top-level proyek yang dipakai lintas paket tanpa import
for p in kt_files:
    c = code_of[p]
    imps, wild = imports_of[p]
    pkg = pkg_of[p]
    for fname, defs in top_funs.items():
        for dpkg, is_ext in defs:
            if dpkg == pkg:
                continue
            pat = (r"\.%s\s*\(" if is_ext else r"(?<![\w.])%s\s*\(") % re.escape(fname)
            if re.search(pat, c):
                if fname in imps or dpkg in wild:
                    continue
                # nama yang sama mungkin metode lain; tandai sebagai peringatan keras
                warn(f"Fungsi top-level '{dpkg}.{fname}' mungkin dipakai tanpa import di {rel(p)}")

# ----------------------------- 5. R.id vs layout yang di-inflate per file
for p in kt_files:
    c = code_of[p]
    layouts = set(m.group(1) for m in re.finditer(r"R\.layout\.(\w+)", c))
    ids_used = set(m.group(1) for m in re.finditer(r"(?<![\w.])R\.id\.(\w+)", c))
    if not ids_used:
        continue
    avail = set()
    for l in layouts:
        avail |= layout_closure(l)
    # menu ids
    for mname in set(m.group(1) for m in re.finditer(r"R\.menu\.(\w+)", c)):
        mp = os.path.join(RES, "menu", mname + ".xml")
        if os.path.exists(mp):
            avail |= set(re.findall(r"@\+id/(\w+)", open(mp, encoding="utf-8").read()))
    missing = sorted(i for i in ids_used if i not in avail)
    if missing:
        if i := [x for x in missing if x not in id_decl]:
            blk(f"R.id tidak ada di layout manapun: {i} ({rel(p)})")
        others = [x for x in missing if x in id_decl and x not in menu_ids]
        if others:
            warn(f"R.id ada di layout lain tapi bukan layout yang di-inflate file ini "
                 f"({', '.join(sorted(layouts)) or 'tanpa layout'}): {rel(p)} -> {', '.join(others)}")

# -------------------------- 6. custom view/fragment di layout, kelas manifest
class_decl_fq = set()
for p in kt_files:
    for m in re.finditer(r"\b(?:class|object)\s+([A-Z]\w*)", code_of[p]):
        class_decl_fq.add(f"{pkg_of[p]}.{m.group(1)}")
for name, p in layout_files.items():
    txt = open(p, encoding="utf-8").read()
    for m in re.finditer(r"<([a-z][\w]*(?:\.[\w]+)+)[\s/>]", txt):
        tag = m.group(1)
        if tag.startswith(("com.novera.", )):
            if tag not in class_decl_fq:
                blk(f"Custom view tidak ditemukan: <{tag}> di {rel(p)}")
    for m in re.finditer(r'android:name="([\w.]+)"', txt):
        v = m.group(1)
        if v.startswith("com.novera.") and v not in class_decl_fq:
            blk(f"Class fragment tidak ditemukan: {v} di {rel(p)}")
mtxt = open(MANIFEST, encoding="utf-8").read()
for m in re.finditer(r'<(activity|application|service|receiver|provider)[^>]*android:name="(\.?[\w.]+)"', mtxt):
    n = m.group(2)
    fq = "com.novera.app" + n if n.startswith(".") else n
    if fq not in class_decl_fq:
        blk(f"Manifest merujuk class yang tidak ada: {n}")
n_activities = len(re.findall(r"<activity\b", mtxt))

# ------------------------------------------------ 7. keseimbangan kurung
for p in kt_files:
    c = code_of[p]
    for o, cl in ("{}", "()", "[]"):
        if c.count(o) != c.count(cl):
            blk(f"Kurung tidak seimbang '{o}{cl}' ({c.count(o)} vs {c.count(cl)}) di {rel(p)}")

# ------------------------------------------------ 8. warna hex hard-coded
hex_re = re.compile(r"#[0-9A-Fa-f]{6,8}\b|0x[Ff][Ff][0-9A-Fa-f]{6}|Color\.parseColor")
hard = []
for p in kt_files:
    for m in hex_re.finditer(code_of[p]):
        hard.append((rel(p), code_of[p][:m.start()].count("\n") + 1))
for name, p in layout_files.items():
    t = re.sub(r"<!--.*?-->", "", open(p, encoding="utf-8").read(), flags=re.S)
    for m in re.finditer(r'"#[0-9A-Fa-f]{3,8}"', t):
        hard.append((rel(p), t[:m.start()].count("\n") + 1))
if hard:
    warn(f"Warna hex hard-coded di layout/Kotlin: {len(hard)} lokasi, contoh: " +
         "; ".join(f"{f}:{l}" for f, l in hard[:6]))

# ?attr yang bukan atribut proyek (untuk dicek manual)
non_custom = sorted(a for a in attr_refs if norm(a) not in custom_attrs)


# ------------------------------------- 9. anggota objek proyek (Obj.member)
def body_of(code, header_re):
    m = re.search(header_re, code)
    if not m:
        return None
    i = code.find("{", m.end())
    if i < 0:
        return ""
    d, j = 0, i
    while j < len(code):
        if code[j] == "{":
            d += 1
        elif code[j] == "}":
            d -= 1
            if d == 0:
                return code[i + 1:j]
        j += 1
    return code[i + 1:]


singleton_members = {}
for p in kt_files:
    c = code_of[p]
    for m in re.finditer(r"(?<![\w.])object\s+([A-Z]\w*)\b", c):
        name = m.group(1)
        b = body_of(c[m.start():], r"object\s+" + name + r"\b")
        if b is None:
            continue
        mem = set(re.findall(r"\bfun\s+(?:<[^>]+>\s*)?(?:[\w.<>?]+\.)?(\w+)\s*\(", b))
        mem |= set(re.findall(r"\b(?:val|var)\s+(?:[\w.<>?]+\.)?(\w+)\b", b))
        mem |= set(re.findall(r"\b(?:class|object|interface)\s+([A-Z]\w*)", b))
        singleton_members[name] = mem
for p in kt_files:
    c = code_of[p]
    for obj, mem in singleton_members.items():
        for m in re.finditer(r"(?<![\w.])" + obj + r"\.(\w+)", c):
            if m.group(1) not in mem and m.group(1) not in ("INSTANCE",):
                line = c[:m.start()].count("\n") + 1
                blk(f"Anggota tidak ada: {obj}.{m.group(1)} di {rel(p)}:{line}")

# ------------------------- 10. pemanggilan fungsi tanpa penerima yang tak dikenal
KW = set("if for while when catch return fun super this constructor init else try throw do in is as".split())
STD = set("""
listOf mutableListOf emptyList arrayListOf mapOf mutableMapOf emptyMap setOf mutableSetOf emptySet
arrayOf intArrayOf booleanArrayOf floatArrayOf charArrayOf run let apply also with repeat maxOf minOf
println print require check requireNotNull checkNotNull error lazy buildString to listOfNotNull lazyOf
mapOfNotNull sequenceOf generateSequence setOf pairOf assert TODO synchronized runCatching use
getString getColor getDrawable getSystemService getSharedPreferences startActivity startActivityForResult
finish findViewById setContentView runOnUiThread onBackPressed getIntent getResources getTheme
getApplicationContext getAssets getPackageName getText obtainStyledAttributes setResult overridePendingTransition
requireActivity requireContext requireView getActivity getContext setTheme isFinishing recreate
getLayoutInflater getWindow getSupportFragmentManager getOnBackPressedDispatcher
""".split())
declared_funs = set()
for p in kt_files:
    declared_funs |= set(re.findall(r"\bfun\s+(?:<[^>]+>\s*)?(?:[\w.<>?]+\.)?(\w+)\s*\(", code_of[p]))
call_re = re.compile(r"(?<![\w.@])([a-z]\w*)\s*(?:\(|\s*\{)")
unknown_calls = defaultdict(list)
for p in kt_files:
    c = code_of[p]
    local = set(re.findall(r"\b(?:val|var)\s+([a-z]\w*)\b", c))   # lambdas/fungsi lokal bertipe fungsi
    local |= set(re.findall(r"[(,]\s*([a-z]\w*)\s*:\s*\(", c))      # parameter bertipe fungsi
    for m in re.finditer(r"(?<![\w.@])([a-z]\w*)\s*\(", c):
        n = m.group(1)
        if n in KW or n in STD or n in declared_funs or n in local:
            continue
        line = c[:m.start()].count("\n") + 1
        unknown_calls[n].append(f"{os.path.basename(p)}:{line}")
if unknown_calls:
    warn("Pemanggilan fungsi tak terdefinisi di proyek (kemungkinan anggota Android/Kotlin; cek manual): " +
         "; ".join(f"{k}@{v[0]}" for k, v in sorted(unknown_calls.items())))


# ----------- 11. tipe findViewById<T>(R.id.x) vs tag XML (ClassCastException runtime)
PARENT = {
    "Button": "TextView", "EditText": "TextView", "ImageButton": "ImageView", "MaterialButton": "Button",
    "CompoundButton": "Button", "MaterialSwitch": "CompoundButton", "CheckBox": "CompoundButton",
    "RadioButton": "CompoundButton", "Switch": "CompoundButton", "SeekBar": "ProgressBar",
    "ProgressBar": "View", "ImageView": "View", "TextView": "View", "Space": "View", "ViewGroup": "View",
    "LinearLayout": "ViewGroup", "FrameLayout": "ViewGroup", "RelativeLayout": "ViewGroup",
    "ConstraintLayout": "ViewGroup", "RecyclerView": "ViewGroup", "ScrollView": "FrameLayout",
    "HorizontalScrollView": "FrameLayout", "NestedScrollView": "FrameLayout", "CardView": "FrameLayout",
    "MaterialCardView": "CardView", "ViewFlipper": "FrameLayout", "BottomNavigationView": "FrameLayout",
    "TabLayout": "HorizontalScrollView", "Spinner": "ViewGroup", "TextInputLayout": "LinearLayout",
}
# kelas custom proyek: nama -> superclass sederhana
for _p in kt_files:
    for _m in re.finditer(r"\bclass\s+([A-Z]\w*)\s*(?:\([^)]*\))?\s*:\s*([A-Z]\w*)", code_of[_p]):
        PARENT.setdefault(_m.group(1), _m.group(2))


def is_a(child, target):
    seen = set()
    while child and child not in seen:
        if child == target:
            return True
        seen.add(child)
        child = PARENT.get(child)
    return False


id_tags = defaultdict(lambda: defaultdict(set))  # layout -> id -> {tag}
for lname, lp in layout_files.items():
    try:
        root = ET.parse(lp).getroot()
    except ET.ParseError:
        continue
    for el in root.iter():
        rid = el.get("{http://schemas.android.com/apk/res/android}id")
        if rid and rid.startswith("@+id/"):
            id_tags[lname][rid[5:]].add(el.tag.split(".")[-1])


def tags_for(layouts, idn):
    out = set()
    stack, seen = list(layouts), set()
    while stack:
        l = stack.pop()
        if l in seen:
            continue
        seen.add(l)
        out |= id_tags.get(l, {}).get(idn, set())
        stack.extend(layout_includes.get(l, ()))
    return out


fv_re = re.compile(r"findViewById<\s*([\w.]+)\s*>\(\s*R\.id\.(\w+)\s*\)")
for p in kt_files:
    c = code_of[p]
    layouts = set(m.group(1) for m in re.finditer(r"R\.layout\.(\w+)", c))
    for m in fv_re.finditer(c):
        want, idn = m.group(1).split(".")[-1], m.group(2)
        tags = tags_for(layouts, idn)
        if not tags or "include" in tags:
            continue  # tidak ada di layout file ini (dilaporkan pemeriksaan R.id) / <include> = tipe root tak diketahui
        if not any(is_a(t, want) for t in tags):
            line = c[:m.start()].count("\n") + 1
            blk(f"Tipe tidak cocok: findViewById<{want}>(R.id.{idn}) tapi XML = {sorted(tags)} ({rel(p)}:{line}) -> ClassCastException")

# ------------- 12. jumlah argumen pemanggilan fungsi proyek (objek singleton + top-level)
def match_paren(c, i):
    d = 0
    for j in range(i, len(c)):
        if c[j] == "(":
            d += 1
        elif c[j] == ")":
            d -= 1
            if d == 0:
                return j
    return -1


def split_args(sx, generics):
    parts, depth, cur, i = [], 0, [], 0
    while i < len(sx):
        ch = sx[i]
        if ch in "([{":
            depth += 1
        elif ch in ")]}" :
            depth -= 1
        elif generics and ch == "<":
            depth += 1
        elif generics and ch == ">" and (i == 0 or sx[i - 1] != "-"):
            depth -= 1
        if ch == "," and depth == 0:
            parts.append("".join(cur))
            cur = []
        else:
            cur.append(ch)
        i += 1
    tail = "".join(cur)
    if tail.strip():
        parts.append(tail)
    return [x.strip() for x in parts]


def parse_sig(c, name_pos_end):
    # name_pos_end = indeks '(' pembuka parameter
    e = match_paren(c, name_pos_end)
    if e < 0:
        return None
    params = []
    for part in split_args(c[name_pos_end + 1:e], True):
        vararg = part.startswith("vararg ") or " vararg " in part
        t = re.sub(r"^(?:(?:private|public|internal|protected|override|vararg|noinline|crossinline)\s+)*(?:(?:val|var)\s+)?", "", part)
        nm = re.match(r"(\w+)\s*:", t)
        _ptype = re.split(r"\s=\s", t.split(":", 1)[1].strip(), 1)[0] if ":" in t else ""
        params.append((nm.group(1) if nm else "?", "=" in re.sub(r"->", "", t.split(":", 1)[-1]) and
                       re.search(r"(?<![=!<>])=(?!=)", t) is not None, vararg, _ptype))
    return params


sigs = defaultdict(list)  # (owner, name) -> [params]
for p in kt_files:
    c = code_of[p]
    for om in re.finditer(r"(?<![\w.])object\s+([A-Z]\w*)\b", c):
        owner = om.group(1)
        b0 = c.find("{", om.end())
        b = body_of(c[om.start():], r"object\s+" + owner + r"\b") or ""
        for fm in re.finditer(r"\bfun\s+(?:<[^>]+>\s*)?(?:[\w.<>?]+\.)?(\w+)\s*\(", b):
            ps = parse_sig(b, fm.end() - 1)
            if ps is not None:
                sigs[(owner, fm.group(1))].append(ps)
    for fm in re.finditer(r"^fun\s+(?:<[^>]+>\s*)?(?:([\w.<>?]+)\.)?(\w+)\s*\(", c, re.M):
        ps = parse_sig(c, fm.end() - 1)
        if ps is not None:
            owner = "<ext>" if fm.group(1) else "<top>"
            if fm.group(1):
                pass
            sigs[(owner, fm.group(2))].append(ps)


def check_call(p, c, owner, name, argstart):
    e = match_paren(c, argstart)
    if e < 0:
        return
    args = split_args(c[argstart + 1:e], False)
    rest = c[e + 1:e + 40].lstrip()
    trailing = 1 if rest.startswith("{") else 0
    named = [re.match(r"(\w+)\s*=(?!=)", a).group(1) for a in args if re.match(r"(\w+)\s*=(?!=)", a)]
    positional = len(args) - len(named)
    line = c[:argstart].count("\n") + 1
    ok = False
    reasons = []
    for ps in sigs[(owner, name)]:
        total = len(ps)
        has_var = any(q[2] for q in ps)
        names = [q[0] for q in ps]
        supplied_pos = positional + trailing
        if not has_var and supplied_pos > total:
            reasons.append(f"terlalu banyak argumen ({supplied_pos}>{total})")
            continue
        bad = [n for n in named if n not in names]
        if bad:
            reasons.append(f"nama argumen tak dikenal {bad}")
            continue
        if trailing and ps and "->" not in ps[-1][3]:
            reasons.append(f"trailing lambda terikat ke parameter terakhir '{ps[-1][0]}' bertipe non-fungsi ({ps[-1][3]})")
            continue
        # trailing lambda selalu terikat ke parameter TERAKHIR; argumen posisi mengisi dari depan
        covered = set(names[:positional]) | set(named)
        if trailing and names:
            covered.add(names[-1])
        missing = [q[0] for q in ps if not q[1] and not q[2] and q[0] not in covered]
        if missing:
            reasons.append(f"argumen wajib belum diisi {missing}")
            continue
        ok = True
        break
    if not ok and reasons:
        blk(f"Jumlah/nama argumen tidak cocok: {owner}.{name} di {rel(p)}:{line} -> {reasons[0]}")


for p in kt_files:
    c = code_of[p]
    for (owner, name), _ in list(sigs.items()):
        if owner in ("<top>", "<ext>"):
            pat = (r"(?<![\w.])%s\s*\(" if owner == "<top>" else r"\.%s\s*\(") % re.escape(name)
            for m in re.finditer(pat, c):
                if re.search(r"\bfun\s+(?:[\w.<>?]+\.)?%s\s*$" % re.escape(name), c[max(0, m.start() - 60):m.start() + len(name) + 1]):
                    continue
                check_call(p, c, owner, name, m.end() - 1)
        else:
            for m in re.finditer(r"(?<![\w.])%s\.%s\s*\(" % (owner, re.escape(name)), c):
                check_call(p, c, owner, name, m.end() - 1)


# ------------------------------------------ 13/14. style & atribut XML ala AAPT2
ANDROID_ATTR_OK = set("""
allowBackup angle background centerColor checked clickable clipToPadding color colorBackground configChanges
// audit pra-rilis: backup ketat + hanya HTTPS
dataExtractionRules fullBackupContent usesCleartextTraffic networkSecurityConfig
contentDescription dashGap dashWidth drawable drawableEnd drawablePadding drawableStart drawableTint elevation
ellipsize endColor exported fillColor fillViewport fitsSystemWindows focusable fontFamily foreground gravity height hint icon id
imeOptions inputType insetBottom insetTop label layout_gravity layout_height layout_margin layout_marginBottom
layout_marginEnd layout_marginLeft layout_marginRight layout_marginTop layout_weight layout_width letterSpacing
lineHeight lineSpacingExtra max maxLines maxSdkVersion min minHeight minLines name navigationBarColor orientation padding thumb thumbOffset
paddingBottom paddingLeft paddingRight paddingTop paddingStart paddingEnd pathData foregroundServiceType progress progressDrawable radius roundIcon scaleX scaleY
screenOrientation scrollbars shape src startColor stateListAnimator state_checked state_focused state_selected
statusBarColor strokeColor strokeLineCap strokeLineJoin strokeWidth supportsRtl text textAllCaps textColor
textColorHint textColorPrimary textColorSecondary textSize textStyle theme tint title topLeftRadius topRightRadius
translateX translateY viewportHeight viewportWidth visibility width windowBackground windowLightStatusBar
windowSoftInputMode alpha importantForAccessibility
// v0.9.29: atribut framework sah yang dipakai layout M3 (dokumentasi resmi R.attr):
// singleLine, baselineAligned, layout_marginStart, clipToOutline, marqueeRepeatLimit,
// state_pressed, dan tiga atribut transisi window pada style MusicBase.
singleLine baselineAligned layout_marginStart clipToOutline marqueeRepeatLimit state_pressed
// v0.9.30: tint ProgressBar indeterminate (R.attr.indeterminateTint, API 21+).
indeterminateTint
windowContentTransitions windowAllowEnterTransitionOverlap windowAllowReturnTransitionOverlap
// v0.9.32: tag (R.attr.tag, API 1) + animasi popup window (android.R.attr.windowEnterAnimation/
// windowExitAnimation, dipakai style M3SourcePopup untuk dropdown pemilih sumber Telusuri).
tag windowEnterAnimation windowExitAnimation
// v0.9.16: atribut transisi fragment (android:fromYDelta/toYDelta) + scroll (android:overScrollMode)
// — dokumentasi resmi developer.android.com/reference/android/R.attr
fromYDelta toYDelta overScrollMode
// v0.9.34: animasi geser horizontal story Recap (android:fromXDelta/toXDelta — R.attr, API 1)
fromXDelta toXDelta
// v0.9.12 M3 Expressive: transisi antar Activity + shared element (dokumentasi resmi
// developer.android.com/reference/android/R.attr — windowAnimationStyle & turunannya)
windowAnimationStyle windowActivityTransitions
activityOpenEnterAnimation activityOpenExitAnimation activityCloseEnterAnimation activityCloseExitAnimation
taskOpenEnterAnimation taskOpenExitAnimation taskCloseEnterAnimation taskCloseExitAnimation
// v0.9.12: shared element transisi sampul mini player -> Now Playing (API 21+)
transitionName
// anim XML tween standar (dokumentasi resmi resources/animation)
duration interpolator fromAlpha toAlpha fromXScale toXScale fromYScale toYScale pivotX pivotY shareInterpolator
repeatCount repeatMode zAdjustment detachWallpaper startOffset
// gradien & tipografi splash (API 1+, terdokumentasi resmi)
type centerX centerY gradientRadius scaleType includeFontPadding shadowColor shadowDx shadowDy shadowRadius rotation angle
# provider pembaruan otomatis (v0.9.9, API resmi: <provider> & <meta-data>)
authorities grantUriPermissions resource
""".split())
APP_ATTR_OK = set("""
backgroundTint bottomSheetDialogTheme bottomSheetStyle buttonBarNegativeButtonStyle buttonBarPositiveButtonStyle
cardBackgroundColor cardCornerRadius cardElevation colorError colorOnPrimary colorOnPrimaryContainer
colorOnSecondary colorOnSurface colorOnSurfaceVariant colorOutline colorPrimary colorPrimaryContainer
colorSecondary colorSurface colorSurfaceVariant contentPadding cornerSize cornerSizeBottomLeft cornerSizeBottomRight
cornerSizeTopLeft cornerSizeTopRight elevation fontFamily itemActiveIndicatorStyle itemIconTint itemTextColor
labelVisibilityMode materialAlertDialogTheme menu shapeAppearance shapeAppearanceCornerLarge strokeColor
strokeWidth tabBackground tabGravity tabIndicatorColor tabIndicatorHeight tabMode tabRippleColor
tabSelectedTextColor tabTextAppearance tabTextColor thumbTint tint trackTint
// AndroidX SplashScreen API (androidx.core:core-splashscreen 1.0.1)
windowSplashScreenBackground windowSplashScreenAnimatedIcon windowSplashScreenAnimationDuration
postSplashScreenTheme
""".split())
WRONG_ATTR = {
    "cornerTopLeftSize": "cornerSizeTopLeft", "cornerTopRightSize": "cornerSizeTopRight",
    "cornerBottomLeftSize": "cornerSizeBottomLeft", "cornerBottomRightSize": "cornerSizeBottomRight",
    "cardStrokeWidth": "strokeWidth", "cardStrokeColor": "strokeColor",
}
_GRAV = set("top bottom left right center_vertical fill_vertical center_horizontal fill_horizontal center fill "
            "clip_vertical clip_horizontal start end".split())
ENUM_ATTR = {   # nilai wajib simbolik (AAPT2: "'1' is incompatible with attribute ... enum")
    "labelVisibilityMode": ({"auto", "selected", "labeled", "unlabeled"}, False),
    "tabMode": ({"scrollable", "fixed", "auto"}, False),
    "tabGravity": ({"fill", "center", "start"}, False),
    "android:orientation": ({"horizontal", "vertical"}, False),
    "android:visibility": ({"visible", "invisible", "gone"}, False),
    "android:shape": ({"rectangle", "oval", "line", "ring"}, False),
    "android:ellipsize": ({"none", "start", "middle", "end", "marquee"}, False),
    "android:strokeLineCap": ({"butt", "round", "square"}, False),
    "android:strokeLineJoin": ({"miter", "round", "bevel"}, False),
    "android:scrollbars": ({"none", "horizontal", "vertical"}, True),
    "android:gravity": (_GRAV, True), "android:layout_gravity": (_GRAV, True),
    "android:textStyle": ({"normal", "bold", "italic"}, True),
}
_DIM = re.compile(r"^-?\d+(\.\d+)?(dp|dip|sp|px|pt|mm|in)$")
DIM_ATTR = set("""android:padding android:paddingTop android:paddingBottom android:paddingLeft android:paddingRight
android:layout_margin android:layout_marginTop android:layout_marginBottom android:layout_marginLeft
android:layout_marginRight android:layout_marginEnd android:textSize android:minHeight android:radius
android:elevation android:lineSpacingExtra android:drawablePadding android:dashGap android:dashWidth
android:topLeftRadius android:topRightRadius android:insetTop android:insetBottom android:lineHeight
android:width android:height tabIndicatorHeight elevation contentPadding cardCornerRadius cardElevation
strokeWidth""".split())
_COLOR = re.compile(r"^#([0-9a-fA-F]{3,4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")
COLOR_ATTR = set("android:color android:startColor android:endColor android:centerColor android:fillColor "
                 "android:strokeColor android:textColor android:shadowColor".split())
LIB_PARENT = ("Theme.Material", "ThemeOverlay.Material", "Widget.Material", "Widget.AppCompat",
              "TextAppearance.Material", "TextAppearance.AppCompat", "ShapeAppearance.Material", "android:",
              "Theme.AppCompat", "ThemeOverlay.AppCompat", "Theme.SplashScreen")


def check_attr(where, key, value):
    """key = 'android:foo' atau 'foo'; value = literal"""
    short = key.split(":", 1)[1] if key.startswith("android:") else key
    known = ANDROID_ATTR_OK if key.startswith("android:") else APP_ATTR_OK
    if short in WRONG_ATTR and not key.startswith("android:"):
        blk(f"Atribut salah '{key}' di {where} -> gunakan '{WRONG_ATTR[short]}'")
        return
    if short not in known and not short.startswith("layout_constraint"):
        blk(f"Atribut tidak ada di daftar terverifikasi '{key}' di {where} (cek dokumentasi resmi lalu tambahkan ke daftar)")
        return
    if value.startswith(("@", "?")):
        return
    if key in ENUM_ATTR:
        allowed, flags = ENUM_ATTR[key]
        toks = value.split("|") if flags else [value]
        bad = [t for t in toks if t not in allowed]
        if bad:
            blk(f"Nilai enum/flag tidak valid {key}=\"{value}\" di {where} (harus simbolik: {sorted(allowed)[:6]}...)")
    elif key in DIM_ATTR:
        if key in ("android:width", "android:height") and False:
            pass
        elif not (_DIM.match(value) or (key == "cornerSize" and value.endswith("%"))):
            if not (key in ("android:layout_width", "android:layout_height") and value in
                    ("match_parent", "wrap_content", "fill_parent")):
                blk(f"Nilai dimensi tidak valid {key}=\"{value}\" di {where} (butuh satuan dp/sp/px)")
    elif key in COLOR_ATTR and not _COLOR.match(value):
        blk(f"Nilai warna tidak valid {key}=\"{value}\" di {where}")


# 13) <style> di values*/
styles_raw = {}
for d in sorted(os.listdir(RES)):
    if not d.startswith("values"):
        continue
    for f in sorted(os.listdir(os.path.join(RES, d))):
        if not f.endswith(".xml"):
            continue
        fp = os.path.join(RES, d, f)
        try:
            root = ET.parse(fp).getroot()
        except ET.ParseError:
            continue
        for st in root.findall("style"):
            styles_raw[st.get("name")] = (st, fp)
lib_parents_used = set()
for name, (st, fp) in styles_raw.items():
    where = f"{rel(fp)} style '{name}'"
    parent = st.get("parent")
    if parent is None and "." in name:
        pref = name.rsplit(".", 1)[0]
        if pref not in styles_raw:
            blk(f"Induk implisit tidak ada: style '{name}' -> '{pref}' ({rel(fp)}). "
                f"AAPT2: \"style/{pref} not found\". Beri parent eksplisit atau definisikan '{pref}'.")
    elif parent:
        if parent not in styles_raw and not parent.startswith(LIB_PARENT):
            blk(f"Parent tidak ditemukan: style '{name}' parent='{parent}' ({rel(fp)})")
        elif parent.startswith(LIB_PARENT):
            lib_parents_used.add(parent)
    for it in st.findall("item"):
        nm = it.get("name") or ""
        check_attr(where, nm, (it.text or "").strip())

# 14) atribut di layout / drawable / menu / color / mipmap / manifest
A_NS = "{http://schemas.android.com/apk/res/android}"
R_NS = "{http://schemas.android.com/apk/res-auto}"
scan = []
for d in sorted(os.listdir(RES)):
    if d.split("-")[0] in ("layout", "drawable", "menu", "color", "mipmap", "xml", "anim"):
        scan += [os.path.join(RES, d, f) for f in sorted(os.listdir(os.path.join(RES, d))) if f.endswith(".xml")]
scan.append(MANIFEST)
for fp in scan:
    try:
        root = ET.parse(fp).getroot()
    except ET.ParseError:
        continue
    for el in root.iter():
        for k, v in el.attrib.items():
            if k.startswith(A_NS):
                check_attr(rel(fp), "android:" + k[len(A_NS):], v)
            elif k.startswith(R_NS):
                check_attr(rel(fp), k[len(R_NS):], v)


# ------------------ 15. lint-fatal & crash inflate: id ganda, ukuran hilang, ResourceAsColor
_styles_with_size = set()
for _n, (_st, _fp) in styles_raw.items():
    _names = {(_i.get("name") or "") for _i in _st.findall("item")}
    if "android:layout_width" in _names and "android:layout_height" in _names:
        _styles_with_size.add(_n)
for lname, lp in sorted(layout_files.items()):
    try:
        lroot = ET.parse(lp).getroot()
    except ET.ParseError:
        continue
    seen_ids = defaultdict(int)
    for el in lroot.iter():
        rid = el.get(A_NS + "id")
        if rid and rid.startswith("@+id/"):
            seen_ids[rid] += 1
        tag = el.tag.split(".")[-1]
        if tag in ("merge", "requestFocus", "tag", "item", "include"):
            continue
        sty = (el.get("style") or "").replace("@style/", "")
        if sty in _styles_with_size:
            continue
        if el.get(A_NS + "layout_width") is None or el.get(A_NS + "layout_height") is None:
            blk(f"layout_width/height hilang pada <{tag}> id={rid} di {rel(lp)} (InflateException saat runtime)")
    for k, n in seen_ids.items():
        if n > 1:
            blk(f"Id ganda {k} x{n} dalam satu layout: {rel(lp)} (lint DuplicateIds = Fatal)")
_color_setters = re.compile(
    r"(setTextColor|setBackgroundColor|setColorFilter|setHintTextColor|setCardBackgroundColor|setStrokeColor|setTint)"
    r"\(\s*R\.color\.|\.color\s*=\s*R\.color\.")
for p in kt_files:
    for m in _color_setters.finditer(code_of[p]):
        blk(f"R.color dipakai sebagai warna langsung (ResourceAsColor): {rel(p)}:{code_of[p][:m.start()].count(chr(10)) + 1}")


# ------------------ 16. jumlah/nama argumen konstruktor kelas non-data (adapter dll)
_cls_names = {}
for _p in kt_files:
    _c = code_of[_p]
    for _m in re.finditer(r"(?<![\w.])class\s+(\w+)\s*(?:<[^>]*>)?\s*(?:@\w+\s+)?(?:constructor\s*)?\(", _c):
        if re.search(r"data\s+$", _c[max(0, _m.start() - 6):_m.start()]):
            continue
        _ps = parse_sig(_c, _m.end() - 1)
        if _ps is not None and _m.group(1) not in _cls_names:
            sigs[("<cls>", _m.group(1))].append(_ps)
            _cls_names[_m.group(1)] = len(_ps)
for _p in kt_files:
    _c = code_of[_p]
    for _name in _cls_names:
        for _m in re.finditer(r"(?<![\w.])%s\s*\(" % _name, _c):
            if re.search(r"(class|object)\s+$", _c[max(0, _m.start() - 8):_m.start()]):
                continue
            check_call(_p, _c, "<cls>", _name, _m.end() - 1)


# --------- 17. kelas error yang ditemukan compiler asli (CI run #2): lihat docs/ENGINEERING_HANDOFF.md
def _close_brace(c, i):
    d = 0
    for j in range(i, len(c)):
        d += (c[j] == "{") - (c[j] == "}")
        if d == 0:
            return j
    return len(c) - 1


_models = "Series|Volume|Season|Arc|Chapter|Character|VolumeChar|WorldEntry|TimelineEvent|Note|ActivityItem|CharVersion"
_RV_OK = set("Adapter ViewHolder LayoutManager ItemDecoration State Recycler LayoutParams OnScrollListener ItemAnimator "
             "RecycledViewPool SmoothScroller OnItemTouchListener AdapterDataObserver ViewCacheExtension NO_POSITION "
             "NO_ID SCROLL_STATE_IDLE SCROLL_STATE_DRAGGING SCROLL_STATE_SETTLING HORIZONTAL VERTICAL".split())
for _p in kt_files:
    _c = code_of[_p]
    _w = rel(_p)
    # (a) parameter bertipe fungsi NULLABLE dipanggil langsung di dalam lambda listener -> gunakan ?.invoke()
    #     (dibatasi ke badan fungsi/kelas yang mendeklarasikan parameter itu; nama sama di kelas lain tidak dihitung)
    _nf = re.compile(r"\b(\w+)\s*:\s*\(\s*\([^()]*\)\s*->\s*[\w<>?.,\s]+\)\s*\?")
    for _d in re.finditer(r"\b(class|fun)\s+(?:<[^>]*>\s*)?(?:[\w.<>?]+\.)?(\w+)\s*\(", _c):
        _pe = match_paren(_c, _d.end() - 1)
        if _pe < 0:
            continue
        _names = set(m.group(1) for m in _nf.finditer(_c[_d.end():_pe]))
        if not _names:
            continue
        _bi = _c.find("{", _pe)
        if _bi < 0 or re.search(r"\b(fun|class|object|val|var)\b", _c[_pe + 1:_bi]) or \
                (_d.group(1) == "fun" and "=" in _c[_pe + 1:_bi]):
            continue
        _body = _c[_bi:_close_brace(_c, _bi)]
        for _n in _names:
            for _mm in re.finditer(r"set\w+Listener\s*\{[^{}]*?(?<![\w.?])%s\s*\(" % re.escape(_n), _body):
                blk(f"Fungsi nullable '{_n}' dipanggil langsung di dalam lambda listener: {_w}:"
                    f"{_c[:_bi + _mm.start()].count(chr(10)) + 1} (K1: 'use explicit ?.invoke()') -> {_n}?.invoke(...)")
    # (b) minHeight/minWidth hanya ada pada TextView/Button/EditText, bukan layout/ImageView/View
    for _m in re.finditer(r"\b(LinearLayout|FrameLayout|RelativeLayout|ScrollView|HorizontalScrollView|ImageView|ImageButton|View)\s*\([^()]*\)\s*\.apply\s*\{", _c):
        _s0 = _m.end() - 1
        _blk = _c[_s0:_close_brace(_c, _s0)]
        for _mm in re.finditer(r"(?<![\w.])(minHeight|minWidth)\s*=", _blk):
            blk(f"'{_mm.group(1)}' tidak ada pada {_m.group(1)} (hanya TextView): {_w}:{_c[:_s0 + _mm.start()].count(chr(10)) + 1} "
                f"-> minimum{_mm.group(1)[3:]}")
    # (c) x = x di dalam apply{}: parameter fungsi menimpa properti receiver -> 'Val cannot be reassigned'
    for _m in re.finditer(r"(?<![\w.=!<>])(\w+)\s*=(?!=)\s*\1\s*(?=;|\n|\})", _c):
        blk(f"Penugasan diri '{_m.group(1)} = {_m.group(1)}': {_w}:{_c[:_m.start()].count(chr(10)) + 1} -> this.{_m.group(1)} = {_m.group(1)}")
    # (d) anggota RecyclerView yang tidak ada (mis. RecyclerView.VH)
    for _m in re.finditer(r"\bRecyclerView\.(\w+)", _c):
        if _m.group(1) not in _RV_OK and not _c[max(0, _m.start() - 1):_m.start()] == ".":
            blk(f"RecyclerView.{_m.group(1)} tidak ada: {_w}:{_c[:_m.start()].count(chr(10)) + 1}")
    # (e) callback (String) -> Unit yang meneruskan parameter String ke fungsi lokal ber-parameter model
    _local_models = dict(re.findall(r"\bfun\s+(\w+)\s*\(\s*\w+\s*:\s*(%s)\s*\)" % _models, _c))
    for _m in re.finditer(r"(?:\)\s*|\bon\w+\s*=\s*)\{\s*(\w+)\s*->\s*(\w+)\(\s*\1\s*\)\s*\}", _c):
        if _m.group(2) in _local_models and re.search(r"Adapter\s*\(", _c[max(0, _m.start() - 160):_m.start() + 2]):
            blk(f"Callback adapter memberi String (id) tetapi {_m.group(2)}() meminta {_local_models[_m.group(2)]}: "
                f"{_w}:{_c[:_m.start()].count(chr(10)) + 1} -> cari entitas dari id dulu")

# (f) pemanggilan polos 'nama(...)' padahal 'nama' hanya fungsi EXTENSION (mis. dp(36, ctx) padahal Int.dp(ctx))
_ext_names = {n for n, defs in top_funs.items() if any(e for _, e in defs)}
for _p in kt_files:
    _c = code_of[_p]
    _supers = re.findall(r"\bclass\s+\w+[^{]*?:\s*([\w.]+)", _c)
    if any(_x.split(".")[-1] in decl for _x in _supers):
        continue            # mewarisi kelas proyek: fungsi polos bisa berasal dari superclass
    _own = set(re.findall(r"\bfun\s+(?:<[^>]+>\s*)?(\w+)\s*\(", _c))
    for _n in sorted(_ext_names - _own):
        for _m in re.finditer(r"(?<![\w.])%s\s*\(" % re.escape(_n), _c):
            blk(f"Pemanggilan polos '{_n}(...)' padahal hanya ada extension {_n}() pada suatu receiver: "
                f"{rel(_p)}:{_c[:_m.start()].count(chr(10)) + 1} -> gunakan nilai.{_n}(...)")

# ----- 18/19. crash RUNTIME yang lolos kompilasi (ditemukan lewat crash nyata di perangkat: lihat handoff bagian 3B)
# parent tag untuk tiap id (untuk memeriksa LayoutParams)
id_parent = defaultdict(lambda: defaultdict(set))
for _ln, _lp in layout_files.items():
    try:
        _lr = ET.parse(_lp).getroot()
    except ET.ParseError:
        continue
    def _walk_parent(el, parent, _ln=_ln):
        rid = el.get(A_NS + "id")
        if rid and rid.startswith("@+id/") and parent is not None:
            id_parent[_ln][rid[5:]].add(parent.tag.split(".")[-1])
        for ch in el:
            _walk_parent(ch, el)
    _walk_parent(_lr, None)


def _class_bodies(c):
    """(nama, badan) untuk deklarasi class/object tingkat atas (kolom 0)."""
    out = []
    for m in re.finditer(r"(?m)^(?:(?:private|internal|public|open|abstract|data|sealed|enum)\s+)*(?:class|object)\s+(\w+)", c):
        i = m.end()
        j = i
        while j < len(c):
            ch = c[j]
            if ch == "(":
                k = match_paren(c, j)
                if k < 0:
                    break
                j = k + 1
                continue
            if ch == "{":
                out.append((m.group(1), c[j:_close_brace(c, j)]))
                break
            if ch == "\n" and re.match(r"\n(?:class|object|fun|val|var|private|internal|data|enum|import|package|/)", c[j:j + 12]):
                break               # deklarasi tanpa badan
            j += 1
    return out


for _p in kt_files:
    _c = code_of[_p]
    _w = rel(_p)
    # (18) id harus ada pada layout yang di-inflate OLEH KELAS YANG SAMA (bukan sekadar layout mana pun di file itu)
    for _name, _body in _class_bodies(_c):
        _layouts = set(re.findall(r"R\.layout\.(\w+)", _body))
        # Hanya id yang benar-benar DILIHUP (findViewById / requireViewById) yang wajib
        # ada di layout ter-inflate. R.id di setTag/getTag adalah KUNCI TAG sembarangan
        # (wajib resource id, bukan referensi view) — v0.9.12 Motion FX memakainya.
        _lookup = re.findall(
            r"(?:(?:findViewById|requireViewById)<[\w.?<>\

]+>|findViewById)\s*\(\s*R\.id\.(\w+)", _body)
        _ids = set(re.findall(r"(?<![\w.])R\.id\.(\w+)", _body))
        _tag_keys = set(re.findall(r"(?:setTag|getTag)\s*\(\s*R\.id\.(\w+)", _body))
        _ids -= _tag_keys
        _ids |= set(_lookup)
        if not _layouts or not _ids:
            continue
        _avail = set()
        for _l in _layouts:
            _avail |= layout_closure(_l)
        _miss = sorted(i for i in _ids if i not in _avail and i not in menu_ids and i in id_decl)
        if _miss:
            blk(f"Kelas {_name} memakai R.id yang tidak ada di layout yang di-inflate kelas itu "
                f"({', '.join(sorted(_layouts))}): {', '.join(_miss)} ({_w}) -> NPE/crash runtime")
    # (19a) view.layoutParams = X.LayoutParams(...) harus cocok dengan jenis INDUK view itu di XML
    _lay_file = set(re.findall(r"R\.layout\.(\w+)", _c))
    for _m in re.finditer(r"findViewById<[\w.]+>\(\s*R\.id\.(\w+)\s*\)\s*\??\.layoutParams\s*=\s*(\w+)\.LayoutParams", _c):
        _par = set()
        for _l in _lay_file:
            _par |= id_parent.get(_l, {}).get(_m.group(1), set())
        _bad = sorted(t for t in _par if t != "include" and not is_a(t, _m.group(2)))
        if _bad:
            blk(f"{_m.group(2)}.LayoutParams dipasang ke view '{_m.group(1)}' yang induknya {_bad} di XML: {_w}:"
                f"{_c[:_m.start()].count(chr(10)) + 1} -> ClassCastException saat induk mengukur anak")
    # (19b) container.addView(child, X.LayoutParams(...)): jenis container (dibuat di kode / dari XML) harus cocok
    for _m in re.finditer(r"(?m)^[^\n]*?(\w+)\.addView\([^\n]*?\b(LinearLayout|FrameLayout|RelativeLayout|ConstraintLayout)\.LayoutParams\(", _c):
        _d = re.search(r"\b(?:val|var)\s+%s\s*(?::[^=\n]+)?=\s*([^\n]+)" % re.escape(_m.group(1)), _c)
        if not _d:
            continue
        _ctor = re.match(r"(?:android\.widget\.)?(\w+)\s*\(", _d.group(1))
        _fv = re.match(r"(?:\w+\.)?findViewById<[\w.]+>\(\s*R\.id\.(\w+)", _d.group(1))
        if _fv:
            _types = tags_for(_lay_file, _fv.group(1))
        elif _ctor and _ctor.group(1) in PARENT:
            _types = {_ctor.group(1)}
        else:
            continue
        _bad = sorted(t for t in _types if t != "include" and not is_a(t, _m.group(2)))
        if _bad:
            blk(f"{_m.group(2)}.LayoutParams dipakai pada addView ke '{_m.group(1)}' bertipe {_bad}: {_w}:"
                f"{_c[:_m.start()].count(chr(10)) + 1} -> ClassCastException")

# ----- 21. kelas error LINT dari CI run #3: namespace XML salah & atribut butuh API > minSdk di values/ tanpa qualifier
for _fp in scan + [os.path.join(RES, d, f) for d in sorted(os.listdir(RES)) if d.startswith("values")
                   for f in sorted(os.listdir(os.path.join(RES, d))) if f.endswith(".xml")]:
    _txt = open(_fp, encoding="utf-8").read()
    for _m in re.finditer(r'xmlns:(\w+)="([^"]+)"', _txt):
        _pre, _uri = _m.group(1), _m.group(2)
        if _pre == "app" and _uri != "http://schemas.android.com/apk/res-auto":
            blk(f"xmlns:app menunjuk ke '{_uri}' (harus http://schemas.android.com/apk/res-auto): {rel(_fp)}:"
                f"{_txt[:_m.start()].count(chr(10)) + 1} -> app:tint dll. terbaca sebagai android:* (lint UseAppTint)")
        if _pre == "android" and _uri != "http://schemas.android.com/apk/res/android":
            blk(f"xmlns:android salah di {rel(_fp)}")
_API_ATTR = {"android:lineHeight": 28}
for _name, (_st, _fp) in styles_raw.items():
    _q = re.search(r"-v(\d+)", os.path.basename(os.path.dirname(_fp)))
    _api = int(_q.group(1)) if _q else 1
    for _it in _st.findall("item"):
        _need = _API_ATTR.get(_it.get("name") or "")
        if _need and _api < _need and _need > 24:
            blk(f"{_it.get('name')} butuh API {_need} (minSdk 24) tetapi ada di {rel(_fp)} style '{_name}' -> pindahkan ke values-v{_need}/ (lint NewApi = Error)")

# ----- 22. States.show(X, ...) memanggil X.removeAllViews(): X tidak boleh memuat view lain di XML
# (regresi crash Library: libBody memuat rvLibrary -> NPE + macet di loading). Gunakan wadah keadaan khusus.
_id_children = defaultdict(dict)
for _ln, _lp in layout_files.items():
    try:
        _lr = ET.parse(_lp).getroot()
    except ET.ParseError:
        continue
    for _el in _lr.iter():
        _rid = _el.get(A_NS + "id")
        if _rid and _rid.startswith("@+id/"):
            _id_children[_ln][_rid[5:]] = [((_c.get(A_NS + "id") or _c.tag).split("/")[-1]) for _c in _el]
for _p in kt_files:
    _c = code_of[_p]
    _lay = set(re.findall(r"R\.layout\.(\w+)", _c))
    _seen = set()
    for _m in re.finditer(r"States\.show\(\s*([\w.]+)\s*,", _c):
        _var = _m.group(1)
        _d = re.search(r"(?:val|var)\s+%s\s*(?::[^=\n]+)?=\s*[^\n]*?R\.id\.(\w+)" % re.escape(_var), _c)
        if not _d or (_var, _d.group(1)) in _seen:
            continue
        for _l in _lay:
            _kids = _id_children.get(_l, {}).get(_d.group(1))
            if _kids:
                _seen.add((_var, _d.group(1)))
                blk(f"States.show() pada wadah '{_d.group(1)}' ({_l}) yang memuat anak XML {_kids}: removeAllViews() akan MELEPAS anak itu "
                    f"({rel(_p)}:{_c[:_m.start()].count(chr(10)) + 1}) -> pakai wadah keadaan khusus tanpa anak")

# ------------------------------------------------------------------ laporan
print("=" * 70)
print("NOVERA STATIC AUDIT")
print("=" * 70)
print(f"root          : {ROOT}")
print(f"file Kotlin   : {len(kt_files)}  ({sum(len(raw[p].splitlines()) for p in kt_files)} baris)")
print(f"layout XML    : {len(layout_files)}")
print(f"drawable XML  : {len(res['drawable'])}")
print(f"<activity>    : {n_activities} di Manifest")
print(f"resource      : " + ", ".join(f"{k}={len(v)}" for k, v in sorted(res.items())))
print()
print(f"?attr/ non-proyek (Material/AppCompat, cek manual): {', '.join(non_custom) or '-'}")
print(f"parent library yang dipakai (tak dapat diverifikasi offline, cek manual): {', '.join(sorted(lib_parents_used)) or '-'}")
print()
print(f"BLOCKER ({len(blockers)}):")
for b in blockers:
    print("  [X]", b)
print()
print(f"PERINGATAN ({len(warnings)}):")
for w in warnings:
    print("  [!]", w if len(w) < 330 else w[:330] + " …")
print()
print("HASIL:", "GAGAL — ada blocker" if blockers else "LULUS pemeriksaan statis (bukan jaminan build berhasil)")
sys.exit(1 if blockers else 0)
