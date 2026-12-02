package io.github.gwj0323.klang.dsp

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** 信号路径：逐级说明声音经过了什么，对应 Windows 版信号路径面板。 */
data class SignalInfo(
    val sourceMime: String? = null,
    val sourceRate: Int = 0,
    val sourceChannels: Int = 0,
    val sourceBitrate: Int = 0,
    val decodedEncoding: String? = null,
    val decodedRate: Int = 0,
    val outputEncoding: String? = null,
    val outputRate: Int = 0,
    val outputDevice: String? = null,
    val speed: Float = 1f,
)

/**
 * 音效参数的存取（界面线程写，音频线程读）。每次改动版本号加一，音频线程发现版本变了才重建滤波器。
 */
class DspController(context: Context) {
    private val prefs = context.getSharedPreferences("dsp", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<DspSettings> = _settings.asStateFlow()

    @Volatile
    var version = 0
        private set

    @Volatile
    var current: DspSettings = _settings.value
        private set

    private val _signal = MutableStateFlow(SignalInfo())
    val signal: StateFlow<SignalInfo> = _signal.asStateFlow()

    fun update(transform: (DspSettings) -> DspSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        current = next
        version++
        save(next)
    }

    fun updateSignal(transform: (SignalInfo) -> SignalInfo) {
        _signal.value = transform(_signal.value)
    }

    private fun save(s: DspSettings) = prefs.edit {
        putString(
            "s",
            JSONObject().put("on", s.enabled).put("g", JSONArray(s.gainsDb.map { it.toDouble() })).put("hp", s.headphone)
                .put("sp", s.spatial.name).put("sw", s.spatialWidth.toDouble()).put("sh", s.spatialHeight.toDouble())
                .put("vb", s.vocalBalance.toDouble()).put("rv", s.reverb.toDouble()).put("wm", s.warmth.toDouble())
                .toString(),
        )
    }

    private fun load(): DspSettings = runCatching {
        val o = JSONObject(prefs.getString("s", null)!!)
        val g = o.getJSONArray("g")
        DspSettings(
            enabled = o.optBoolean("on"),
            gainsDb = List(5) { g.optDouble(it, 0.0).toFloat() },
            headphone = o.optString("hp", "bypass"),
            spatial = runCatching { SpatialMode.valueOf(o.optString("sp")) }.getOrDefault(SpatialMode.Off),
            spatialWidth = o.optDouble("sw", 1.35).toFloat(),
            spatialHeight = o.optDouble("sh", 0.65).toFloat(),
            vocalBalance = o.optDouble("vb", 0.0).toFloat(),
            reverb = o.optDouble("rv", 0.0).toFloat(),
            warmth = o.optDouble("wm", 0.0).toFloat(),
        )
    }.getOrDefault(DspSettings())
}
