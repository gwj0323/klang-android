package io.github.gwj0323.klang.core

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本地崩溃日志：未捕获异常写到应用私有目录（最多保留 10 份），设置里可以导出分享给开发者。
 * 只记录在本机，不会自动上传。
 */
object CrashLog {
    private const val MAX_FILES = 10

    fun dir(context: Context) = File(context.filesDir, "crash")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { write(app, thread, e) }
            previous?.uncaughtException(thread, e)
        }
    }

    private fun write(context: Context, thread: Thread, e: Throwable) {
        val d = dir(context).apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        val sw = StringWriter()
        PrintWriter(sw).use { pw ->
            pw.println("Klang crash $stamp")
            pw.println("App ${versionName(context)} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
            pw.println("Thread: ${thread.name}")
            pw.println()
            e.printStackTrace(pw)
        }
        File(d, "crash-$stamp.txt").writeText(sw.toString())
        d.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MAX_FILES)?.forEach { it.delete() }
    }

    fun count(context: Context): Int = dir(context).listFiles()?.size ?: 0

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }

    /** 把所有日志合成一个文件，返回分享用的 Intent；没有日志时返回 null。 */
    fun shareIntent(context: Context): Intent? {
        val files = dir(context).listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        if (files.isEmpty()) return null
        val out = File(context.cacheDir, "share/klang-crash-log.txt").apply { parentFile?.mkdirs() }
        out.writeText(files.joinToString("\n\n" + "=".repeat(40) + "\n\n") { it.readText() })
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", out)
        return Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Klang 崩溃日志")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun versionName(context: Context) =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
}
