package io.github.gwj0323.klang.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** 一个新版本。url 优先是安装包的下载地址，没有就是发布页。 */
data class UpdateInfo(val version: String, val notes: String, val url: String)

/** 查 GitHub 上最新的正式版（测试版不提示）。只读公开的发布信息，不带任何账号或设备信息。 */
class UpdateChecker(context: Context, private val http: OkHttpClient, private val settings: Settings) {
    val currentVersion: String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

    /** 等用户处理的新版本，界面据此弹窗。 */
    private val _available = MutableStateFlow<UpdateInfo?>(null)
    val available: StateFlow<UpdateInfo?> = _available.asStateFlow()

    private val running = AtomicBoolean(false)

    /** 回到前台时调用：每天最多成功查一次；没网就静默放弃，下次再试。 */
    suspend fun autoCheck() {
        if (!settings.autoUpdateCheck.value) return
        val since = System.currentTimeMillis() - settings.lastUpdateCheck.value
        if (since in 0 until DAY_MS || !running.compareAndSet(false, true)) return
        try {
            val info = runCatching { fetchNewer() }.getOrElse { return }
            settings.lastUpdateCheck.value = System.currentTimeMillis()
            if (info != null && info.version != settings.skippedVersion.value) _available.value = info
        } finally {
            running.set(false)
        }
    }

    /** 手动检查：跳过过的版本也会再提示。返回有没有新版本，连不上时抛异常。 */
    suspend fun checkNow(): Boolean {
        val info = fetchNewer()
        settings.lastUpdateCheck.value = System.currentTimeMillis()
        _available.value = info
        return info != null
    }

    fun later() { _available.value = null }

    fun skip() {
        _available.value?.let { settings.skippedVersion.value = it.version }
        _available.value = null
    }

    private suspend fun fetchNewer(): UpdateInfo? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Klang-Android")
            .build()
        val body = http.newCall(req).execute().use { rsp ->
            if (!rsp.isSuccessful) throw IOException("GitHub 返回 ${rsp.code}")
            rsp.body.string()
        }
        parse(body)?.takeIf { isNewer(it.version, currentVersion) }
    }

    companion object {
        private const val API = "https://api.github.com/repos/gwj0323/klang-android/releases/latest"
        private const val DAY_MS = 86_400_000L

        fun parse(json: String): UpdateInfo? {
            val o = JSONObject(json)
            val version = o.optString("tag_name").removePrefix("v").ifEmpty { return null }
            val assets = o.optJSONArray("assets")
            val apk = (0 until (assets?.length() ?: 0)).mapNotNull { assets?.optJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") }?.optString("browser_download_url")
            return UpdateInfo(version, plainNotes(o.optString("body")), apk?.ifEmpty { null } ?: o.optString("html_url"))
        }

        /** 去掉更新说明里的 Markdown 标记。 */
        private fun plainNotes(md: String): String = md.lines().joinToString("\n") { l ->
            val t = l.trim()
            when {
                t.startsWith("#") -> t.trimStart('#').trim()
                t.startsWith("- ") -> "· " + t.drop(2)
                else -> t
            }.replace("**", "").replace("`", "")
        }.trim()

        /** 按数字逐段比较：0.10.0 比 0.9.1 新。 */
        fun isNewer(remote: String, local: String): Boolean {
            fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(remote)
            val b = parts(local)
            for (i in 0 until maxOf(a.size, b.size)) {
                val d = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
                if (d != 0) return d > 0
            }
            return false
        }
    }
}
