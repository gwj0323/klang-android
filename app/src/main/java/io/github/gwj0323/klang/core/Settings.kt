package io.github.gwj0323.klang.core

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 应用设置（SharedPreferences + StateFlow，界面直接观察）。 */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun bool(key: String, def: Boolean) = Pref(key, prefs.getBoolean(key, def)) { k, v -> putBoolean(k, v) }
    private fun string(key: String, def: String) = Pref(key, prefs.getString(key, def) ?: def) { k, v -> putString(k, v) }
    private fun int(key: String, def: Int) = Pref(key, prefs.getInt(key, def)) { k, v -> putInt(k, v) }
    private fun long(key: String, def: Long) = Pref(key, prefs.getLong(key, def)) { k, v -> putLong(k, v) }

    /** 联网查找本地歌曲的歌词。 */
    val onlineLyrics = bool("online_lyrics", true)

    /** 网易云首选音质：standard / higher / lossless / hires / jymaster。 */
    val neteaseQuality = string("netease_quality", "lossless")

    /** QQ 音乐首选音质：standard / higher / lossless。 */
    val qqQuality = string("qq_quality", "lossless")

    /** 云端音频缓存上限（MB），重启后生效。 */
    val cacheLimitMb = int("cache_limit_mb", 2048)

    /** 歌词显示翻译 / 罗马音。 */
    val showTranslation = bool("lyrics_translation", true)
    /** 逐字歌词：有逐字时间的歌按字点亮；关掉后所有歌都按普通逐行歌词显示。 */
    val wordLyrics = bool("lyrics_word", true)
    val showRoma = bool("lyrics_roma", false)

    /** 网易云账号资料（凭据本身在 SecureStore）。 */
    val neteaseUserId = long("netease_uid", 0)
    val neteaseNickname = string("netease_nick", "")
    val neteaseAvatar = string("netease_avatar", "")

    val qqNickname = string("qq_nick", "")

    /** B 站首选音质：standard / higher / lossless / dolby。 */
    val biliQuality = string("bili_quality", "lossless")
    val biliNickname = string("bili_nick", "")
    val biliAvatar = string("bili_avatar", "")

    /** 通知栏 / 锁屏 / 车载蓝牙的标题显示当前歌词（类似“状态栏歌词”）。 */
    val lyricsInNotification = bool("lyrics_in_notification", false)

    /** 队列播完后自动续播相似歌曲。 */
    val autoContinue = bool("auto_continue", true)

    /** 搜索历史（换行分隔，最近的在前）。 */
    val searchHistory = string("search_history", "")

    /** 操作触感反馈。 */
    val haptics = bool("haptics", true)

    /** 预见式返回：返回手势时页面跟着手指滑开 / 缩小，露出上一页；关闭后松手直接返回，没有跟手动画。 */
    val predictiveBack = bool("predictive_back", true)

    /** 界面强调色跟随当前歌曲封面。 */
    val coverTheme = bool("cover_theme", true)

    /** 深浅色：system（跟随系统）/ light / dark。 */
    val themeMode = string("theme_mode", "system")

    /** 底栏 / 迷你播放器用液态玻璃（关掉则用普通半透明底，更省电）。 */
    val liquidGlass = bool("liquid_glass", true)
    /** 液态玻璃的通透度 0..100：越大底色越淡、模糊越轻。 */
    val glassClarity = int("glass_clarity", 30)

    /** USB 独占（Android 14+ bit-perfect）：接 USB DAC 时绕过系统混音和重采样。 */
    val usbExclusive = bool("usb_exclusive", false)

    /** 拔出耳机 / 蓝牙断开时暂停。 */
    val pauseOnNoisy = bool("pause_on_noisy", true)

    /** 与其他应用同时播放（不申请音频焦点，导航、视频声音不会让这里暂停）。 */
    val mixWithOthers = bool("mix_with_others", false)

    /** 跳过歌曲里的静音片段。 */
    val skipSilence = bool("skip_silence", false)

    /** 播放 / 暂停时音量淡入淡出。 */
    val fadePlayPause = bool("fade_play_pause", true)

    /** 曲库打开时默认显示的页面（LibraryView 名）。 */
    val libraryDefaultView = string("library_default_view", "Playlists")

    /** 自动检查更新：每天最多一次，只提示正式版。 */
    val autoUpdateCheck = bool("auto_update_check", true)
    val lastUpdateCheck = long("last_update_check", 0)
    /** 用户选了“跳过”的版本，自动检查时不再提示。 */
    val skippedVersion = string("skipped_version", "")

    inner class Pref<T>(
        private val key: String,
        initial: T,
        private val writer: android.content.SharedPreferences.Editor.(String, T) -> Unit,
    ) {
        private val state = MutableStateFlow(initial)
        val flow: StateFlow<T> = state.asStateFlow()
        var value: T
            get() = state.value
            set(v) {
                state.value = v
                prefs.edit { writer(key, v) }
            }
    }
}
