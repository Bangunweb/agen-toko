#!/usr/bin/env python3
"""Sumber daya bermerek untuk build Android. Dipanggil Gradle (tugas siapkanMerek), hasilnya di build/generated/merek.

Menyalin app/src/main/{res,assets} sambil mengganti __NAMA__, __SITE__, __WARNA__ dari merek.json, lalu memasang ikon.
Tanpa pustaka tambahan: hanya Python 3.
"""
import json, os, re, shutil, struct, sys, urllib.request
from xml.sax.saxutils import escape

merek, sumber, keluar = sys.argv[1:4]
m = json.load(open(merek, encoding="utf-8"))
nama, toko = m["nama"].strip(), m["toko"].rstrip("/")
xml = escape(nama).replace("'", "\\'").replace('"', '\\"').replace("@", "\\@")


def isi(teks, untuk_xml):
    return teks.replace("__NAMA__", xml if untuk_xml else nama).replace("__SITE__", toko).replace("__WARNA__", m.get("warna") or "#0f766e")


shutil.rmtree(keluar, ignore_errors=True)
for bagian in ("res", "assets"):
    for d, _, files in os.walk(os.path.join(sumber, bagian)):
        for f in files:
            a = os.path.join(d, f)
            b = os.path.join(keluar, os.path.relpath(a, sumber))
            os.makedirs(os.path.dirname(b), exist_ok=True)
            data = open(a, "rb").read()
            if f.endswith((".xml", ".md", ".txt", ".json")) and b"__" in data:
                data = isi(data.decode("utf-8"), f.endswith(".xml")).encode("utf-8")
            open(b, "wb").write(data)


def ikon():
    """PNG persegi: berkas "ikon" di merek.json, atau ikon toko dari manifest alamat toko."""
    if m.get("ikon"):
        return open(os.path.join(os.path.dirname(os.path.abspath(merek)), m["ikon"]), "rb").read()
    kepala = {"User-Agent": "aplikasi-toko-build"}
    ambil = lambda u: urllib.request.urlopen(urllib.request.Request(u, headers=kepala), timeout=30).read()
    daftar = json.loads(ambil(toko + "/manifest.webmanifest"))["icons"]
    besar = max((i for i in daftar if i.get("type") == "image/png"), key=lambda i: int(i["sizes"].split("x")[0]))
    return ambil(urllib.request.urljoin(toko + "/", besar["src"]))


try:
    png = ikon()
except Exception as e:  # noqa: BLE001
    sys.exit(f"Ikon tidak bisa diambil ({e}). Taruh gambar PNG persegi 512x512 di samping merek.json lalu isi \"ikon\".")
if png[:8] != b"\x89PNG\r\n\x1a\n":
    sys.exit("Ikon harus PNG.")
w, h = struct.unpack(">II", png[16:24])
if w != h or w < 192:
    sys.exit(f"Ikon harus persegi minimal 192x192 (sekarang {w}x{h}).")
r = os.path.join(keluar, "res")
os.makedirs(f"{r}/drawable-nodpi", exist_ok=True)
open(f"{r}/drawable-nodpi/toko_ikon.png", "wb").write(png)
# Ikon peluncur adaptif: 108dp, yang pasti terlihat lingkaran 66dp di tengah. Ikon toko umumnya kotak penuh → 72dp.
open(f"{r}/drawable/bw_launcher_foreground.xml", "w").write(
    '<?xml version="1.0" encoding="utf-8"?>\n<inset xmlns:android="http://schemas.android.com/apk/res/android" android:drawable="@drawable/toko_ikon" android:inset="18dp" />\n')
os.remove(f"{r}/drawable/bw_logo.xml")
open(f"{r}/drawable-nodpi/bw_logo.png", "wb").write(png)
# minSdk 26 selalu memakai ikon adaptif; gambar lama AndCode tidak ikut.
for d in os.listdir(r):
    if re.fullmatch(r"mipmap-x*[hm]dpi", d):
        shutil.rmtree(f"{r}/{d}")
    if d in ("mipmap-anydpi-v26", "mipmap-anydpi-v33"):
        for f in os.listdir(f"{r}/{d}"):
            open(f"{r}/{d}/{f}", "w").write(
                '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                '    <background android:drawable="@color/ic_launcher_background" />\n    <foreground android:drawable="@drawable/bw_launcher_foreground" />\n</adaptive-icon>\n')
print(f"merek: {nama} · {toko}")
