package io.github.gwj0323.klang.dsp

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

enum class SpatialMode(val label: String, val wet: Float) { Off("关", 0f), Stereo("空间立体声", 0.65f), Atmos("全景声", 1f) }

/** 音效参数快照（界面改动后整份替换，音频线程只读）。 */
data class DspSettings(
    val enabled: Boolean = false,
    val gainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val headphone: String = "bypass",
    val spatial: SpatialMode = SpatialMode.Off,
    val spatialWidth: Float = 1.35f,
    val spatialHeight: Float = 0.65f,
    val vocalBalance: Float = 0f,
    val reverb: Float = 0f,
    val warmth: Float = 0f,
) {
    companion object {
        val bandLabels = listOf("60", "230", "910", "3.6k", "12k")

        /** 预设，对应 Windows 版 NordicDspProcessor.ApplyPreset。 */
        val presets: List<Pair<String, Pair<List<Float>, Float>>> = listOf(
            "默认原声" to (listOf(0f, 0f, 0f, 0f, 0f) to 0f),
            "流行人声" to (listOf(-2f, 2.5f, 5.5f, 3f, 1f) to 0.14f),
            "低音增强" to (listOf(7.5f, 4.5f, -1.5f, 1f, 2f) to 0.10f),
            "清澈高音" to (listOf(-2f, -1f, 1.5f, 5f, 7f) to 0.24f),
            "现场空间" to (listOf(3f, 1.5f, -1f, 2.5f, 4.5f) to 0.38f),
        )
    }
}

/** 空间音频双耳渲染（M/S 去相关 + ITD/ILD + 8.6kHz 仰角陷波），对应 Windows 版 DolbyAtmosSpatializer。 */
private class Spatializer(private val fs: Double) {
    private val ringMid = FloatArray(8192)
    private val ringSide = FloatArray(8192)
    private var w = 0
    private var shadowL = 0f
    private var shadowR = 0f
    private val notchL = Biquad().notch(fs, 8600.0, 2.2)
    private val notchR = Biquad().notch(fs, 8600.0, 2.2)
    private var curWet = 0f
    var targetWet = 0f
    var width = 1.35f
    var height = 0.65f
    private val tap1 = (fs * 0.0015).roundToInt()
    private val tap2 = (fs * 0.0036).roundToInt()
    private val itd = max(1, (fs * 0.00025).roundToInt())

    fun reset() {
        ringMid.fill(0f); ringSide.fill(0f); w = 0; shadowL = 0f; shadowR = 0f
        notchL.reset(); notchR.reset(); curWet = targetWet
    }

    fun process(io: FloatArray) {
        curWet = if (abs(curWet - targetWet) > 0.0005f) curWet + (targetWet - curWet) * 0.005f else targetWet
        if (curWet <= 0.001f && targetWet <= 0.001f) return
        val l = io[0]
        val r = io[1]
        val mid = (l + r) * 0.5f
        val side = (l - r) * 0.5f
        ringMid[w] = mid
        ringSide[w] = side
        val sL = ringSide[(w - tap1) and 8191]
        val sR = ringSide[(w - tap2) and 8191]
        val mCross = ringMid[(w - itd) and 8191]
        shadowL += 0.35f * (mCross - shadowL)
        shadowR += 0.35f * (mCross - shadowR)
        w = (w + 1) and 8191
        val wetL = (mid + shadowR * 0.22f) + sL * width
        val wetR = (mid + shadowL * 0.22f) - sR * width
        val nL = notchL.left(wetL)
        val nR = notchR.right(wetR)
        val eL = wetL * (1f - height * 0.5f) + nL * (height * 0.5f)
        val eR = wetR * (1f - height * 0.5f) + nR * (height * 0.5f)
        io[0] = l * (1f - curWet) + eL * curWet
        io[1] = r * (1f - curWet) + eR * curWet
    }
}

/**
 * 音效链，对应 Windows 版 NordicDspProcessor：
 * 耳机 AutoEq → 5 段均衡器 → 人声天平 → 空间音频 → 微混响 → 黑胶温暖度 → 软限幅。
 */
