package com.yugahashimoto.andcode.toko

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yugahashimoto.andcode.feature.chat.SessionUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Penjaga biaya: pelanggan baru menghabiskan
 * Rp85rb token di Claude Sonnet 5.5 tanpa hasil — tiap langkah agen 1-1,6 jt token, dan pesan "perlu sekitar X"
 * disangka biaya seluruh tugas.
 * - [PenjagaBiaya]: satu perintah melewati [BATAS_RP] (atau [BATAS_TOKEN] bila biaya tak dilaporkan) → AI
 *   dihentikan, kartu "Lanjutkan / Ganti ke model hemat / Jangan jeda lagi di chat ini".
 * - [PeringatanPremium]: model terpilih jauh lebih mahal dari Swift → bilah peringatan + tombol pakai Swift.
 */
object BwBiaya {
    const val BATAS_RP = 15_000.0

    /** Batas utama: saldo token Toko yang berkurang selama satu perintah (diukur BwSaldo). */
    const val BATAS_SALDO = 10_000_000L
    const val BATAS_TOKEN = 25_000_000L
    const val HEMAT_ID = "bw-swift"
    private const val PREMIUM_KALI = 4.0

    /** Harga input Rp per 1 jt token per model, dari toko/v1/models. */
    private val harga = MutableStateFlow<Map<String, Double>>(emptyMap())
    val hargaModel: StateFlow<Map<String, Double>> = harga.asStateFlow()
    private var dimuat = 0L

    suspend fun muat() =
        withContext(Dispatchers.IO) {
            if (!BwExtra.siap || System.currentTimeMillis() - dimuat < 6 * 3600_000L && harga.value.isNotEmpty()) return@withContext
            val req = Request.Builder().url("${Merek.ROUTER}/models").build()
            val m =
                runCatching {
                    BwExtra.http.newCall(req).execute().use { r ->
                        val a = JSONObject(r.body?.string().orEmpty()).getJSONArray("data")
                        buildMap {
                            for (i in 0 until a.length()) {
                                val o = a.getJSONObject(i)
                                val p = o.optJSONObject("pricing") ?: continue
                                if (p.optString("currency") == "IDR") put(o.getString("id"), p.optDouble("input_per_million", 0.0))
                            }
                        }
                    }
                }.getOrNull() ?: return@withContext
            if (m.isNotEmpty()) {
                harga.value = m
                dimuat = System.currentTimeMillis()
            }
        }

    /** Berapa kali lebih mahal dari Swift; null bila tak diketahui. */
    fun kali(
        model: String?,
        peta: Map<String, Double>,
    ): Double? {
        val dasar = peta[HEMAT_ID]?.takeIf { it > 0 } ?: return null
        val h = model?.let { peta[it] }?.takeIf { it > 0 } ?: return null
        return h / dasar
    }

    fun premium(
        model: String?,
        peta: Map<String, Double>,
    ): Boolean = (kali(model, peta) ?: 0.0) >= PREMIUM_KALI

    fun rp(v: Double): String = "Rp" + DecimalFormat("#,##0", DecimalFormatSymbols(Locale("id", "ID"))).format(v)

    fun token(v: Long): String =
        when {
            v >= 1_000_000 -> DecimalFormat("#,##0.#", DecimalFormatSymbols(Locale("id", "ID"))).format(v / 1_000_000.0) + " jt"
            v >= 1_000 -> (v / 1_000).toString() + " rb"
            else -> v.toString()
        }

    internal fun ditutupPremium(model: String): Boolean = BwExtra.siap && BwExtra.prefs.getBoolean("premium_tutup_$model", false)

    internal fun tutupPremium(model: String) {
        if (BwExtra.siap) BwExtra.prefs.edit().putBoolean("premium_tutup_$model", true).apply()
    }
}

private data class Jeda(val rp: Double?, val token: Long)

/**
 * Dipasang di atas kotak ketik (slot bwBillBar). [refresh] membaca ulang pemakaian chat selagi AI bekerja
 * (ChatViewModel hanya menghitung di akhir giliran).
 */
