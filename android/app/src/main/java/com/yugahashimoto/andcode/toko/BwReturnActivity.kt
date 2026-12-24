package com.yugahashimoto.andcode.toko

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * aplikasi://masuk — halaman "Aplikasi tersambung" di browser membuka ini sesudah pengguna menekan
 * Izinkan. Hanya membawa aplikasi ini kembali ke depan (task yang sudah ada, tanpa layar
 * baru); login sendiri sudah diselesaikan polling device flow di [TokoConnector.login].
 */
class BwReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        }
        finish()
    }
}
