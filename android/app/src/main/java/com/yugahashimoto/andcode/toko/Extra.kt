package com.yugahashimoto.andcode.toko

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yugahashimoto.andcode.BuildConfig
import com.yugahashimoto.andcode.core.diagnostics.CrashLog
import com.yugahashimoto.andcode.data.connection.SecureSettingsRepository
import com.yugahashimoto.andcode.feature.settings.GitHubAuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Pemberitahuan versi baru ([BwUpdate]) dan "Simpan ke GitHub" ([BwGitHub]). */
object BwExtra {
    internal lateinit var http: OkHttpClient
    internal lateinit var prefs: SharedPreferences
    internal lateinit var scope: CoroutineScope
    internal lateinit var app: Context
    private var ready = false

    fun init(context: Context, client: OkHttpClient, secure: SecureSettingsRepository, appScope: CoroutineScope) {
        app = context.applicationContext
        http = client.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
        prefs = app.getSharedPreferences("toko-extra", Context.MODE_PRIVATE)
        scope = appScope
        ready = true
        BwGitHub.init(secure, client)
        scope.launch(Dispatchers.IO) {
            runCatching { BwUpdate.cek() }
        }
    }

    internal val siap: Boolean get() = ready
}

/** Kartu versi baru. */
object BwUpdate {
    data class Versi(val nama: String, val kode: Int, val catatan: String, val halaman: String)

    private val flow = MutableStateFlow<Versi?>(null)
    val baru: StateFlow<Versi?> = flow.asStateFlow()

    /** 1.2.3 → 1002003, sama dengan versionCode di app/build.gradle.kts. */
    internal fun kodeVersi(v: String): Int? =
        Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").find(v)?.destructured?.let { (a, b, c) -> a.toInt() * 1_000_000 + b.toInt() * 1000 + c.toInt() }

    suspend fun cek() =
        withContext(Dispatchers.IO) {
            if (!BwExtra.siap) return@withContext
            val repo = Merek.PEMBARUAN.removePrefix("github:").takeIf { it.count { c -> c == '/' } == 1 } ?: return@withContext
            val req = Request.Builder().url("https://api.github.com/repos/$repo/releases/latest").header("Accept", "application/vnd.github+json").build()
            val o =
                runCatching { BwExtra.http.newCall(req).execute().use { r -> if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()) else null } }
                    .getOrNull() ?: return@withContext
            val nama = o.optString("tag_name").removePrefix("v")
            val kode = kodeVersi(nama) ?: return@withContext
            val v = Versi(nama, kode, "Unduh lalu pasang di atas versi lama. Akun dan proyekmu tetap.", o.optString("html_url"))
            val tutup = BwExtra.prefs.getInt("update_tutup", 0)
            flow.value = v.takeIf { it.halaman.startsWith("https://github.com/") && it.kode > BuildConfig.VERSION_CODE && it.kode != tutup }
        }

    fun tutup() {
        flow.value?.let { BwExtra.prefs.edit().putInt("update_tutup", it.kode).apply() }
        flow.value = null
    }
}

/** Login GitHub (device flow) langsung dari chat + perintah simpan proyek ke GitHub. */
object BwGitHub {
    const val PROMPT =
        "Simpan proyek yang sedang saya kerjakan ke GitHub saya. Pakai git dan token di variabel GH_TOKEN (jangan tampilkan tokennya). " +
            "Kalau belum ada repo untuk proyek ini, buat repo PRIVATE baru di akun GitHub saya lewat API GitHub dengan nama sesuai folder proyek, " +
            "tambahkan .gitignore (node_modules, .env, file rahasia), commit semua perubahan dengan pesan singkat bahasa Indonesia, lalu push. " +
            "Kalau repo sudah ada, cukup commit dan push. Di akhir berikan link repo GitHub-nya."

    sealed interface Langkah {
        data object Meminta : Langkah

        data class Kode(val kode: String, val alamat: String) : Langkah

        data class Selesai(val login: String) : Langkah

