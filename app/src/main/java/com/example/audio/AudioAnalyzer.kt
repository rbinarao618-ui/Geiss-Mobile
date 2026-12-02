package com.example.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time 512-point Cooley-Tukey Radix-2 FFT + MilkDrop band energy analyzer.
 * Uses precomputed bit-reversal and twiddle factor tables for zero-allocation 60fps execution.
 */
class AudioAnalyzer {
    private val fftSize = 512
    private val ringLeft = FloatArray(fftSize)
    private val ringRight = FloatArray(fftSize)
    private var ringCursor = 0

    private val hannWindow = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }

    // Precomputed bit-reversal indices and twiddle tables
    private val bitRev = IntArray(fftSize).apply {
        var j = 0
        for (i in 0 until fftSize) {
            this[i] = j
            var bit = fftSize shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
        }
    }

    private val cosTwiddle = FloatArray(fftSize / 2) { k ->
        cos(-2.0 * PI * k / fftSize).toFloat()
    }
    private val sinTwiddle = FloatArray(fftSize / 2) { k ->
        sin(-2.0 * PI * k / fftSize).toFloat()
    }

    private val fftRe = FloatArray(fftSize)
    private val fftIm = FloatArray(fftSize)
    private val smoothSpec = FloatArray(fftSize / 2)

    private var bassSmooth = 0f
    private var midSmooth = 0f
    private var trebSmooth = 0f
    private var bassAtt = 1.0f
    private var midAtt = 1.0f
    private var trebAtt = 1.0f

    private val lock = Any()
    @Volatile private var lastAudioWriteNs = 0L

    fun pushPcm16Stereo(samples: ShortArray, countShorts: Int) {
        synchronized(lock) {
            var i = 0
            var cur = ringCursor
            while (i + 1 < countShorts) {
                ringLeft[cur] = samples[i] * (1f / 32768f)
                ringRight[cur] = samples[i + 1] * (1f / 32768f)
                cur = (cur + 1) and (fftSize - 1)
                i += 2
            }
            ringCursor = cur
            lastAudioWriteNs = System.nanoTime()
        }
    }

    fun reset() {
        synchronized(lock) {
            ringLeft.fill(0f)
            ringRight.fill(0f)
            smoothSpec.fill(0f)
            bassSmooth = 0f
            midSmooth = 0f
            trebSmooth = 0f
            bassAtt = 1f
            midAtt = 1f
            trebAtt = 1f
            lastAudioWriteNs = 0L
        }
    }

    fun captureSnapshot(out: AudioFrameSnapshot, timeSec: Float, isPlaying: Boolean) {
        synchronized(lock) {
            val ageMs = (System.nanoTime() - lastAudioWriteNs) / 1_000_000L
            val activeAudio = isPlaying && lastAudioWriteNs > 0L && ageMs < 400L

            if (!activeAudio) {
                out.hasLiveAudio = false
                val phase1 = timeSec * 1.4f
                val phase2 = timeSec * 0.9f
                for (i in 0 until fftSize) {
                    val t = i * (1f / fftSize)
                    val v = 0.08f * sin(t * 12.566f + phase1) + 0.04f * cos(t * 25.132f - phase2)
                    out.waveLeft[i] = v
                    out.waveRight[i] = v * 0.9f
                }
                for (i in out.spectrum.indices) {
                    out.spectrum[i] *= 0.88f
                }
                bassSmooth *= 0.9f
                midSmooth *= 0.9f
                trebSmooth *= 0.9f
                out.bass = 0.25f + 0.08f * sin(timeSec * 1.2f)
                out.mid = 0.22f + 0.06f * cos(timeSec * 0.9f)
                out.treb = 0.18f + 0.05f * sin(timeSec * 1.7f)
                out.bassAtt = 1.0f
                out.midAtt = 1.0f
                out.trebAtt = 1.0f
                out.isBeat = false
                return
            }

            out.hasLiveAudio = true
            var idx = ringCursor
            for (i in 0 until fftSize) {
                val l = ringLeft[idx]
                val r = ringRight[idx]
                out.waveLeft[i] = l
                out.waveRight[i] = r
                val rev = bitRev[i]
                fftRe[rev] = 0.5f * (l + r) * hannWindow[i]
                fftIm[rev] = 0f
                idx = (idx + 1) and (fftSize - 1)
            }

            performFastRadix2Fft(fftRe, fftIm)

            var bassAcc = 0f
            var midAcc = 0f
            var trebAcc = 0f
            val invNorm = 1f / (fftSize * 0.25f)

            for (bin in 0 until fftSize / 2) {
                val re = fftRe[bin]
                val im = fftIm[bin]
                val mag = sqrt(re * re + im * im) * invNorm
                val clamped = min(4.0f, mag)
                val sm = smoothSpec[bin] * 0.45f + clamped * 0.55f
                smoothSpec[bin] = sm
                out.spectrum[bin] = sm

                when (bin) {
                    in 1..4 -> bassAcc += clamped
                    in 5..24 -> midAcc += clamped
                    in 25..120 -> trebAcc += clamped
                }
            }

            val rawBass = (bassAcc * 0.25f) * 2.1f
            val rawMid = (midAcc * 0.05f) * 3.4f
            val rawTreb = (trebAcc / 96f) * 5.2f

            bassSmooth = bassSmooth * 0.35f + rawBass * 0.65f
            midSmooth = midSmooth * 0.4f + rawMid * 0.6f
            trebSmooth = trebSmooth * 0.4f + rawTreb * 0.6f

            bassAtt = max(0.18f, bassAtt * 0.985f + bassSmooth * 0.015f)
            midAtt = max(0.15f, midAtt * 0.985f + midSmooth * 0.015f)
            trebAtt = max(0.12f, trebAtt * 0.985f + trebSmooth * 0.015f)

            val normBass = (bassSmooth / bassAtt).coerceIn(0f, 3.5f)
            val normMid = (midSmooth / midAtt).coerceIn(0f, 3.5f)
            val normTreb = (trebSmooth / trebAtt).coerceIn(0f, 3.5f)

            out.bass = normBass
            out.mid = normMid
            out.treb = normTreb
            out.bassAtt = bassAtt.coerceIn(0.25f, 2.5f)
            out.midAtt = midAtt.coerceIn(0.25f, 2.5f)
            out.trebAtt = trebAtt.coerceIn(0.25f, 2.5f)
            out.isBeat = normBass > 1.38f
        }
    }

    private fun performFastRadix2Fft(re: FloatArray, im: FloatArray) {
        val n = fftSize
        var len = 2
        while (len <= n) {
            val half = len shr 1
            val step = n / len
            var i = 0
            while (i < n) {
                var twIdx = 0
                for (k in 0 until half) {
                    val wRe = cosTwiddle[twIdx]
                    val wIm = sinTwiddle[twIdx]
                    val idx1 = i + k
                    val idx2 = idx1 + half
                    val uRe = re[idx1]
                    val uIm = im[idx1]
                    val vRe = re[idx2] * wRe - im[idx2] * wIm
                    val vIm = re[idx2] * wIm + im[idx2] * wRe

                    re[idx1] = uRe + vRe
                    im[idx1] = uIm + vIm
                    re[idx2] = uRe - vRe
                    im[idx2] = uIm - vIm
                    twIdx += step
                }
                i += len
            }
            len = len shl 1
        }
    }
}
