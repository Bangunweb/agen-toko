#!/usr/bin/env python3
"""Pasang merek toko (merek.json) ke checkout OpenCode upstream (aplikasi desktop Rust "Rune").

Pakai:  python3 desktop/pasang.py <folder-upstream>        (butuh Pillow: pip install pillow)
        python3 desktop/pasang.py --env                     cetak variabel lingkungan build untuk GitHub Actions
        python3 desktop/pasang.py --plugin <folder>         hanya siapkan plugin (uji tampilan dengan --plugin-dir)
        python3 desktop/pasang.py --pembaruan <pemilik/repo> isi "pembaruan" bila kosong

Setiap patch harus cocok TEPAT sejumlah yang diminta. Kalau upstream berubah, skrip berhenti dengan daftar pola yang gagal.
"""
import io
import json
import os
import re
import shutil
import sys
import urllib.parse
import urllib.request
from xml.sax.saxutils import escape

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)

M = json.load(open(os.path.join(ROOT, "merek.json"), encoding="utf-8"))


def isian(nama, pola, contoh, wajib=True):
    v = str(M.get(nama) or "").strip()
    if (v or wajib) and not re.fullmatch(pola, v):
        sys.exit(f'merek.json: "{nama}" harus seperti {contoh}, bukan "{v}"')
    return v


NAME = isian("nama", r"[A-Za-z0-9][A-Za-z0-9 .-]{0,39}", "Toko Saya AI (huruf, angka, spasi, titik, minus)")
APP_ID = isian("id", r"[a-z][a-z0-9]*(\.[a-z][a-z0-9]*)+", "com.namatoko.agen")
VERSI = isian("versi", r"\d{1,3}\.\d{1,3}\.\d{1,3}", "1.0.0")
TOKO = isian("toko", r"https://[a-z0-9.-]+/?", "https://tokosaya.com").rstrip("/")
WARNA = isian("warna", r"#[0-9a-fA-F]{6}", "#0f766e").lower()
PEMBARUAN = isian("pembaruan", r"github:[\w.-]+/[\w.-]+", "github:namaanda/repo", wajib=False)
if APP_ID == "com.namatoko.agen":
    sys.exit('merek.json: "id" masih contoh. Ganti dengan nama Anda sendiri.')
SLUG = re.sub(r"[^a-z0-9]+", "-", NAME.lower()).strip("-")
EXE = re.sub(r"[^A-Za-z0-9]", "", NAME)
DATA_DIR = SLUG


def campur(ke, k):
    """Warna merek dicampur putih (ke=255) atau hitam (ke=0) sebanyak k (0..1)."""
    c = [int(WARNA[i : i + 2], 16) for i in (1, 3, 5)]
    return "#" + "".join(f"{round(x + (ke - x) * k):02x}" for x in c)


def tulis_plugin(dst):
    shutil.rmtree(dst, ignore_errors=True)
    shutil.copytree(os.path.join(HERE, "plugin"), dst)
    js = lambda v: json.dumps(v, ensure_ascii=False)
    with open(os.path.join(dst, "const.js"), "w", encoding="utf-8") as fh:
        fh.write(
            "// Dibuat dari merek.json oleh desktop/pasang.py.\nmodule.exports = Object.freeze({\n"
            f"    NAMA: {js(NAME)},\n    SITE: {js(TOKO)},\n    HOST: {js(TOKO[8:])},\n    ROUTER: {js(TOKO + '/v1')},\n"
            f"    TOPUP: {js(TOKO + '/dasbor/beli')},\n    REPO: {js(PEMBARUAN[7:])},\n"
            '    PROVIDER: "toko",\n    DEFAULT_MODEL: "bw-swift",\n    LOW_BALANCE: 10000,\n});\n'
        )


if len(sys.argv) == 3 and sys.argv[1] == "--pembaruan":
    # Dipanggil GitHub Actions: tanpa isian, pemberitahuan versi baru mengikuti repo ini.
    if not PEMBARUAN:
        M["pembaruan"] = "github:" + sys.argv[2]
        with open(os.path.join(ROOT, "merek.json"), "w", encoding="utf-8") as fh:
            json.dump(M, fh, ensure_ascii=False, indent=2)
    sys.exit(0)
