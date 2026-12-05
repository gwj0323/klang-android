package io.github.gwj0323.klang.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 设置页显示的 USB 独占状态。 */
data class UsbExclusiveState(
    /** 系统是否支持（Android 14+）。 */
    val supported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
    /** 当前连着的 USB 音频设备名。 */
    val device: String? = null,
    /** 独占已生效。 */
    val active: Boolean = false,
    /** 一句话说明：生效的格式，或者为什么没生效。 */
    val detail: String = "",
    /** 设备支持的独占格式（如 “44.1 kHz / 16 位”）。 */
    val formats: List<String> = emptyList(),
)

object UsbExclusiveStatus {
    private val _state = MutableStateFlow(UsbExclusiveState())
    val state: StateFlow<UsbExclusiveState> = _state.asStateFlow()
    internal fun set(s: UsbExclusiveState) { _state.value = s }
}

/**
 * USB 独占（bit-perfect）：Android 14 起，系统允许媒体应用为 USB 音频设备指定“比特完美”的混音器配置，
 * 此后系统不再重采样、不再混入其他声音，播放器输出的 PCM 原样送到 DAC。
 *
 * 混音器格式必须和播放器的 AudioTrack 完全一致，所以每次 AudioTrack 重建（换歌、采样率变化）都按新格式重新设置；
 * 设备不支持当前格式时就退回普通输出，并在设置页说明原因。
 */
@UnstableApi
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class UsbExclusive(context: Context, private val enabled: () -> Boolean) : AnalyticsListener {
    private val am = context.getSystemService(AudioManager::class.java)
    private val mediaAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private var track: AudioSink.AudioTrackConfig? = null
    private var applied: AudioDeviceInfo? = null
    private var appliedFormat: AudioFormat? = null

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    init {
        am.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
    }

    override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
        track = audioTrackConfig
        refresh()
    }

    /** 设置开关变化、设备插拔、换格式时调用。 */
    fun refresh() {
        val usb = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
        if (usb == null) {
            clear()
            UsbExclusiveStatus.set(UsbExclusiveState(detail = "未连接 USB 音频设备"))
            return
        }
        val name = usb.productName?.toString()?.ifBlank { null } ?: "USB 音频设备"
        val perfect = runCatching { am.getSupportedMixerAttributes(usb) }.getOrDefault(emptyList())
            .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
        val formats = perfect.map { describe(it.format) }.distinct()
        if (!enabled()) {
            clear()
            UsbExclusiveStatus.set(UsbExclusiveState(device = name, detail = "已关闭", formats = formats))
            return
        }
        if (perfect.isEmpty()) {
            clear()
            UsbExclusiveStatus.set(UsbExclusiveState(device = name, detail = "这个设备不支持独占输出", formats = formats))
            return
        }
        val cfg = track
        if (cfg == null) {
            UsbExclusiveStatus.set(UsbExclusiveState(device = name, detail = "开始播放后生效", formats = formats))
            return
        }
        val match = perfect.firstOrNull {
            it.format.sampleRate == cfg.sampleRate && it.format.encoding == platformEncoding(cfg.encoding) &&
                it.format.channelMask == cfg.channelConfig
        } ?: perfect.firstOrNull {
            // 声道掩码写法不同（比如 FRONT_LEFT|FRONT_RIGHT 与 STEREO）时按声道数比较
            it.format.sampleRate == cfg.sampleRate && it.format.encoding == platformEncoding(cfg.encoding) &&
                it.format.channelCount == Integer.bitCount(cfg.channelConfig)
        }
        val current = "${khz(cfg.sampleRate)} / ${bits(platformEncoding(cfg.encoding))}"
        if (match == null) {
            clear()
            UsbExclusiveStatus.set(UsbExclusiveState(device = name, detail = "设备不支持 $current，已退回普通输出", formats = formats))
            return
        }
        if (applied?.id == usb.id && appliedFormat == match.format) {
            UsbExclusiveStatus.set(UsbExclusiveState(device = name, active = true, detail = "独占中 · $current", formats = formats))
            return
        }
        val ok = runCatching { am.setPreferredMixerAttributes(mediaAttrs, usb, match) }.getOrDefault(false)
        if (ok) {
            applied = usb
            appliedFormat = match.format
            UsbExclusiveStatus.set(UsbExclusiveState(device = name, active = true, detail = "独占中 · $current", formats = formats))
        } else {
            clear()
            UsbExclusiveStatus.set(UsbExclusiveState(device = name, detail = "系统拒绝了独占请求", formats = formats))
        }
    }

    private fun clear() {
        val d = applied ?: return
        runCatching { am.clearPreferredMixerAttributes(mediaAttrs, d) }
        applied = null
        appliedFormat = null
    }

    fun release() {
        am.unregisterAudioDeviceCallback(deviceCallback)
        clear()
    }

    private fun platformEncoding(media3: Int): Int = when (media3) {
        C.ENCODING_PCM_16BIT -> AudioFormat.ENCODING_PCM_16BIT
        C.ENCODING_PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
        C.ENCODING_PCM_24BIT -> AudioFormat.ENCODING_PCM_24BIT_PACKED
        C.ENCODING_PCM_32BIT -> AudioFormat.ENCODING_PCM_32BIT
        else -> media3
    }

    private fun describe(f: AudioFormat) = "${khz(f.sampleRate)} / ${bits(f.encoding)}"

    private fun khz(rate: Int): String {
        val k = rate / 1000.0
        return if (k % 1.0 == 0.0) "${k.toInt()} kHz" else "${"%.1f".format(k)} kHz"
    }

    private fun bits(encoding: Int) = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> "16 位"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24 位"
        AudioFormat.ENCODING_PCM_32BIT -> "32 位"
        AudioFormat.ENCODING_PCM_FLOAT -> "32 位浮点"
        AudioFormat.ENCODING_PCM_8BIT -> "8 位"
        else -> "编码 $encoding"
    }
}
