package io.github.gwj0323.klang.playback

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import io.github.gwj0323.klang.dsp.DspController

/** 收集信号路径各级的格式（源文件 → 解码 → 输出），给“音效与信号路径”页面显示。 */
@UnstableApi
class SignalPathListener(context: Context, private val dsp: DspController) : AnalyticsListener {
    private val audioManager = context.getSystemService(AudioManager::class.java)

    override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
        dsp.updateSignal {
            it.copy(
                sourceMime = format.sampleMimeType,
                sourceRate = format.sampleRate.takeIf { r -> r != Format.NO_VALUE } ?: 0,
                sourceChannels = format.channelCount.takeIf { c -> c != Format.NO_VALUE } ?: 0,
                sourceBitrate = (format.averageBitrate.takeIf { b -> b != Format.NO_VALUE } ?: format.bitrate.takeIf { b -> b != Format.NO_VALUE }) ?: 0,
                outputDevice = currentDevice(),
            )
        }
    }

    override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
        dsp.updateSignal {
            it.copy(
                outputEncoding = encodingName(audioTrackConfig.encoding),
                outputRate = audioTrackConfig.sampleRate,
                outputDevice = currentDevice(),
            )
        }
    }

    override fun onPlaybackParametersChanged(eventTime: AnalyticsListener.EventTime, playbackParameters: PlaybackParameters) {
        dsp.updateSignal { it.copy(speed = playbackParameters.speed) }
    }

    /** 当前大概率在用的输出设备：USB > 蓝牙 > 有线耳机 > 扬声器。 */
    private fun currentDevice(): String {
        val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        fun has(vararg types: Int) = devices.firstOrNull { it.type in types }
        has(AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE)?.let { return "USB 音频：${it.productName}" }
        has(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET)?.let { return "蓝牙：${it.productName}" }
        has(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)?.let { return "有线耳机" }
        return "扬声器"
    }

    private fun encodingName(e: Int) = when (e) {
        C.ENCODING_PCM_16BIT -> "16 位整数"
        C.ENCODING_PCM_FLOAT -> "32 位浮点"
        C.ENCODING_PCM_24BIT -> "24 位整数"
        C.ENCODING_PCM_32BIT -> "32 位整数"
        else -> "编码 $e"
    }
}