if len(sys.argv) == 2 and sys.argv[1] == "--env":
    for k, v in {
        "OPENCODE_RUNE_VERSION": VERSI,
        "OPENCODE_RUNE_WINDOW_TITLE": NAME,
        "OPENCODE_RUNE_APP_NAME": NAME,
        "OPENCODE_RUNE_EXECUTABLE": EXE,
        "OPENCODE_RUNE_BUNDLE_ID": APP_ID,
        "OPENCODE_RUNE_URL_SCHEME": APP_ID,
        "NAMA_BERKAS": SLUG,
    }.items():
        print(f"{k}={v}")
    sys.exit(0)
if len(sys.argv) == 3 and sys.argv[1] == "--plugin":
    tulis_plugin(sys.argv[2])
    sys.exit(0)
if len(sys.argv) != 2:
    sys.exit(__doc__)
SRC = os.path.abspath(sys.argv[1])
D = os.path.join(SRC, "packages/desktop")
if not os.path.isdir(os.path.join(D, "apps/desktop")):
    sys.exit(f"{D}/apps/desktop tidak ada: bukan checkout OpenCode v2.6+ (Rune)?")
fails = []


def patch(rel, pairs, count=1):
    f = os.path.join(D, rel)
    try:
        s = open(f, encoding="utf-8").read()
    except FileNotFoundError:
        fails.append(f"{rel}: berkas tidak ada")
        return
    for old, new in pairs:
        n = s.count(old)
        if n != count:
            fails.append(f"{rel}: pola ditemukan {n}x (harus {count}x): {old[:90]!r}")
            continue
        s = s.replace(old, new)
    open(f, "w", encoding="utf-8").write(s)


def append(rel, text):
    with open(os.path.join(D, rel), "a", encoding="utf-8") as fh:
        fh.write(text)


# 1. Plugin bawaan "toko" (build.rs menanam semua plugins/<id>/ yang punya plugin.toml).
tulis_plugin(os.path.join(D, "plugins/toko"))

# 2. Ikon toko (stable memakai assets/icon-prod). icon.icon (Liquid Glass macOS 26) milik OpenCode dibuang.
prod = os.path.join(D, "apps/desktop/assets/icon-prod")


def gambar_ikon():
    if M.get("ikon"):
        return open(os.path.join(ROOT, M["ikon"]), "rb").read()
    ambil = lambda u: urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "aplikasi-toko-build"}), timeout=30).read()
    daftar = json.loads(ambil(TOKO + "/manifest.webmanifest"))["icons"]
    besar = max((i for i in daftar if i.get("type") == "image/png"), key=lambda i: int(i["sizes"].split("x")[0]))
    return ambil(urllib.parse.urljoin(TOKO + "/", besar["src"]))


from PIL import Image  # noqa: E402

try:
    ikon = Image.open(io.BytesIO(gambar_ikon())).convert("RGBA")
except Exception as e:  # noqa: BLE001
    sys.exit(f'Ikon tidak bisa dibaca ({e}). Taruh PNG persegi 512x512 di samping merek.json lalu isi "ikon".')
if ikon.width != ikon.height or ikon.width < 192:
    sys.exit(f"Ikon harus persegi minimal 192x192 (sekarang {ikon.width}x{ikon.height}).")
kecil = lambda n: ikon.resize((n, n), Image.LANCZOS)
os.makedirs(os.path.join(prod, "linux"), exist_ok=True)
for nama, n in {"icon.png": 512, "art-512.png": 512, "32x32.png": 32, "64x64.png": 64, "128x128.png": 128, "128x128@2x.png": 256}.items():
    kecil(n).save(os.path.join(prod, nama))
for n in (16, 22, 24, 32, 48, 64, 128, 256):
    kecil(n).save(os.path.join(prod, f"linux/{n}.png"))
kecil(256).save(os.path.join(prod, "icon.ico"), sizes=[(n, n) for n in (16, 24, 32, 48, 64, 128, 256)])
kecil(1024).save(os.path.join(prod, "icon.icns"))
shutil.rmtree(os.path.join(prod, "icon.icon"), ignore_errors=True)