        data class Gagal(val pesan: String) : Langkah
    }

    private lateinit var auth: GitHubAuthRepository
    private lateinit var settings: SecureSettingsRepository

    /** Dipasang AndCodeApp: restart runtime lokal supaya kredensial git & GH_TOKEN terpasang. */
    var restartRuntime: (() -> Unit)? = null
    private val state = MutableStateFlow<Langkah?>(null)
    val langkah: StateFlow<Langkah?> = state.asStateFlow()
    private var job: Job? = null
    private var kirimSesudah: ((String) -> Unit)? = null

    internal fun init(
        secure: SecureSettingsRepository,
        client: OkHttpClient,
    ) {
        settings = secure
        auth = GitHubAuthRepository(settings = secure, client = client, clientId = BuildConfig.GITHUB_CLIENT_ID)
    }

    val tersambung: Boolean get() = BwExtra.siap && !settings.githubToken.isNullOrBlank()

    fun simpan(kirim: (String) -> Unit) {
        if (!BwExtra.siap) return
        if (tersambung) return kirim(PROMPT)
        kirimSesudah = kirim
        hubungkan()
    }

    fun hubungkan() {
        if (!auth.isConfigured) {
            state.value = Langkah.Gagal("Fitur GitHub tidak dinyalakan di aplikasi ini.")
            return
        }
        job?.cancel()
        state.value = Langkah.Meminta
        job =
            BwExtra.scope.launch {
                try {
                    val kode = auth.requestDeviceCode()
                    state.value = Langkah.Kode(kode.userCode, kode.verificationUri)
                    val token = auth.pollToken(kode.deviceCode, kode.intervalSeconds, kode.expiresInSeconds)
                    val akun = auth.refreshAccount(token) ?: error("verify")
                    auth.saveToken(token)
                    restartRuntime?.invoke()
                    state.value = Langkah.Selesai(akun.login)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    state.value = Langkah.Gagal(ramah(e))
                }
            }
    }

    fun tutup() {
        job?.cancel()
        job = null
        state.value = null
        kirimSesudah = null
    }

    /** Sesudah tersambung: kirim perintah simpan bila tadi dimulai dari tombol Simpan ke GitHub. */
    fun lanjut() {
        val k = kirimSesudah
        tutup()
        k?.invoke(PROMPT)
    }

    internal val adaLanjutan: Boolean get() = kirimSesudah != null

    /** Pesan galat bahasa awam (tanpa istilah teknis). */
    fun ramah(e: Throwable): String {
        val m = (e.message ?: "").lowercase()
        return when {
            e is java.io.IOException ->
                "Tidak bisa terhubung ke GitHub. Cek internet HP-mu lalu coba lagi."
            "denied" in m -> "Izin ditolak di GitHub. Coba lagi dan tekan tombol Authorize."
            "expired" in m || "timed out" in m -> "Kode sudah kedaluwarsa (15 menit). Tekan Coba lagi untuk kode baru."
            "verify" in m -> "Akun GitHub tidak bisa diperiksa. Coba lagi sebentar lagi."
            else -> "Gagal menghubungkan GitHub. Coba lagi sebentar lagi."
        }
    }
}

/** Ikon GitHub (simple-icons, CC0). */
internal val IkonGitHub: ImageVector by lazy {
    ImageVector.Builder("github", 24.dp, 24.dp, 24f, 24f)
        .addPath(
            addPathNodes(
                "M12 .297c-6.63 0-12 5.373-12 12 0 5.303 3.438 9.8 8.205 11.385.6.113.82-.258.82-.577 0-.285-.01-1.04-.015-2.04-3.338.724-4.042-1.61-4.042-1.61C4.422 18.07 3.633 17.7 3.633 17.7c-1.087-.744.084-.729.084-.729 1.205.084 1.838 1.236 1.838 1.236 1.07 1.835 2.809 1.305 3.495.998.108-.776.417-1.305.76-1.605-2.665-.3-5.466-1.332-5.466-5.93 0-1.31.465-2.38 1.235-3.22-.135-.303-.54-1.523.105-3.176 0 0 1.005-.322 3.3 1.23.96-.267 1.98-.399 3-.405 1.02.006 2.04.138 3 .405 2.28-1.552 3.285-1.23 3.285-1.23.645 1.653.24 2.873.12 3.176.765.84 1.23 1.91 1.23 3.22 0 4.61-2.805 5.625-5.475 5.92.42.36.81 1.096.81 2.22 0 1.606-.015 2.896-.015 3.286 0 .315.21.69.825.57C20.565 22.092 24 17.592 24 12.297c0-6.627-5.373-12-12-12",
            ),
            fill = SolidColor(Color.Black),
        ).build()
}

