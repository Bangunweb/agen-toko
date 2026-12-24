package com.yugahashimoto.andcode.toko

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.yugahashimoto.andcode.core.UrlLauncher
import com.yugahashimoto.andcode.ui.theme.AppShapes
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Isi saldo: halaman toko di browser (sesi masuk sudah ada di sana sejak login aplikasi). */
@SuppressLint("StaticFieldLeak")
object IsiSaldo {
    private var app: Context? = null

    fun init(context: Context) {
        app = context.applicationContext
    }

    fun buka() {
        app?.let { UrlLauncher.openUrl(it, Merek.ISI_SALDO) }
    }

    fun token(n: Long): String {
        val f = DecimalFormat("#,##0.#", DecimalFormatSymbols(Locale("id", "ID")))
        return when {
            n >= 1_000_000_000 -> f.format(n / 1e9) + " M token"
            n >= 1_000_000 -> f.format(n / 1e6) + " jt token"
            n >= 1_000 -> f.format(n / 1e3) + " rb token"
            else -> "$n token"
        }
    }
}

/** Lembar global di dalam tema aplikasi. */
@Composable
fun BwSheets() {
    GitHubSheet()
}

/** Baris menu samping "Isi saldo". */
@Composable
fun BillDrawerRow(onOpened: () -> Unit) {
    Surface(
        onClick = {
            onOpened()
            IsiSaldo.buka()
        },
        color = Color.Transparent,
        shape = AppShapes.md,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Toll, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Text("Isi saldo", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 12.dp))
        }
    }
}
