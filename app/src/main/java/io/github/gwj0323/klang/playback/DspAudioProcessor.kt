package io.github.gwj0323.klang.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.gwj0323.klang.dsp.DspController
import io.github.gwj0323.klang.dsp.KlangDsp
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * 把 Klang 的音效链接进 Media3 的音频处理管线。
 * 音效关闭时 16 位 PCM 原样拷贝（逐字节一致）；开启时转成浮点处理，再软限幅回 16 位。
 */
@UnstableApi
class DspAudioProcessor(private val controller: DspController) : BaseAudioProcessor() {

    private var dsp: KlangDsp? = null
    private var appliedVersion = -1
    private var inputFloat = false
    private var channels = 2
    private val frame = FloatArray(2)
    private var extraChannels = FloatArray(0)
    private var scratch: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        inputFloat = enc == C.ENCODING_PCM_FLOAT
        channels = inputAudioFormat.channelCount
        extraChannels = FloatArray(maxOf(0, channels - 2))
        dsp = KlangDsp(inputAudioFormat.sampleRate.toDouble())
        appliedVersion = -1
        controller.updateSignal {
            it.copy(decodedEncoding = if (inputFloat) "32 位浮点" else "16 位整数", decodedRate = inputAudioFormat.sampleRate)
        }
        return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, C.ENCODING_PCM_16BIT)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytesPerSample = if (inputFloat) 4 else 2
        val size = inputBuffer.remaining()
        val frames = size / (bytesPerSample * channels)
        // Media3 可能把本处理器上一轮的输出缓冲区原样当作输入交回来（同一个对象）；
        // 而 replaceOutputBuffer 会清空那块缓冲区。所以先把输入整块拷到独立的暂存区，再写输出。
        if (scratch.capacity() < size) scratch = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
        scratch.clear()
        scratch.put(inputBuffer)
        scratch.flip()
        val input = scratch

        val out = replaceOutputBuffer(frames * channels * 2)
        val settings = controller.current

        if (!settings.enabled && !inputFloat) {
            // 旁路：原样拷贝
            out.put(input)
            out.flip()
            return
        }

        val d = dsp!!
        if (controller.version != appliedVersion) {
            d.apply(settings)
            appliedVersion = controller.version
        }
        val extra = extraChannels
        for (i in 0 until frames) {
            // 读一帧：前两个声道进音效链，其余声道原样（不在循环里分配内存，避免 GC 造成爆音）
            for (c in 0 until channels) {
                val v = if (inputFloat) input.float else input.short / 32768f
                when {
                    c == 0 -> frame[0] = v
                    c == 1 -> frame[1] = v
                    else -> extra[c - 2] = v
                }
            }
            if (channels == 1) frame[1] = frame[0]
            if (settings.enabled) d.process(frame)
            out.putShort(toShort(frame[0]))
            if (channels >= 2) out.putShort(toShort(frame[1]))
            for (e in extra) out.putShort(toShort(e))
        }
        out.flip()
    }

    override fun onFlush() {
        dsp?.reset()
    }

    override fun onReset() {
        dsp = null
    }

    private fun toShort(v: Float): Short = (v.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
}
