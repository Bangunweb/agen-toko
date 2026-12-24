// Contoh proyek di layar sesi baru. Bebas diubah: { nama, ide: [{ judul, prompt }] }, maksimal 6 ide per grup.
module.exports = [
    {
        nama: "Website",
        ide: [
            { judul: "Toko online", prompt: "Buatkan website toko online sederhana: katalog produk dengan foto dan harga, keranjang, dan tombol pesan lewat WhatsApp. Rapi di HP." },
            { judul: "Landing page usaha", prompt: "Buatkan landing page usaha: nama usaha, layanan, keunggulan, testimoni, peta lokasi, dan tombol kontak WhatsApp." },
            { judul: "Portofolio", prompt: "Buatkan website portofolio pribadi dengan profil singkat, galeri karya, dan formulir kontak." },
            { judul: "Undangan online", prompt: "Buatkan undangan pernikahan online: nama pasangan, hitung mundur, lokasi dengan peta, galeri foto, dan form konfirmasi hadir." },
        ],
    },
    {
        nama: "Bot",
        ide: [
            { judul: "Bot Telegram CS", prompt: "Buatkan bot Telegram customer service pakai Node.js. Tanyakan dulu token bot dari @BotFather. Bot punya menu tombol: produk, harga, cara order, hubungi admin." },
            { judul: "Bot WhatsApp auto balas", prompt: "Buatkan bot WhatsApp auto balas pakai Node.js dan Baileys dengan login kode pairing. Balas otomatis kata kunci harga, alamat, dan jam buka dari file yang mudah diubah." },
        ],
    },
    {
        nama: "Aplikasi & alat",
        ide: [
            { judul: "Kasir sederhana", prompt: "Buatkan aplikasi kasir berbasis web: daftar produk, keranjang, hitung kembalian, riwayat transaksi harian, dan cetak struk." },
            { judul: "Catatan keuangan", prompt: "Buatkan aplikasi web catatan keuangan harian yang datanya tersimpan di komputer, dengan grafik pengeluaran per kategori." },
            { judul: "Olah Excel", prompt: "Buatkan skrip untuk menggabungkan beberapa file Excel di folder ini menjadi satu, lalu buat ringkasan per bulan. Tanyakan kolom yang dipakai." },
            { judul: "Perbaiki kode ini", prompt: "Periksa proyek di folder ini, jelaskan singkat fungsinya, lalu cari dan perbaiki bug yang paling penting." },
        ],
    },
];
