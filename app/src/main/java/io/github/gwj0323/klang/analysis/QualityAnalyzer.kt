package io.github.gwj0323.klang.analysis

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** 一次无损真伪检测的结果，对应 Windows 版 AuthResult。 */
data class AuthResult(
    /** ok / lossy（有损转码）/ upsampled（升采样）/ padded（位深填充）。 */
    val verdict: String,
    val cutoffHz: Float,
    val effectiveBits: Int,
    val claimedBits: Int,
    val sampleRate: Int,
    val mime: String,
    /** 平均频谱（dB），等间隔 0 ~ Nyquist，约 400 点。 */
    val spectrumDb: FloatArray,
    val nyquistHz: Float,
) {
    val verdictText: String
        get() = when (verdict) {
            "lossy" -> "疑似有损转码：高频在 ${"%.1f".format(cutoffHz / 1000)} kHz 处被截断（常见于 MP3 / AAC 转成的无损文件）"
            "upsampled" -> "疑似升采样：内容只到 ${"%.1f".format(cutoffHz / 1000)} kHz，像是 CD / 48k 音质转成的 Hi-Res"
            "padded" -> "疑似位深填充：标称 ${claimedBits} 位，实际只有 16 位有效"
            else -> if (cutoffHz > 0) "未见明显异常（${"%.1f".format(cutoffHz / 1000)} kHz 附近有衰减，可能是母带本身的特性）" else "未见明显异常：高频没有被一刀切"
        }
}

/**
 * 无损文件的真伪检测，算法与 Windows 版 QualityAnalysisService 相同：
 * 取 20% / 50% / 80% 处各 8 秒算平均频谱，找高频的“悬崖”；24 位文件再看最低 8 位是否恒为 0。
 * 解码用系统 MediaCodec（尽量要求浮点输出，才能看到 24 位的低位）。检测是启发式的，只说“疑似”。
 */
object QualityAnalyzer {
    private const val N = 8192

    suspend fun analyze(context: Context, uri: Uri, durationMs: Long): AuthResult? = withContext(Dispatchers.Default) {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: return@withContext null
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME)!!
            val sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val claimedBits = when {
                fmt.containsKey("bits-per-sample") -> fmt.getInteger("bits-per-sample")
                fmt.containsKey(MediaFormat.KEY_PCM_ENCODING) && fmt.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                else -> 16
            }
            val durS = durationMs / 1000.0
            val starts = if (durS >= 30) listOf(durS * 0.2, durS * 0.5, durS * 0.8) else listOf(maxOf(0.0, durS * 0.15))

