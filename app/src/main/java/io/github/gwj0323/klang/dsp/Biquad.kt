package io.github.gwj0323.klang.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 双二阶 IIR 滤波器（Direct Form II Transposed，RBJ Audio EQ Cookbook），
 * 对应 Windows 版 BiquadFilter。左右声道各一组延迟状态。
 */
class Biquad {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var z1L = 0.0
    private var z2L = 0.0
    private var z1R = 0.0
    private var z2R = 0.0

    fun reset() {
        z1L = 0.0; z2L = 0.0; z1R = 0.0; z2R = 0.0
    }

    private fun passThrough() {
        b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
    }

    private fun set(nb0: Double, nb1: Double, nb2: Double, a0: Double, na1: Double, na2: Double) {
        b0 = nb0 / a0; b1 = nb1 / a0; b2 = nb2 / a0; a1 = na1 / a0; a2 = na2 / a0
    }

    private fun prep(fs: Double, freq: Double, q: Double): Triple<Double, Double, Double> {
        val fc = freq.coerceIn(20.0, fs * 0.45)
        val w0 = 2.0 * PI * fc / fs
        return Triple(cos(w0), sin(w0), sin(w0) / (2.0 * max(0.1, q)))
    }

    fun peaking(fs: Double, freq: Double, gainDb: Double, q: Double = 1.05) = apply {
        if (abs(gainDb) < 0.02) return@apply passThrough()
        val a = 10.0.pow(gainDb / 40.0)
        val (c, _, alpha) = prep(fs, freq, q)
        set(1 + alpha * a, -2 * c, 1 - alpha * a, 1 + alpha / a, -2 * c, 1 - alpha / a)
    }

    fun lowShelf(fs: Double, freq: Double, gainDb: Double, q: Double = 0.707) = apply {
        if (abs(gainDb) < 0.02) return@apply passThrough()
        val a = 10.0.pow(gainDb / 40.0)
        val (c, _, alpha) = prep(fs, freq, q)
        val t = 2 * sqrt(a) * alpha
        set(
            a * ((a + 1) - (a - 1) * c + t), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - t),
            (a + 1) + (a - 1) * c + t, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - t,
        )
    }

    fun highShelf(fs: Double, freq: Double, gainDb: Double, q: Double = 0.707) = apply {
        if (abs(gainDb) < 0.02) return@apply passThrough()
        val a = 10.0.pow(gainDb / 40.0)
        val (c, _, alpha) = prep(fs, freq, q)
        val t = 2 * sqrt(a) * alpha
        set(
            a * ((a + 1) + (a - 1) * c + t), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - t),
            (a + 1) - (a - 1) * c + t, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - t,
        )
    }

    fun lowPass(fs: Double, freq: Double, q: Double = 0.707) = apply {
        val (c, _, alpha) = prep(fs, freq, q)
        set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }

    fun highPass(fs: Double, freq: Double, q: Double = 0.707) = apply {
        val (c, _, alpha) = prep(fs, freq, q)
        set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }

    fun notch(fs: Double, freq: Double, q: Double = 2.2) = apply {
        val (c, _, alpha) = prep(fs, freq, q)
        set(1.0, -2 * c, 1.0, 1 + alpha, -2 * c, 1 - alpha)
    }

    fun left(x: Float): Float {
        val y = b0 * x + z1L
        z1L = b1 * x - a1 * y + z2L
        z2L = b2 * x - a2 * y
        return y.toFloat()
    }

    fun right(x: Float): Float {
        val y = b0 * x + z1R
        z1R = b1 * x - a1 * y + z2R
        z2R = b2 * x - a2 * y
        return y.toFloat()
    }
}