class KlangDsp(private val fs: Double) {
    private val eq = List(5) { Biquad() }
    private var headphone: List<Biquad> = emptyList()
    private var preamp = 1f
    private val vocalLp = Biquad().lowPass(fs, 145.0)
    private val vocalHp = Biquad().highPass(fs, 8200.0)
    private val spatial = Spatializer(fs)
    private val comb1 = FloatArray((1116 * fs / 44100).roundToInt())
    private val comb2 = FloatArray((1356 * fs / 44100).roundToInt())
    private val allpass = FloatArray((341 * fs / 44100).roundToInt())
    private var c1 = 0
    private var c2 = 0
    private var ap = 0
    private var crackle = 0f
    private val rand = Random(42)
    private var s = DspSettings()

    fun apply(settings: DspSettings) {
        s = settings
        val g = settings.gainsDb.map { it.coerceIn(-12f, 12f).toDouble() }
        eq[0].lowShelf(fs, 60.0, g[0], 0.75)
        eq[1].peaking(fs, 230.0, g[1], 1.05)
        eq[2].peaking(fs, 910.0, g[2], 1.05)
        eq[3].peaking(fs, 3600.0, g[3], 1.05)
        eq[4].highShelf(fs, 12000.0, g[4], 0.75)
        val hp = AutoEq.byId(settings.headphone)
        headphone = AutoEq.build(hp, fs)
        preamp = if (headphone.isEmpty()) 1f else 10.0.pow(hp.preampDb / 20.0).toFloat()
        spatial.targetWet = settings.spatial.wet
        spatial.width = settings.spatialWidth
        spatial.height = settings.spatialHeight
    }

    fun reset() {
        eq.forEach { it.reset() }
        headphone.forEach { it.reset() }
        vocalLp.reset(); vocalHp.reset(); spatial.reset()
        comb1.fill(0f); comb2.fill(0f); allpass.fill(0f); c1 = 0; c2 = 0; ap = 0
    }

    /** 处理一帧立体声（io[0] = 左，io[1] = 右），原地改写。 */
    fun process(io: FloatArray) {
        var l = io[0]
        var r = io[1]
        if (headphone.isNotEmpty()) {
            l *= preamp; r *= preamp
            for (f in headphone) { l = f.left(l); r = f.right(r) }
        }
        for (f in eq) { l = f.left(l); r = f.right(r) }

        val vb = s.vocalBalance
        if (abs(vb) > 0.02f) {
            var mid = (l + r) * 0.5f
            var side = (l - r) * 0.5f
            val low = vocalLp.left(mid)
            val high = vocalHp.right(mid)
            val core = mid - low - high
            if (vb < 0f) {
                mid = low + high + core * max(0.08f, 1f + vb * 0.85f)
                side *= (1f - vb * 0.2f)
            } else {
                mid = low + high + core * (1f + vb * 0.65f)
                side *= max(0.15f, 1f - vb * 0.75f)
            }
            l = mid + side; r = mid - side
        }

        io[0] = l; io[1] = r
        spatial.process(io)
        l = io[0]; r = io[1]

        if (s.reverb > 0.01f && comb1.isNotEmpty()) {
            val mono = (l + r) * 0.5f
            val o1 = comb1[c1]; comb1[c1] = mono + o1 * 0.78f; c1 = (c1 + 1) % comb1.size
            val o2 = comb2[c2]; comb2[c2] = mono + o2 * 0.75f; c2 = (c2 + 1) % comb2.size
            val sum = (o1 + o2) * 0.5f
            val apOut = allpass[ap]; allpass[ap] = sum + apOut * 0.5f
            val rev = apOut - sum * 0.5f
            ap = (ap + 1) % allpass.size
            val mix = min(0.5f, s.reverb * 0.35f)
            l += rev * mix; r += rev * mix
        }

        val wm = s.warmth.coerceIn(0f, 1f)
        if (wm > 0.02f) {
            l += (0.12f * l * l - 0.04f * l * l * l) * wm
            r += (0.12f * r * r - 0.04f * r * r * r) * wm
            val hiss = (rand.nextFloat() * 2f - 1f) * 0.0008f * wm
            crackle += 0.3f * (hiss - crackle)
            l += crackle; r += crackle
        }

        io[0] = softClip(l)
        io[1] = softClip(r)
    }

    /** 软限幅：|x| < 0.9 原样通过，超出部分平滑压到 1.0 以内（均衡器提升后避免削波爆音）。 */
    private fun softClip(x: Float): Float {
        val a = abs(x)
        if (a <= 0.9f) return x
        val over = (a - 0.9f) / 0.1f
        val y = 0.9f + 0.1f * (over / (1f + over))
        return if (x < 0) -y else y
    }
}