            val codec = MediaCodec.createDecoderByType(mime)
            fmt.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT)
            codec.configure(fmt, null, null, 0)
            codec.start()

            val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }
            val power = DoubleArray(N / 2)
            var frames = 0
            val re = FloatArray(N)
            val im = FloatArray(N)
            var nonZero = 0L
            var lowBitsZero = 0L
            var floatOut = false

            try {
                for (s0 in starts) {
                    if (s0 + 1 > durS) continue
                    coroutineContext.ensureActive()
                    ex.seekTo((s0 * 1_000_000).roundToLong(), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    codec.flush()
                    val need = (sr * min(8.0, maxOf(2.0, durS - s0 - 0.5))).toInt()
                    val mono = FloatArray(need)
                    var got = 0
                    var inputDone = false
                    val info = MediaCodec.BufferInfo()
                    var idle = 0
                    while (got < need && idle < 200) {
                        if (!inputDone) {
                            val ii = codec.dequeueInputBuffer(5_000)
                            if (ii >= 0) {
                                val buf = codec.getInputBuffer(ii)!!
                                val n = ex.readSampleData(buf, 0)
                                if (n < 0) {
                                    codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                                    ex.advance()
                                }
                            }
                        }
                        val oi = codec.dequeueOutputBuffer(info, 5_000)
                        when {
                            oi >= 0 -> {
                                idle = 0
                                val outFmt = codec.getOutputFormat(oi)
                                val ch = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                val enc = if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                                floatOut = enc == AudioFormat.ENCODING_PCM_FLOAT
                                val ob = codec.getOutputBuffer(oi)!!.order(ByteOrder.nativeOrder())
                                ob.position(info.offset)
                                ob.limit(info.offset + info.size)
                                if (floatOut) {
                                    val fb = ob.asFloatBuffer()
                                    while (fb.remaining() >= ch && got < need) {
                                        var sum = 0f
                                        repeat(ch) {
                                            val v = fb.get()
                                            sum += v
                                            val q = Math.round(v * 8388608f).toLong()
                                            if (q != 0L) { nonZero++; if (q and 0xFF == 0L) lowBitsZero++ }
                                        }
                                        mono[got++] = sum / ch
                                    }
                                } else {
                                    val sb = ob.asShortBuffer()
                                    while (sb.remaining() >= ch && got < need) {
                                        var sum = 0f
                                        repeat(ch) { sum += sb.get() / 32768f }
                                        mono[got++] = sum / ch
                                    }
                                }
                                codec.releaseOutputBuffer(oi, false)
                                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                            }
                            else -> idle++
                        }
                    }

                    var off = 0
                    while (off + N <= got) {
                        var e = 0.0
                        for (i in 0 until N) {
                            val x = mono[off + i]
                            e += x * x
                            re[i] = x * window[i]
                            im[i] = 0f
                        }
                        if (sqrt(e / N) >= 1e-4) {
                            fft(re, im)
                            for (k in 1 until N / 2) power[k] += (re[k] * re[k] + im[k] * im[k]).toDouble()
                            frames++
                        }
                        off += N / 2
                    }
                }
            } finally {
                runCatching { codec.stop() }
                codec.release()
            }
            if (frames < 8) return@withContext null

            val nyq = sr / 2.0
            val binHz = sr.toDouble() / N
            val db = FloatArray(N / 2)
            for (k in 1 until N / 2) db[k] = (10 * log10(power[k] / frames + 1e-20)).toFloat()
            db[0] = db[1]
            val half = maxOf(1, (125 / binHz).toInt())
            val sm = FloatArray(N / 2) { k ->
                val a = maxOf(0, k - half)
                val b = minOf(N / 2 - 1, k + half)
                var acc = 0.0
                for (j in a..b) acc += db[j]
                (acc / (b - a + 1)).toFloat()
            }
            fun level(f0: Double, f1: Double): Float {
                val a = (f0 / binHz).toInt().coerceIn(0, N / 2 - 1)
                val b = (f1 / binHz).toInt().coerceIn(a, N / 2 - 1)
                var acc = 0.0
                for (j in a..b) acc += sm[j]
                return (acc / (b - a + 1)).toFloat()
            }
            val reference = level(200.0, 4000.0)
            val scanTo = minOf(nyq - 900, 23800.0)
            var bestF = 0.0
            var bestDrop = 0f
            var f = 12000.0
            while (f <= scanTo) {
                val drop = level(f - 800, f - 200) - level(f + 200, f + 800)
                if (drop > bestDrop) { bestDrop = drop; bestF = f }
                f += binHz * 2
            }
            val aboveMean = if (bestF > 0) level(bestF + 300, minOf(nyq - 100, bestF + 3000)) else 0f
            val cliff = bestF > 0 && bestDrop >= 22f && aboveMean < reference - 50f

            var bits = claimedBits
            if (floatOut && claimedBits > 16 && nonZero > 20000 && lowBitsZero >= nonZero * 0.999) bits = 16

            var verdict = "ok"
            if (cliff) {
                if (sr <= 48000 && bestF < nyq - 900) verdict = "lossy"
                else if (sr >= 88200 && bestF < 24500) verdict = "upsampled"
            }
            if (verdict == "ok" && bits == 16 && claimedBits > 16) verdict = "padded"

            val pts = 400
            val plot = FloatArray(pts) { i -> sm[minOf(N / 2 - 1, (i.toLong() * (N / 2) / pts).toInt())] }
            AuthResult(verdict, if (cliff) bestF.toFloat() else 0f, bits, claimedBits, sr, mime, plot, nyq.toFloat())
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } finally {
            ex.release()
        }
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wRe = cos(ang).toFloat()
            val wIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cRe = 1f
                var cIm = 0f
                for (k in 0 until len / 2) {
                    val a = i + k
                    val b = a + len / 2
                    val tRe = re[b] * cRe - im[b] * cIm
                    val tIm = re[b] * cIm + im[b] * cRe
                    re[b] = re[a] - tRe; im[b] = im[a] - tIm
                    re[a] += tRe; im[a] += tIm
                    val nRe = cRe * wRe - cIm * wIm
                    cIm = cRe * wIm + cIm * wRe
                    cRe = nRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
