package com.yugahashimoto.andcode.toko

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yugahashimoto.andcode.feature.chat.ChatMessage
import com.yugahashimoto.andcode.feature.chat.ChatPart
import com.yugahashimoto.andcode.feature.chat.ToolStatus
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

private val Indigo = Color(Merek.WARNA)
private val IndigoSoft = Color(Merek.WARNA_GELAP)
private val Done = Color(0xFF3DD68C)
private val Fail = Color(0xFFFF6B70)
private val json = Json { ignoreUnknownKeys = true; isLenient = true }

/** One line of the work list: what the agent did, in plain Indonesian. */
internal data class WorkStep(val label: String, val status: ToolStatus)

internal data class WorkState(val title: String, val detail: String?, val steps: List<WorkStep>, val startedAt: Long)

/** What the agent is doing in the current turn, read from the parts after the last user message. */
internal fun workState(messages: List<ChatMessage>): WorkState {
    val lastUser = messages.indexOfLast { it.isUser }
    val turn = if (lastUser >= 0) messages.drop(lastUser + 1) else messages.takeLast(1)
    val startedAt = messages.getOrNull(lastUser)?.timestamp ?: System.currentTimeMillis()
    val parts = turn.flatMap { it.parts }
    val steps =
        parts.filterIsInstance<ChatPart.Tool>().map { tool ->
            WorkStep(friendlyToolLabel(tool), tool.status)
        }
    val last = parts.lastOrNull()
    val running = parts.filterIsInstance<ChatPart.Tool>().lastOrNull { it.status == ToolStatus.RUNNING || it.status == ToolStatus.PENDING }
    return when {
        running != null && last === running -> WorkState(friendlyToolLabel(running), null, steps, startedAt)
        last is ChatPart.Reasoning ->
            WorkState("Sedang berpikir", last.text.lineSequence().map(String::trim).lastOrNull { it.isNotEmpty() }?.removePrefix("**")?.removeSuffix("**"), steps, startedAt)
        last is ChatPart.Text && last.text.isNotBlank() -> WorkState("Menulis jawaban", null, steps, startedAt)
        steps.isNotEmpty() -> WorkState("Menentukan langkah berikutnya", null, steps, startedAt)
        else -> WorkState("Sedang berpikir", "Memahami permintaanmu", steps, startedAt)
    }
}

internal fun friendlyToolLabel(tool: ChatPart.Tool): String {
    val input = runCatching { json.parseToJsonElement(tool.input.orEmpty()) as? JsonObject }.getOrNull()
    fun arg(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key -> runCatching { input?.get(key)?.jsonPrimitive?.content }.getOrNull()?.takeIf(String::isNotBlank) }
    val file = arg("filePath", "file_path", "path")?.substringAfterLast('/')
    val name = tool.name.lowercase()
    return when {
        name == "read" -> "Membaca ${file ?: "file"}"
        name == "write" -> "Menulis ${file ?: "file"}"
        name == "edit" || name == "multiedit" || name == "patch" || name == "apply_patch" -> "Mengubah ${file ?: "file"}"
        name == "bash" -> arg("description")?.let { "Menjalankan: ${it.take(60)}" } ?: "Menjalankan perintah ${arg("command")?.take(40).orEmpty()}".trim()
        name == "glob" || name == "list" || name == "ls" -> "Melihat isi folder"
        name == "grep" -> "Mencari \"${arg("pattern")?.take(30).orEmpty()}\" di file"
        name == "webfetch" -> "Membuka ${arg("url")?.substringAfter("://")?.substringBefore('/') ?: "halaman web"}"
        name == "websearch" -> "Mencari di internet"
        name == "todowrite" -> "Menyusun daftar tugas"
        name == "todoread" -> "Memeriksa daftar tugas"
        name == "task" -> "Meminta bantuan agen pembantu"
        name == "question" -> "Menunggu jawabanmu"
        name.contains("browser_preview") || name.contains("browser_show") -> "Menampilkan pratinjau"
        else -> tool.title?.takeIf(String::isNotBlank)?.take(60) ?: tool.name
    }
}