# 3. Layar sesi baru: nama toko menggantikan logo kata "opencode"; tips "75+ penyedia" dibuang
#    (provider toko sudah tersambung lewat login).
patch("apps/desktop/src/shell/view/draft.rs", [
    ("        .child(crate::egg::view::wordmark(s, p, width, above_h.map(|a| 48.0 + a), p.dark))\n",
     "        .child(bw_brand(p))\n"),
    ("        .child(el().key(\"below\").grow(0.7))\n        .children(super::home::tip::new_session(s, p));\n",
     "        .child(el().key(\"below\").grow(0.7));\n"),
])
append("apps/desktop/src/shell/view/draft.rs", open(os.path.join(HERE, "rust/merek.rs"), encoding="utf-8").read()
       .replace("__NAMA__", NAME).replace("__HURUF__", NAME[0].upper())
       .replace("__RGB__", ", ".join(f"0x{WARNA[i:i + 2]}" for i in (1, 3, 5))))

# 4. Bahasa Indonesia jadi bawaan (pengguna tetap bisa mengganti di Pengaturan).
patch("apps/desktop/src/shell/appearance/language.rs", [
    ("        None => opencode_i18n::detect(),\n", "        None => \"id\", // Toko: bawaan Bahasa Indonesia\n"),
], count=2)

# 5. Updater OpenCode mati: feed opencode.ai akan memasang OpenCode resmi di atas aplikasi ini dan
#    build tanpa tanda tangan ditolak verifikasinya. Versi baru diberitahukan plugin toko.
patch("features/updater/src/config.rs", [(
    "pub(crate) fn env_autoupdate_disabled() -> bool {\n",
    "pub(crate) fn env_autoupdate_disabled() -> bool {\n    // Toko: selalu mati (lihat plugin toko/versi.js).\n    if true {\n        return true;\n    }\n",
)])
patch("plugins/updater/init.js", [(
    "    const notesEnabled = boolPref(releaseNotes.Get(), true);\n",
    "    // Toko: catatan rilis OpenCode (opencode.ai/changelog.json) tidak relevan.\n    const notesEnabled = false && boolPref(releaseNotes.Get(), true);\n",
)])

# 6. Tanpa tips produk OpenCode (ekstensi Chrome, Hex, aplikasi HP OpenCode).
patch("features/tips/src/queue.rs", [(
    "    fn applies(self, installed: &Installed) -> bool {\n        match self {\n",
    "    fn applies(self, installed: &Installed) -> bool {\n        // Toko: tanpa tips produk OpenCode.\n        if true {\n            return false;\n        }\n        match self {\n",
)])

# 7. Folder data sendiri (bukan rune-opencode.stable milik OpenCode resmi).
patch("apps/desktop/src/workspace/system/dirs.rs", [
    ('            Some(c @ ("stable" | "beta")) => format!("{APP_ID}.{c}"),\n',
     f'            Some("stable") => "{DATA_DIR}".to_owned(),\n            Some(c @ "beta") => format!("{{APP_ID}}.{{c}}"),\n'),
    ('            Some("stable") => &["ai.opencode.desktop"],\n',
     f'            Some("stable") => &["{APP_ID}"],\n'),
])
patch("apps/desktop/src/workspace/system/install.rs", [(
    "    if id == win_install::STABLE_ID || id == \"anomaly.opencode-rune.stable\" {\n",
    f"    if id == \"{APP_ID}\" {{\n        return \"{DATA_DIR}\".to_owned();\n    }}\n"
    "    if id == win_install::STABLE_ID || id == \"anomaly.opencode-rune.stable\" {\n",
)])

# 8. Windows: penerbit, kunci instance sendiri, folder pasang sendiri.
patch("crates/win-install/src/product.rs", [
    ('pub const PUBLISHER: &str = "OpenCode";\npub const HOMEPAGE: &str = "https://opencode.ai";\n',
     'pub const PUBLISHER: &str = "' + NAME + '";\npub const HOMEPAGE: &str = "' + TOKO + '";\n'),
    ('pub(crate) const FAMILY: &str = "anomaly.opencode-rune";\n', f'pub(crate) const FAMILY: &str = "{APP_ID}";\n'),
    ("        let folder = if id == STABLE_ID || id == DEV_ID {\n",
     f"        let folder = if id == STABLE_ID || id == DEV_ID || id == \"{APP_ID}\" {{\n"),
])
patch("apps/installer/build.rs", [('"opencode-setup.exe"', f'"{EXE}-setup.exe"')])

