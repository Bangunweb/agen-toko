package com.yugahashimoto.andcode.toko

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yugahashimoto.andcode.ui.theme.AppShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A program the agent left running in the sandbox: a bot, a dev server, a tunnel. */
data class RunningProcess(
    val pid: Int,
    val name: String,
    val command: String,
    val project: String?,
    val memoryMb: Int,
    val uptimeSeconds: Long,
)

/** Reads and stops the user's own long-running programs; OpenCode itself and its helpers are never listed. */
object ProcessManager {
    private val PROGRAMS = Regex("node|nodejs|python[0-9.]*|php[0-9]*|bun|deno|java|cloudflared|ruby|perl")

    fun list(runtimeDir: File): List<RunningProcess> {
        val workspace = runCatching { File(runtimeDir, "workspace").canonicalPath }.getOrNull()
        val uptime = SystemClock.elapsedRealtime() / 1000
        val hz = 100L
        val bootUptime = runCatching { File("/proc/uptime").readText().substringBefore(' ').toDouble().toLong() }.getOrDefault(uptime)
        return File("/proc").listFiles().orEmpty().mapNotNull { dir ->
            val pid = dir.name.toIntOrNull() ?: return@mapNotNull null
            if (pid == android.os.Process.myPid()) return@mapNotNull null
            val args = runCatching { File(dir, "cmdline").readBytes() }.getOrNull()
                ?.let { String(it).split('\u0000').filter(String::isNotEmpty) }.orEmpty()
            if (args.isEmpty()) return@mapNotNull null
            val program = args.first().substringAfterLast('/')
            if (!PROGRAMS.matches(program)) return@mapNotNull null
            val joined = args.joinToString(" ")
            if ("andcode-" in joined || "-mcp" in joined || "opencode" in program) return@mapNotNull null
            val cwd = runCatching { File(dir, "cwd").canonicalPath }.getOrNull()
            val project =
                if (workspace != null && cwd != null && cwd.startsWith(workspace)) {
                    cwd.removePrefix(workspace).trim('/').ifEmpty { "workspace" }
                } else {
                    null
                }
            val rssKb = runCatching { File(dir, "status").readLines().first { it.startsWith("VmRSS:") }.filter(Char::isDigit).toLong() }.getOrDefault(0L)
            val start = runCatching { File(dir, "stat").readText().substringAfterLast(')').trim().split(' ')[19].toLong() / hz }.getOrDefault(bootUptime)
            RunningProcess(
                pid = pid,
                name = friendlyName(program, args),
                command = args.drop(1).joinToString(" ").take(160),
                project = project,
                memoryMb = (rssKb / 1024).toInt(),
                uptimeSeconds = (bootUptime - start).coerceAtLeast(0),
            )
        }.sortedByDescending { it.memoryMb }
    }

    private fun friendlyName(program: String, args: List<String>): String {
        val joined = args.joinToString(" ")
        return when {
            "http.server" in joined -> "Server pratinjau"
            program == "cloudflared" -> "Tunnel internet (Cloudflare)"
            program.startsWith("node") -> "Node.js · " + (args.drop(1).firstOrNull { !it.startsWith("-") }?.substringAfterLast('/') ?: "aplikasi")
            program.startsWith("python") -> "Python · " + (args.drop(1).firstOrNull { !it.startsWith("-") }?.substringAfterLast('/') ?: "skrip")
            else -> program
        }
    }

    /** Stops [pid] and everything it started. */
    fun stop(pid: Int) {
        fun children(p: Int): List<Int> =
            runCatching { File("/proc/$p/task/$p/children").readText().trim().split(' ').mapNotNull(String::toIntOrNull) }.getOrDefault(emptyList())
        val all = mutableListOf<Int>()
        fun walk(p: Int) {
            children(p).forEach(::walk)
            all += p
        }
        walk(pid)
        all.forEach { runCatching { android.os.Process.killProcess(it) } }
    }

    private fun startupFile(runtimeDir: File) = File(runtimeDir, "workspace/.and-code/startup-commands.json")

    /** Commands that start again by themselves whenever the app opens. */
    fun autoStart(runtimeDir: File): List<String> =
        runCatching {
            val arr = JSONObject(startupFile(runtimeDir).readText()).optJSONArray("commands") ?: JSONArray()
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("command")?.takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())

    fun removeAutoStart(runtimeDir: File, command: String) {
        val file = startupFile(runtimeDir)
        runCatching {
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("commands") ?: return
            val kept = JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (item.optString("command") != command) kept.put(item)
            }
            root.put("commands", kept)
            file.writeText(root.toString(2))
        }
    }
}

private fun duration(seconds: Long): String =
    when {
        seconds < 60 -> "$seconds dtk"
        seconds < 3600 -> "${seconds / 60} mnt"
        seconds < 86400 -> "${seconds / 3600} jam ${seconds % 3600 / 60} mnt"
        else -> "${seconds / 86400} hari ${seconds % 86400 / 3600} jam"
    }

/** Counts the user's running programs every few seconds, for the badge that opens [ProcessManagerDialog]. */
@Composable
fun rememberRunningCount(): Int {
    val context = LocalContext.current
    var count by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val dir = File(context.filesDir, "runtime")
        while (true) {
            count = withContext(Dispatchers.IO) { ProcessManager.list(dir).size }
            delay(5000)
        }
    }
    return count
}

/** Full-screen list of what is running, with Stop, and of what starts by itself, with Turn off. */
@Composable
fun ProcessManagerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val dir = remember { File(context.filesDir, "runtime") }
    var processes by remember { mutableStateOf(emptyList<RunningProcess>()) }
    var auto by remember { mutableStateOf(emptyList<String>()) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        while (true) {
            processes = withContext(Dispatchers.IO) { ProcessManager.list(dir) }
            auto = withContext(Dispatchers.IO) { ProcessManager.autoStart(dir) }
            delay(3000)
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, end = 4.dp, top = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Proses berjalan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Bot dan server yang dibuat AI di HP ini. Hentikan yang tidak dipakai agar hemat baterai dan memori.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Tutup") }
                }
                LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp),
                ) {
                    if (processes.isEmpty()) {
                        item {
                            Text(
                                "Tidak ada bot atau server yang berjalan.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 24.dp),
                            )
                        }
                    }
                    items(processes, key = { it.pid }) { p ->
                        Surface(shape = AppShapes.lg, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("●", color = androidx.compose.ui.graphics.Color(0xFF3DD68C))
                                    Text(" ${p.name}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    listOfNotNull(p.project?.let { "Proyek $it" }, "berjalan ${duration(p.uptimeSeconds)}", "${p.memoryMb} MB").joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(p.command, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(
                                    onClick = {
                                        ProcessManager.stop(p.pid)
                                        tick++
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    shape = AppShapes.lg,
                                    modifier = Modifier.padding(top = 6.dp),
                                ) { Text("Hentikan") }
                            }
                        }
                    }
                    if (auto.isNotEmpty()) {
                        item {
                            Text("Jalan otomatis saat aplikasi dibuka", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp))
                            Text("Hentikan saja akan menyala lagi saat aplikasi dibuka. Matikan di sini agar tidak jalan otomatis.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(auto, key = { "auto-$it" }) { cmd ->
                            Surface(shape = AppShapes.lg, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(cmd, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    OutlinedButton(onClick = {
                                        ProcessManager.removeAutoStart(dir, cmd)
                                        tick++
                                    }, shape = AppShapes.lg) { Text("Matikan") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
