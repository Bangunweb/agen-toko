package com.yugahashimoto.andcode.toko

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yugahashimoto.andcode.ui.theme.AppShapes
import kotlinx.coroutines.launch

private data class Idea(val title: String, val prompt: String)

private data class IdeaGroup(val name: String, val note: String?, val ideas: List<Idea>)

private val GROUPS =
    listOf(
        IdeaGroup(
            "Website",
            null,
            listOf(
                Idea("Toko online", "Buatkan website toko online sederhana untuk usahaku: katalog produk dengan foto dan harga, keranjang, dan tombol pesan lewat WhatsApp. Rapi di HP."),
                Idea("Landing page usaha", "Buatkan landing page usaha: nama usaha, layanan, keunggulan, testimoni, peta lokasi, dan tombol kontak WhatsApp."),
                Idea("Portofolio", "Buatkan website portofolio pribadi dengan profil singkat, galeri karya, dan formulir kontak."),
            ),
        ),
        IdeaGroup(
            "Bot WhatsApp",
            "Bot berjalan dari HP ini. Biarkan aplikasi tetap aktif.",
            listOf(
                Idea("Auto balas", "Buatkan bot WhatsApp auto balas yang jalan di HP ini pakai Node.js dan Baileys. Login dengan kode pairing nomor WhatsApp-ku (tanyakan nomornya ke aku). Balas otomatis kata kunci: harga, alamat, jam buka. Daftarkan supaya bot otomatis jalan lagi saat aplikasi dibuka."),
                Idea("CS pintar dengan AI", "Buatkan bot WhatsApp customer service yang menjawab pakai AI (API ${Merek.ROUTER}, model bw-swift, kunci ambil dari auth.json OpenCode di HP ini). Beri bot pengetahuan dari file info-toko.md yang bisa aku ubah sendiri. Jalan dari HP ini dan otomatis jalan lagi saat aplikasi dibuka."),
                Idea("Pengingat & broadcast", "Buatkan bot WhatsApp pengingat: aku bisa kirim '/ingatkan 08:00 minum obat' dan bot mengirim pesan tepat waktu, plus perintah '/broadcast' untuk kirim pesan ke daftar nomor di file kontak.txt dengan jeda aman."),
                Idea("Katalog & pesanan", "Buatkan bot WhatsApp katalog: pelanggan ketik 'menu' lalu mendapat daftar produk dan harga dari file JSON, lalu bisa pesan dengan format 'pesan <nama produk> <jumlah>'. Pesanan disimpan ke SQLite."),
            ),
        ),
        IdeaGroup(
            "Bot Telegram",
            "Bot berjalan dari HP ini. Biarkan aplikasi tetap aktif.",
            listOf(
                Idea("Customer service", "Buatkan bot Telegram customer service pakai Node.js yang jalan di HP ini. Tanyakan dulu token bot dari @BotFather ke aku. Bot punya menu tombol: produk, harga, cara order, hubungi admin."),
                Idea("Asisten AI pribadi", "Buatkan bot Telegram asisten AI pribadi yang menjawab pakai AI (API ${Merek.ROUTER}, model bw-swift, kunci dari auth.json OpenCode di HP ini). Hanya membalas user ID Telegram-ku, simpan riwayat obrolan singkat."),
                Idea("Toko digital", "Buatkan bot Telegram toko produk digital: menu tombol katalog, keranjang, total harga, lalu kirim rekap pesanan ke admin. Data produk dari file JSON yang mudah kuubah."),
                Idea("Pantau website", "Buatkan bot Telegram yang mengecek website-ku tiap 5 menit dan mengirim pesan bila website mati atau lambat, plus perintah /status."),
                Idea("Catat pengeluaran", "Buatkan bot Telegram pencatat pengeluaran: '/catat 25000 makan' menyimpan data ke SQLite, '/laporan' menampilkan total hari ini dan bulan ini."),
            ),
        ),
        IdeaGroup(
            "HP jadi server",
            "HP harus tetap menyala dan terhubung internet.",
            listOf(
                Idea("Website online dari HP", "Jadikan HP ini server: jalankan website di folder proyek ini terus-menerus di latar belakang, lalu buat bisa dibuka dari internet pakai Cloudflare Tunnel dan beri aku alamat publiknya."),
                Idea("API sederhana", "Buatkan API sederhana dengan Node.js (Express) dan SQLite untuk data produk (tambah, ubah, hapus, daftar), jalankan terus di HP ini, dan beri contoh cara memanggilnya."),
            ),
        ),
        IdeaGroup(
            "Game & alat",
            null,
            listOf(
                Idea("Game ular", "Buatkan game ular yang bisa dimainkan di HP dengan kontrol geser dan skor tertinggi."),
                Idea("Catatan keuangan", "Buatkan aplikasi web catatan keuangan harian yang datanya tersimpan di HP, dengan grafik pengeluaran per kategori."),
                Idea("Kasir sederhana", "Buatkan aplikasi kasir sederhana di HP: daftar produk, keranjang, hitung kembalian, riwayat transaksi harian, dan cetak struk sebagai gambar."),
                Idea("Kuis interaktif", "Buatkan game kuis pilihan ganda tentang pengetahuan umum Indonesia dengan skor, waktu, dan papan peringkat lokal."),
                Idea("Kalkulator harga jual", "Buatkan kalkulator harga jual: isi modal, margin keuntungan, dan ongkir, lalu tampilkan harga jual yang disarankan."),
            ),
        ),
    )

/** Empty-chat starters grouped by what people come here to build; a tap fills the composer. */
@Composable
fun IdeaGallery(onPick: (String) -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val groups = GROUPS
    val group = groups[selected.coerceIn(0, groups.lastIndex)]
    val running = rememberRunningCount()
    var showProcesses by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (showProcesses) ProcessManagerDialog(onDismiss = { showProcesses = false })
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (running > 0) {
            Surface(
                onClick = { showProcesses = true },
                shape = AppShapes.lg,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "$running bot/server sedang berjalan · Kelola",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        if (Merek.adaGitHub) AssistChip(onClick = { BwGitHub.simpan(onPick) }, label = { Text("Simpan ke GitHub") })
        Text("Mau buat apa?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEachIndexed { i, g ->
                FilterChip(selected = i == selected, onClick = { selected = i }, label = { Text(g.name) })
            }
        }
        group.ideas.forEach { idea ->
            Surface(
                onClick = { onPick(idea.prompt) },
                shape = AppShapes.lg,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(idea.title, fontWeight = FontWeight.SemiBold)
                    Text(
                        idea.prompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }
        }
        if (group.note != null) {
            Text(group.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
            ) { Text("Izinkan berjalan di latar belakang") }
        }
    }
}