# 9. macOS: nama produk di teks izin & hak cipta.
patch("apps/desktop/scripts/build-app.sh", [
    ("  stable)\n    PRODUCT_NAME=OpenCode\n    DEFAULT_EXE_NAME=OpenCode\n",
     f"  stable)\n    PRODUCT_NAME=\"{NAME}\"\n    DEFAULT_EXE_NAME={EXE}\n"),
    ("Copyright © $(date +%Y) OpenCode</string>", "Copyright © $(date +%Y) " + escape(NAME) + " (berbasis OpenCode, MIT)</string>"),
])

# 10. Linux: paket bernama toko, tidak
#     mengganti/menghapus paket opencode resmi, tanpa .desktop kompat milik OpenCode.
patch("apps/desktop/scripts/package-linux.sh", [
    ("    app_name=${OPENCODE_RUNE_APP_NAME:-OpenCode}\n    wm_class=${OPENCODE_RUNE_BUNDLE_ID:-ai.opencode.desktop}\n"
     "    icon_assets=$(dirname \"$0\")/../assets/icon-prod\n    slug=opencode\n    deb_replaces=$'Replaces: opencode\\n'\n"
     "    compat_relaunch_dir=opt/OpenCode\n    compat_relaunch_link=opt/OpenCode/ai.opencode\n",
     f"    app_name=${{OPENCODE_RUNE_APP_NAME:-{NAME}}}\n    wm_class=${{OPENCODE_RUNE_BUNDLE_ID:-{APP_ID}}}\n"
     f"    icon_assets=$(dirname \"$0\")/../assets/icon-prod\n    slug={SLUG}\n    deb_replaces=\n"
     f"    compat_relaunch_dir=opt/{EXE}\n    compat_relaunch_link=opt/{EXE}/{SLUG}\n"),
    ("compat_desktop=share/applications/opencode-desktop.desktop\n", f"compat_desktop=share/applications/{SLUG}-compat.desktop\n"),
    ("  stable) rpm_obsoletes=$'Obsoletes: opencode < '$pkg_version$'\\n' ;;\n", "  stable) rpm_obsoletes= ;;\n"),
    ("Maintainer: Anomaly <support@opencode.ai>\n", f"Maintainer: {NAME} <noreply@{TOKO[8:]}>\n"),
])

# 11. Warna merek: aksen biru OpenCode -> warna toko (skala blue-* di theme.json dan tema bawaan oc-2 di themes.json).
SKALA = {
    f"blue-{n}": campur(ke, k) + "ff"
    for n, ke, k in [
        (100, 255, 0.92), (200, 255, 0.84), (300, 255, 0.70), (400, 255, 0.50), (500, 255, 0.25), (600, 0, 0.0),
        (700, 0, 0.14), (800, 0, 0.30), (900, 0, 0.44), (1000, 0, 0.52), (1100, 0, 0.60), (1200, 0, 0.70),
    ]
}
tj = os.path.join(D, "apps/desktop/assets/theme.json")
theme = json.load(open(tj, encoding="utf-8"))
missing = [k for k in SKALA if k not in theme.get("palette", {})]
if missing:
    fails.append(f"theme.json: palet tidak punya {missing}")
else:
    theme["palette"].update(SKALA)
    with open(tj, "w", encoding="utf-8") as fh:
        json.dump(theme, fh, ensure_ascii=False, indent=2)
        fh.write("\n")
tsj = os.path.join(D, "apps/desktop/assets/themes.json")
themes = json.load(open(tsj, encoding="utf-8"))
oc2 = next((t for t in themes if t.get("id") == "oc-2"), None)
if not oc2 or "icon-interactive-base" not in oc2.get("light", {}) or "icon-interactive-base" not in oc2.get("dark", {}):
    fails.append("themes.json: tema oc-2 / icon-interactive-base tidak ditemukan")
else:
    oc2["name"] = NAME
    oc2["light"]["icon-interactive-base"] = WARNA + "ff"
    oc2["dark"]["icon-interactive-base"] = campur(255, 0.18) + "ff"
    with open(tsj, "w", encoding="utf-8") as fh:
        json.dump(themes, fh, ensure_ascii=False, indent=2)
        fh.write("\n")

if fails:
    print("GAGAL menerapkan patch (upstream berubah?):", file=sys.stderr)
    for f in fails:
        print("  - " + f, file=sys.stderr)
    sys.exit(1)
print(f"OK: {NAME} diterapkan ke {SRC}")