@Composable
fun PenjagaBiaya(
    sessionId: String?,
    running: Boolean,
    usage: SessionUsage?,
    modelId: String?,
    stop: () -> Unit,
    kirim: (String) -> Unit,
    pakaiHemat: () -> Unit,
) {
    val dasar = remember { mutableStateMapOf<String, SessionUsage?>() }
    val bebas = remember { mutableStateMapOf<String, Boolean>() }
    var jeda by remember { mutableStateOf<Pair<String, Jeda>?>(null) }
    var diganti by remember { mutableStateOf(false) }
    val peta by BwBiaya.hargaModel.collectAsState()
    LaunchedEffect(Unit) { BwBiaya.muat() }

    val saldoJalan by BwSaldo.terpakaiJalan.collectAsState()
    LaunchedEffect(running, sessionId) {
        val sid = sessionId ?: return@LaunchedEffect
        if (!running) return@LaunchedEffect
        // Awal perintah: pemakaian saat ini (dihitung di akhir giliran sebelumnya) jadi garis dasar cadangan.
        // Pembacaan ulang berkala (saldo + pemakaian) dijalankan AndCodeApp.
        dasar[sid] = usage
        if (jeda?.first == sid) jeda = null
    }

    if (sessionId != null && running && bebas[sessionId] != true && jeda?.first != sessionId && usage != null) {
        val awal = dasar[sessionId]
        val rp = usage.costUsd?.let { it - (awal?.costUsd ?: 0.0) }
        val tk = usage.totalTokens - (awal?.totalTokens ?: 0L)
        // Utama: saldo asli yang berkurang. Cadangan (saldo tak terbaca): perkiraan Rp / token mentah OpenCode.
        val lewat =
            when {
                saldoJalan > 0 -> saldoJalan >= BwBiaya.BATAS_SALDO
                rp != null && rp > 0 -> rp >= BwBiaya.BATAS_RP
                else -> tk >= BwBiaya.BATAS_TOKEN
            }
        if (lewat) {
            LaunchedEffect(sessionId, "jeda") {
                stop()
                jeda = sessionId to (if (saldoJalan > 0) Jeda(null, saldoJalan) else Jeda(rp, tk))
                diganti = false
            }
        }
    }

    val j = jeda?.takeIf { it.first == sessionId }?.second
    if (j != null) {
        val premium = BwBiaya.premium(modelId, peta)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        ) {
            Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Savings, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(
                        "AI dijeda supaya saldo aman",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(start = 10.dp),
                    )
                    IconButton(onClick = { jeda = null }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(18.dp))
                    }
                }
                val pakai = (j.rp?.takeIf { it > 0 }?.let { "≈${BwBiaya.rp(it)} (${BwBiaya.token(j.token)} token)" } ?: "${BwBiaya.token(j.token)} token")
                Text(
                    "Perintah ini sudah memakai $pakai dan belum selesai. Tugas agen bisa butuh puluhan langkah, " +
                        "dan tiap langkah membaca ulang seluruh proyek." +
                        when {
                            diganti -> " Model sudah diganti ke Swift. Tekan Lanjutkan."
                            premium -> " Model yang dipilih termasuk premium; Swift jauh lebih hemat untuk tugas biasa."
                            else -> ""
                        },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp, end = 8.dp),
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = {
                        jeda = null
                        kirim("Lanjutkan tugas tadi sampai selesai. Kerjakan sehemat mungkin: jangan membaca ulang file yang sudah dibaca, tulis file lengkap sekaligus.")
                    }) { Text("Lanjutkan") }
                    if (premium && !diganti) {
                        OutlinedButton(onClick = {
                            pakaiHemat()
                            diganti = true
                        }) { Text("Pakai model hemat") }
                    }
                }
                TextButton(onClick = {
                    sessionId?.let { bebas[it] = true }
                    jeda = null
                }) { Text("Jangan jeda lagi di chat ini", style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

/** Bilah peringatan saat model terpilih jauh lebih mahal dari Swift. */
@Composable
fun PeringatanPremium(
    modelId: String?,
    running: Boolean,
    pakaiHemat: () -> Unit,
) {
    val peta by BwBiaya.hargaModel.collectAsState()
    var tutup by remember(modelId) { mutableStateOf(modelId == null || BwBiaya.ditutupPremium(modelId)) }
    LaunchedEffect(Unit) { BwBiaya.muat() }
    val kali = BwBiaya.kali(modelId, peta)
    if (running || tutup || modelId == null || kali == null || !BwBiaya.premium(modelId, peta)) return
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Model premium: ±${"%.0f".format(kali)}x lebih mahal dari Swift. Untuk tugas biasa, Swift sudah cukup.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { pakaiHemat() }) { Text("Pakai Swift") }
            IconButton(onClick = {
                BwBiaya.tutupPremium(modelId)
                tutup = true
            }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(18.dp))
            }
        }
    }
}