/** Tombol "Simpan ke GitHub" (di samping Terbitkan online). */
@Composable
fun SimpanGitHubButton(
    kirim: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!Merek.adaGitHub) return
    Surface(
        onClick = { BwGitHub.simpan(kirim) },
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(IkonGitHub, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("GitHub", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Lembar login GitHub (kode perangkat). Dipasang di BwSheets. */
@Composable
internal fun GitHubSheet() {
    val l by BwGitHub.langkah.collectAsState()
    val langkah = l ?: return
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { BwGitHub.tutup() },
        icon = { Icon(IkonGitHub, contentDescription = null, modifier = Modifier.size(28.dp)) },
        title = {
            Text(
                when (langkah) {
                    is BwGitHub.Langkah.Selesai -> "GitHub tersambung"
                    is BwGitHub.Langkah.Gagal -> "Belum tersambung"
                    else -> "Hubungkan GitHub"
                },
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                when (langkah) {
                    BwGitHub.Langkah.Meminta -> {
                        CircularProgressIndicator(Modifier.size(28.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Meminta kode dari GitHub…")
                    }
                    is BwGitHub.Langkah.Kode -> {
                        Text("1. Tekan Salin & buka GitHub\n2. Tempel kode ini, lalu tekan Continue dan Authorize", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            langkah.kode,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 30.sp,
                            letterSpacing = 3.sp,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(8.dp))
                            Text("Menunggu persetujuan di GitHub…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is BwGitHub.Langkah.Selesai ->
                        Text(
                            "Akun @${langkah.login} sudah tersambung. Sekarang AI bisa menyimpan dan push proyekmu ke GitHub." +
                                if (BwGitHub.adaLanjutan) "" else "\n\nTekan tombol GitHub di atas kotak ketik kapan saja untuk menyimpan proyek.",
                        )
                    is BwGitHub.Langkah.Gagal -> Text(langkah.pesan)
                }
            }
        },
        confirmButton = {
            when (langkah) {
                is BwGitHub.Langkah.Kode ->
                    Button(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Kode GitHub", langkah.kode))
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(langkah.alamat)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }) { Text("Salin & buka GitHub") }
                is BwGitHub.Langkah.Selesai ->
                    Button(onClick = { BwGitHub.lanjut() }) { Text(if (BwGitHub.adaLanjutan) "Simpan proyek sekarang" else "Selesai") }
                is BwGitHub.Langkah.Gagal -> Button(onClick = { BwGitHub.hubungkan() }) { Text("Coba lagi") }
                else -> {}
            }
        },
        dismissButton = {
            if (langkah !is BwGitHub.Langkah.Selesai) TextButton(onClick = { BwGitHub.tutup() }) { Text("Batal") }
        },
    )
}

/** Kartu "Versi baru tersedia" di atas kotak ketik. */
@Composable
fun UpdateBar() {
    val v by BwUpdate.baru.collectAsState()
    val versi = v ?: return
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Versi baru ${versi.nama} tersedia", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                if (versi.catatan.isNotBlank()) Text(versi.catatan, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
            TextButton(onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(versi.halaman)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }) { Text("Perbarui") }
            IconButton(onClick = { BwUpdate.tutup() }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Tutup", modifier = Modifier.size(18.dp))
            }
        }
    }
}
