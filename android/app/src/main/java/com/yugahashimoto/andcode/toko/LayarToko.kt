package com.yugahashimoto.andcode.toko

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.yugahashimoto.andcode.R
import com.yugahashimoto.andcode.core.UrlLauncher
import com.yugahashimoto.andcode.runtime.LocalRuntimeStatus
import com.yugahashimoto.andcode.ui.components.InstallStepDetails
import com.yugahashimoto.andcode.ui.theme.AppShapes

/** The whole first run: connect the account, then the runtime installs by itself and chat opens. */
@Composable
fun TokoSetupScreen(
    connector: TokoConnector,
    runtimeStatus: LocalRuntimeStatus,
    onInstall: () -> Unit,
    onFinish: () -> Unit,
) {
    val state by connector.state.collectAsState()
    val connected = state is TokoState.Connected
    var asked by remember { mutableStateOf(false) }

    LaunchedEffect(connected, runtimeStatus) {
        if (!connected) return@LaunchedEffect
        when (runtimeStatus) {
            is LocalRuntimeStatus.Ready -> onFinish()
            is LocalRuntimeStatus.NotInstalled, is LocalRuntimeStatus.Stopped ->
                if (!asked) {
                    asked = true
                    onInstall()
                }
            else -> Unit
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Image(painterResource(R.drawable.bw_logo), contentDescription = null, modifier = Modifier.size(56.dp))
            Text(
                stringResource(R.string.bw_setup_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.bw_setup_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!connected) CaraKerja()
            StepRow(stringResource(R.string.bw_step_account), connected, true)
            if (!connected) {
                TokoLogin(connector, state)
                Text(
                    "Belum punya akun? Halaman yang terbuka bisa daftar pakai Google atau email. Sesudah menekan Izinkan, aplikasi terbuka lagi otomatis.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StepRow(stringResource(R.string.bw_step_install), runtimeStatus is LocalRuntimeStatus.Ready, connected)
            if (connected) {
                InstallStatus(runtimeStatus, onInstall)
            }
        }
    }
}

/** Tiga langkah untuk orang awam, tampil sebelum login. */
@Composable
private fun CaraKerja() {
    val langkah =
        listOf(
            "1" to ("Tulis idemu" to "Misalnya \"buatkan website toko kue dengan tombol WhatsApp\", atau pilih dari Ide Proyek."),
            "2" to ("AI yang membuat" to "AI menulis kodenya langsung di HP-mu dan menunjukkan hasilnya."),
            "3" to ("Lihat dan perbaiki" to "Buka pratinjaunya di aplikasi, lalu minta diubah sampai pas."),
        )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        langkah.forEach { (no, isi) ->
            Surface(shape = AppShapes.lg, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Surface(shape = AppShapes.pill, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                        Text(no, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
                    }
                    Column {
                        Text(isi.first, fontWeight = FontWeight.SemiBold)
                        Text(isi.second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun StepRow(
    text: String,
    done: Boolean,
    active: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(
            if (done) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        )
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = if (active) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InstallStatus(
    status: LocalRuntimeStatus,
    onInstall: () -> Unit,
) {
    when (status) {
        is LocalRuntimeStatus.Installing -> InstallStepDetails(step = status.step, overallProgress = status.progress)
        is LocalRuntimeStatus.Updating -> InstallStepDetails(step = status.step, overallProgress = status.progress)
        is LocalRuntimeStatus.Broken -> {
            Text(status.reason, color = MaterialTheme.colorScheme.error)
            WideButton(stringResource(R.string.bw_retry), onInstall)
        }
        is LocalRuntimeStatus.UnsupportedAbi -> Text(stringResource(R.string.bw_unsupported), color = MaterialTheme.colorScheme.error)
        else -> Busy(stringResource(R.string.bw_preparing))
    }
    if (status !is LocalRuntimeStatus.UnsupportedAbi) {
        Text(
            stringResource(R.string.bw_install_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TokoLogin(
    connector: TokoConnector,
    state: TokoState,
) {
    val context = LocalContext.current
    var showKey by rememberSaveable { mutableStateOf(false) }
    // Plain remember: a key must not be written into the saved instance state.
    var key by remember { mutableStateOf("") }
    var openedCode by rememberSaveable { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (state) {
            is TokoState.Waiting -> {
                LaunchedEffect(state.userCode) {
                    if (openedCode != state.userCode) {
                        openedCode = state.userCode
                        UrlLauncher.openUrl(context, state.url)
                    }
                }
                Surface(shape = AppShapes.lg, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.bw_waiting), style = MaterialTheme.typography.bodyMedium)
                        SelectionContainer {
                            Text(
                                state.userCode,
                                style = MaterialTheme.typography.headlineMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                WideButton(stringResource(R.string.bw_open_browser)) { UrlLauncher.openUrl(context, state.url) }
                TextButton(onClick = connector::cancel) { Text(stringResource(R.string.cancel)) }
            }
            TokoState.Starting, TokoState.Checking -> Busy(stringResource(R.string.bw_checking))
            else -> {
                if (state is TokoState.Failed) Text(state.message, color = MaterialTheme.colorScheme.error)
                WideButton(stringResource(R.string.bw_login), connector::login)
                if (showKey) {
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.bw_key_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    OutlinedButton(
                        onClick = { connector.useKey(key) },
                        enabled = key.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.bw_key_use)) }
                } else {
                    TextButton(onClick = { showKey = true }) { Text(stringResource(R.string.bw_key_have)) }
                }
            }
        }
    }
}

@Composable
fun TokoAccountScreen(
    connector: TokoConnector,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val state by connector.state.collectAsState()
    val current = state
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.nav_back))
            }
            Text(stringResource(R.string.bw_account), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (current is TokoState.Connected) {
                StepRow(stringResource(R.string.bw_connected) + current.name?.let { " · $it" }.orEmpty(), true, true)
                WideButton(stringResource(R.string.bw_balance)) { UrlLauncher.openUrl(context, TokoConnector.ACCOUNT_URL) }
                OutlinedButton(onClick = connector::disconnect, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.bw_disconnect), color = MaterialTheme.colorScheme.error)
                }
            } else {
                TokoLogin(connector, current)
            }
        }
    }
}

@Composable
private fun WideButton(
    text: String,
    onClick: () -> Unit,
) {
    Button(onClick = onClick, shape = AppShapes.lg, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Busy(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        Text(text)
    }
}

/** Balance or key problems, with the one button that fixes them. */
@Composable
internal fun TokoErrorCard(kind: TokoError) {
    val context = LocalContext.current
    val (title, body, action) =
        when (kind) {
            TokoError.SALDO -> Triple("Saldo token habis", "AI berhenti karena saldo token akunmu tidak cukup. Angka \"perlu sekitar\" di pesan galat hanya untuk SATU langkah; satu tugas agen bisa butuh puluhan langkah. Isi saldo secukupnya, atau pilih model Swift yang jauh lebih hemat, lalu kirim lagi perintahmu. Pekerjaan yang sudah jadi tetap tersimpan.", "Isi saldo")
            TokoError.KUNCI -> Triple("Akun perlu disambungkan ulang", "Kunci di HP ini sudah tidak aktif. Buka Pengaturan, Akun, lalu putuskan dan masuk lagi.", "Buka akun")
        }
    Surface(
        shape = AppShapes.lg,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { UrlLauncher.openUrl(context, if (kind == TokoError.SALDO) TokoConnector.TOPUP_URL else TokoConnector.ACCOUNT_URL) }, shape = AppShapes.lg) {
                Text(action, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
