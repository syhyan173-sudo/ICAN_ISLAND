package com.icansoft.island

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Menyimpan satu stacktrace terakhir ke file internal aplikasi agar crash
 * runtime (mis. di service overlay) bisa dibaca dan dilaporkan pengguna.
 * File dihapus setelah laporan ditutup. Tidak berisi isi notifikasi.
 */
object CrashLog {

    private const val FILE_NAME = "last_crash.txt"

    fun record(context: Context, thread: Thread, error: Throwable) {
        runCatching {
            val stack = StringWriter().also { sw ->
                PrintWriter(sw).use { error.printStackTrace(it) }
            }.toString()
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val version = runCatching {
                val pm = context.packageManager
                pm.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "?"
            val text = buildString {
                appendLine("Waktu: $stamp")
                appendLine("Perangkat: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
                appendLine("Versi: $version")
                appendLine("Thread: ${thread.name}")
                append(stack)
            }
            File(context.filesDir, FILE_NAME).writeText(text)
        }
    }

    fun read(context: Context): String? = runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (file.exists()) file.readText().takeIf { it.isNotBlank() } else null
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }
}
