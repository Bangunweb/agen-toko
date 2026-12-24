package com.yugahashimoto.andcode.toko

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * Pemakaian token yang MENYATU dengan akun Toko
 * Saldo pelanggan dalam satuan token Toko (token mentah × pengali model +
 * biaya dasar per permintaan), jadi angka token mentah OpenCode tidak cocok dengan saldo yang berkurang. Di sini
 * semua angka diambil dari saldo asli: router `GET /v1/credits` (saldo langsung dari DB, bukan cache kunci) → data.remaining.
 * - Bilah saldo di atas kotak ketik + "perintah tadi memakai X token" (selisih saldo sebelum/sesudah).
 * - [terpakaiJalan] dipakai penjaga biaya (Biaya.kt).
 */
object BwSaldo {
    private const val ROUTER = "${Merek.ROUTER}/credits"
    const val SALDO_TIPIS = 3_000_000L

    /** Pemberi kunci router toko (dari penyimpanan kredensial provider). */
    var kunci: () -> String? = { null }

    private val sisaF = MutableStateFlow<Long?>(null)
    val sisa: StateFlow<Long?> = sisaF.asStateFlow()
    private val jalanF = MutableStateFlow(0L)

    /** Saldo yang sudah berkurang sejak perintah yang sedang berjalan dimulai. */
    val terpakaiJalan: StateFlow<Long> = jalanF.asStateFlow()

    data class Terakhir(val sesi: String, val token: Long, val waktu: Long)

    private val terakhirF = MutableStateFlow<Terakhir?>(null)
    val terakhir: StateFlow<Terakhir?> = terakhirF.asStateFlow()
    private var awal: Pair<String, Long>? = null
    private var dibaca = 0L

    /** Ganti akun / keluar: angka akun lama tidak boleh tertinggal di layar chat. */
    fun reset() {
        sisaF.value = null
        terakhirF.value = null
        jalanF.value = 0
        awal = null
        dibaca = 0
    }

    suspend fun refresh(paksa: Boolean = true): Long? =
        withContext(Dispatchers.IO) {
            if (!BwExtra.siap) return@withContext null
            if (!paksa && System.currentTimeMillis() - dibaca < 60_000 && sisaF.value != null) return@withContext sisaF.value
            val k = kunci()?.takeIf { it.isNotBlank() }
            val v =
                if (k != null) {
                    runCatching {
                        BwExtra.http.newCall(Request.Builder().url(ROUTER).header("Authorization", "Bearer $k").build()).execute().use { r ->
                            if (!r.isSuccessful) null else JSONObject(r.body?.string().orEmpty()).optJSONObject("data")?.let { d ->
                                when {
                                    d.has("remaining") -> d.optLong("remaining")
                                    d.has("tokens_remaining") -> d.optLong("tokens_remaining")
                                    else -> null
                                }
                            }
                        }
                    }.getOrNull()
                } else {
                    null
                }
            if (v != null) {
                sisaF.value = v
                dibaca = System.currentTimeMillis()
                awal?.let { (_, a) -> jalanF.value = (a - v).coerceAtLeast(0) }
            }
            v
        }

    suspend fun mulai(sesi: String) {
        val v = refresh() ?: return
        awal = sesi to v
        jalanF.value = 0
    }

    /** Giliran selesai: tunggu tagihan tercatat, lalu hitung selisih saldo untuk sesi itu. */
    suspend fun selesai(sesi: String) {
        val a = awal?.takeIf { it.first == sesi }
        if (a == null) {
            refresh(paksa = false)
            return
        }
        delay(4_000)
        val v = refresh() ?: return
        val pakai = (a.second - v).coerceAtLeast(0)
        awal = null
        jalanF.value = 0
        terakhirF.value = Terakhir(sesi, pakai, System.currentTimeMillis())
        if (pakai > 0) {
            val p = BwExtra.prefs
            p.edit().putLong("chat_$sesi", p.getLong("chat_$sesi", 0) + pakai).apply()
        }
    }

    /** Total saldo token yang dipakai chat ini (sejak 1.0.14, diukur dari saldo). */
    fun totalChat(sesi: String?): Long = if (sesi == null || !BwExtra.siap) 0 else BwExtra.prefs.getLong("chat_$sesi", 0)

    fun tok(n: Long): String = IsiSaldo.token(n).removeSuffix(" token")
}

/** Bilah tipis di atas kotak ketik: sisa saldo token + pemakaian perintah tadi / yang sedang jalan. Ketuk → isi saldo. */
@Composable
fun SaldoBar(
    sessionId: String?,
    running: Boolean,
) {
    val sisa by BwSaldo.sisa.collectAsState()
    val jalan by BwSaldo.terpakaiJalan.collectAsState()
    val akhir by BwSaldo.terakhir.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { BwSaldo.refresh(paksa = false) }
    val s = sisa ?: return
    val tipis = s < BwSaldo.SALDO_TIPIS
    val warna = if (tipis) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    val ket =
        when {
            running && jalan > 0 -> "perintah ini ${BwSaldo.tok(jalan)}"
            !running && akhir?.sesi == sessionId && akhir != null -> "perintah tadi ${BwSaldo.tok(akhir!!.token)}"
            else -> BwSaldo.totalChat(sessionId).takeIf { it > 0 }?.let { "chat ini ${BwSaldo.tok(it)}" }
        }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { IsiSaldo.buka() }.padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Toll, contentDescription = null, tint = warna, modifier = Modifier.size(15.dp))
        Text(
            "Sisa ${IsiSaldo.token(s)}" + (ket?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.labelMedium,
            color = warna,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 6.dp),
        )
        if (tipis) {
            TextButton(onClick = { IsiSaldo.buka() }, modifier = Modifier.height(30.dp)) { Text("Isi token", style = MaterialTheme.typography.labelMedium) }
        }
    }
}