/** Replaces the plain "Processing" / "Thinking" labels with a card that says what is happening. */
@Composable
fun AgentWorkCard(
    messages: List<ChatMessage>,
    modifier: Modifier = Modifier,
) {
    val state = remember(messages) { workState(messages) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val seconds = ((now - state.startedAt) / 1000).coerceAtLeast(0)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, IndigoSoft.copy(alpha = 0.28f)),
    ) {
        Column(
            Modifier
                .background(Brush.verticalGradient(listOf(Indigo.copy(alpha = 0.16f), Color.Transparent)))
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                BuildingLogo()
                Column(Modifier.weight(1f)) {
                    Text(state.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub =
                        state.detail ?: if (state.steps.isNotEmpty()) "Langkah ${state.steps.size}" else null
                    if (sub != null) {
                        Text(
                            sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    "%d:%02d".format(seconds / 60, seconds % 60),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = IndigoSoft,
                )
            }
            ShimmerBar(Modifier.padding(top = 14.dp, bottom = if (state.steps.isEmpty()) 0.dp else 12.dp))
            val shown = state.steps.takeLast(MAX_STEPS)
            val hidden = state.steps.size - shown.size
            if (hidden > 0) {
                Text("+$hidden langkah sebelumnya", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                shown.forEach { step -> StepLine(step) }
            }
        }
    }
}

@Composable
private fun StepLine(step: WorkStep) {
    val (mark, color) =
        when (step.status) {
            ToolStatus.COMPLETED -> "✓" to Done
            ToolStatus.ERROR -> "✕" to Fail
            ToolStatus.RUNNING, ToolStatus.PENDING -> "›" to MaterialTheme.colorScheme.onSurface
            ToolStatus.UNKNOWN -> "·" to MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(mark, color = color, fontFamily = FontFamily.Monospace, modifier = Modifier.width(14.dp))
        Text(
            step.label,
            style = MaterialTheme.typography.bodySmall,
            color = if (step.status == ToolStatus.COMPLETED) color.copy(alpha = 0.9f) else color,
            fontWeight = if (step.status == ToolStatus.RUNNING || step.status == ToolStatus.PENDING) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Ikon toko yang berdenyut selama AI bekerja. */
@Composable
private fun BuildingLogo() {
    val t = rememberInfiniteTransition(label = "kerja")
    val skala by t.animateFloat(0.88f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "skala")
    androidx.compose.foundation.Image(
        androidx.compose.ui.res.painterResource(com.yugahashimoto.andcode.R.drawable.bw_logo),
        contentDescription = null,
        modifier = Modifier.size(44.dp).graphicsLayer { scaleX = skala; scaleY = skala }.clip(RoundedCornerShape(12.dp)),
    )
}

@Composable
private fun ShimmerBar(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "bar")
    val x by t.animateFloat(-0.4f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "x")
    Box(modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(IndigoSoft.copy(alpha = 0.15f))) {
        Canvas(Modifier.fillMaxWidth().height(3.dp)) {
            val w = size.width * 0.4f
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, IndigoSoft, Color.Transparent), startX = x * size.width, endX = x * size.width + w),
                topLeft = Offset(x * size.width, 0f),
                size = Size(w, size.height),
            )
        }
    }
}

private const val MAX_STEPS = 6

/** Router messages about balance or the key, turned into something a non-programmer can act on. */
internal enum class TokoError { SALDO, KUNCI }

internal fun tokoError(message: String?): TokoError? {
    val m = message.orEmpty().lowercase()
    return when {
        "saldo token" in m || "insufficient" in m || "isi ulang" in m -> TokoError.SALDO
        "kunci ditolak" in m || "invalid api key" in m || "kunci api" in m && "cabut" in m -> TokoError.KUNCI
        else -> null
    }
}
