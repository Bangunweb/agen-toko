package com.yugahashimoto.andcode.toko

import com.yugahashimoto.andcode.BuildConfig

/** Identitas aplikasi toko. Semua nilainya dari merek.json (lihat app/build.gradle.kts); jangan diisi di sini. */
object Merek {
    const val NAMA = BuildConfig.MEREK_NAMA

    /** Alamat toko, tanpa garis miring akhir: login, isi saldo, dan gerbang AI (/v1) ada di alamat ini. */
    const val SITE = BuildConfig.MEREK_TOKO
    const val ROUTER = "$SITE/v1"
    const val ISI_SALDO = "$SITE/dasbor/beli"
    const val PEMAKAIAN = "$SITE/dasbor/pemakaian"

    /** Warna merek (0xAARRGGBB): di tema terang, dan versi lebih terang untuk tema gelap. */
    const val WARNA = BuildConfig.MEREK_WARNA
    const val WARNA_GELAP = BuildConfig.MEREK_WARNA_GELAP
    const val WARNA_CERAH = BuildConfig.MEREK_WARNA_CERAH
    const val WARNA_TEKS = BuildConfig.MEREK_WARNA_TEKS

    /** github:pemilik/repo yang merilis APK ini; kosong = tanpa pemberitahuan versi baru. */
    const val PEMBARUAN = BuildConfig.MEREK_PEMBARUAN
    val adaGitHub: Boolean get() = BuildConfig.GITHUB_CLIENT_ID.isNotBlank()
}
