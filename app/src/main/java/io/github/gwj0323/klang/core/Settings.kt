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
    val showRoma = bool("lyrics_roma", false)

    /** 网易云账号资料（凭据本身在 SecureStore）。 */
    val neteaseUserId = long("netease_uid", 0)
    val neteaseNickname = string("netease_nick", "")
    val neteaseAvatar = string("netease_avatar", "")

    val qqNickname = string("qq_nick", "")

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
