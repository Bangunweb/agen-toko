# Agen Toko

Aplikasi agen AI untuk **Android, Windows, macOS, dan Linux** dengan nama, ikon, warna, dan saldo toko Anda sendiri.
Pelanggan masuk memakai akun toko, memilih model yang Anda jual, lalu menyuruh AI membuat website, aplikasi, atau
mengerjakan berkas langsung di HP dan komputernya. Pemakaiannya memotong saldo token di toko Anda.

Tidak perlu memasang apa pun: semuanya dibuat gratis di GitHub.

## Cara membuat

1. Tekan **Use this template → Create a new repository**. Pilih **Public** supaya build-nya gratis dan pelanggan bisa mengunduh dari halaman Releases.
2. Buka `merek.json`, tekan ikon pensil, isi, lalu **Commit changes**.
3. Pasang kunci Android (sekali saja): buat di [halaman pembuat kunci](https://bangunweb.github.io/mitra-kit/pemula/kunci-android), lalu tempel di **Settings → Secrets and variables → Actions → New repository secret** dengan nama `KUNCI_ANDROID`. **Simpan salinannya.** Kalau hilang, aplikasi yang sudah terpasang tidak bisa diperbarui.
4. Buka tab **Actions → Aplikasi → Run workflow**. Android selesai sekitar 15–25 menit, desktop 40–90 menit.
5. Unduh hasilnya di bagian bawah halaman run itu (**Artifacts**), coba, lalu jalankan lagi dengan **Terbitkan** dicentang. Tautan untuk pelanggan ada di halaman **Releases**.

| Isian `merek.json` | Arti |
|---|---|
| `nama` | Nama aplikasi (huruf, angka, spasi, titik, minus; paling panjang 40). |
| `id` | Tanda pengenal, huruf kecil dan titik, misalnya `com.namatoko.agen`. **Jangan diganti** sesudah dibagikan. |
| `versi` | Tiga angka. Naikkan setiap kali menerbitkan versi baru. |
| `toko` | Alamat toko Anda, diawali `https://`. |
| `warna` | Warna merek, misalnya `#dc2626`. |
| `ikon` | Nama berkas PNG persegi minimal 512×512 yang diunggah di sebelah `merek.json`. Kosong = logo dari toko. |
| `pembaruan` | Kosong = repo ini. Pengguna versi lama diberi tahu saat Anda menerbitkan versi baru. |
| `github_client_id` | Opsional. Client ID OAuth App GitHub Anda (aktifkan Device Flow) supaya pelanggan bisa menyimpan proyek ke GitHub dari HP. |

## Yang dilihat pelanggan saat memasang

- **Android**: diminta mengizinkan pemasangan dari sumber ini. Butuh Android 8 ke atas dan ruang kosong sekitar 1 GB untuk mesin AI yang diunduh saat pertama dibuka.
- **Windows**: "Windows protected your PC" → **More info → Run anyway**, karena belum memakai sertifikat berbayar.
- **macOS**: **System Settings → Privacy & Security → Open Anyway**, karena belum disahkan Apple.

## Mengubah lebih jauh

- `android/` aplikasi Android (Kotlin, Jetpack Compose). Layar khusus toko ada di `app/src/main/java/com/yugahashimoto/andcode/toko/`.
- `desktop/plugin/` layar toko di aplikasi desktop (JavaScript). `desktop/pasang.py` memasang merek ke kode OpenCode versi `desktop/upstream.txt`.

## Lisensi

MIT. Dibangun di atas [AndCode](https://github.com/yuga-hashimoto/and-code) dan [OpenCode](https://github.com/anomalyco/opencode); bukan produk resmi keduanya. Pemberitahuan lisensi pihak ketiga ada di `android/THIRD_PARTY_NOTICES.md`; jangan dihapus. Biner PRoot dan pendukungnya berlisensi GPL/LGPL, sumbernya disebut di `android/runtime_tools/prebuilt/README.md`.
