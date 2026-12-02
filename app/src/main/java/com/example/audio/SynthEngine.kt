package com.example.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Real-time deterministic 44.1 kHz stereo DSP music synthesizer for built-in tracks.
 * Generates kick, snare, hi-hat, FM/acid bassline, arpeggiator, and stereo pads
 * so the Geiss/MilkDrop engine has rich, musical audio immediately out of the box.
 */
class SynthEngine {
    companion object {
        const val SAMPLE_RATE = 44_100
    }

    private var lpFilterL = 0f
    private var lpFilterR = 0f

    fun resetFilters() {
        lpFilterL = 0f
        lpFilterR = 0f
    }

    fun renderStereoPcm16(
        out: ShortArray,
        framesToRender: Int,
        startSampleIndex: Long,
        program: SynthProgram
    ) {
        val samplesPerBeat = (SAMPLE_RATE * 60.0) / program.bpm
        val samplesPer16th = samplesPerBeat / 4.0
        val baseMidi = program.keyNoteMidi

        // Minor/Dorian/Synthwave progressions
        val chordRoots = when (program) {
            SynthProgram.CYBERPUNK_DRIVE -> intArrayOf(0, 0, 8, 10)
            SynthProgram.ACID_REACTOR -> intArrayOf(0, 3, 5, 7)
            SynthProgram.ORBITAL_DRIFT -> intArrayOf(0, 7, 5, 3)
            SynthProgram.LIQUID_DNB -> intArrayOf(0, 8, 5, 7)
            SynthProgram.CHIPTUNE_SPIRO -> intArrayOf(0, 4, 7, 11)
            SynthProgram.MIDNIGHT_TECHNO -> intArrayOf(0, 0, 3, 5)
        }

        val arpOffsets = when (program) {
            SynthProgram.CYBERPUNK_DRIVE -> intArrayOf(12, 15, 19, 24, 19, 15, 19, 22)
            SynthProgram.ACID_REACTOR -> intArrayOf(12, 12, 24, 15, 12, 19, 12, 22)
            SynthProgram.ORBITAL_DRIFT -> intArrayOf(12, 19, 24, 27, 24, 19, 14, 19)
            SynthProgram.LIQUID_DNB -> intArrayOf(12, 15, 19, 22, 24, 22, 19, 15)
            SynthProgram.CHIPTUNE_SPIRO -> intArrayOf(12, 16, 19, 24, 28, 24, 19, 16)
            SynthProgram.MIDNIGHT_TECHNO -> intArrayOf(12, 12, 15, 12, 19, 12, 15, 17)
        }

        for (i in 0 until framesToRender) {
            val s = startSampleIndex + i
            val t = s / SAMPLE_RATE.toDouble()

            val stepFloat = s / samplesPer16th
            val step = stepFloat.toLong()
            val stepPhase = (stepFloat - step).toFloat()
            val stepTimeSec = (stepPhase * samplesPer16th / SAMPLE_RATE).toFloat()

            val stepInBar = (step % 16L).toInt()
            val barIdx = ((step / 16L) % chordRoots.size).toInt()
            val rootOffset = chordRoots[barIdx]

            // 1. Punchy 808/Techno Kick Drum
            val hasKick = when (program) {
                SynthProgram.LIQUID_DNB -> stepInBar == 0 || stepInBar == 10
                SynthProgram.ORBITAL_DRIFT -> stepInBar == 0 || stepInBar == 8
                else -> stepInBar % 4 == 0
            }
            var kick = 0f
            if (hasKick || (program != SynthProgram.ORBITAL_DRIFT && stepInBar % 4 == 1 && stepTimeSec < 0.08f)) {
                val kt = if (hasKick) stepTimeSec else stepTimeSec + (samplesPer16th / SAMPLE_RATE).toFloat()
                if (kt < 0.28f) {
                    val pitchSweep = 48.0 + 135.0 * exp(-kt * 32.0)
                    val env = exp(-kt * 11.0).toFloat()
                    kick = sin(2.0 * PI * pitchSweep * kt).toFloat() * env * 0.85f
                }
            }

            // 2. Snare / Clap on backbeat (steps 4 & 12)
            var snare = 0f
            val hasSnare = when (program) {
                SynthProgram.ORBITAL_DRIFT -> stepInBar == 8
                else -> stepInBar == 4 || stepInBar == 12
            }
            if (hasSnare && stepTimeSec < 0.18f) {
                val env = exp(-stepTimeSec * 22.0f)
                val noise = pseudoNoise(s)
                val body = sin(2.0 * PI * 185.0 * stepTimeSec).toFloat()
                snare = (noise * 0.65f + body * 0.35f) * env * 0.52f
            }

            // 3. Crisp 16th/offbeat Hi-hat
            var hat = 0f
            val hasHat = when (program) {
                SynthProgram.ORBITAL_DRIFT -> stepInBar % 4 == 2
                SynthProgram.ACID_REACTOR, SynthProgram.MIDNIGHT_TECHNO -> stepInBar % 2 == 1 || stepInBar % 4 == 2
                else -> stepInBar % 2 == 1
            }
            if (hasHat && stepTimeSec < 0.07f) {
                val env = exp(-stepTimeSec * 55.0f)
                hat = (pseudoNoise(s * 3L) - pseudoNoise(s * 3L - 1L)) * 0.5f * env * 0.32f
            }

            // 4. Driving Bassline (Saw/Square/FM)
            val bassFreq = midiToFreq(baseMidi + rootOffset)
            val bassPhase = (t * bassFreq) % 1.0
            val bassEnv = when (program) {
                SynthProgram.ACID_REACTOR -> exp(-stepTimeSec * 9.0f)
                SynthProgram.ORBITAL_DRIFT -> 0.65f
                else -> if (stepInBar % 2 == 0) 0.85f else 0.55f
            }
            val sawBass = (2.0 * bassPhase - 1.0).toFloat()
            val subBass = sin(2.0 * PI * bassFreq * 0.5 * t).toFloat()
            val bass = (sawBass * 0.55f + subBass * 0.45f) * bassEnv * 0.42f

            // 5. Stereo Arpeggiator / Lead
            val arpNote = baseMidi + rootOffset + arpOffsets[stepInBar % arpOffsets.size]
            val arpFreq = midiToFreq(arpNote)
            val arpEnv = exp(-stepTimeSec * if (program == SynthProgram.CHIPTUNE_SPIRO) 10f else 7.5f)
            val arpL = if (program == SynthProgram.CHIPTUNE_SPIRO) {
                if ((t * arpFreq) % 1.0 < 0.25) 0.7f else -0.7f
            } else {
                val p1 = (t * arpFreq) % 1.0
                val p2 = (t * arpFreq * 1.004) % 1.0
                ((p1 + p2) - 1.0).toFloat()
            }
            val arpR = if (program == SynthProgram.CHIPTUNE_SPIRO) {
                if ((t * arpFreq * 1.003) % 1.0 < 0.25) 0.7f else -0.7f
            } else {
                val p1 = (t * arpFreq * 0.996) % 1.0
                val p2 = (t * arpFreq) % 1.0
                ((p1 + p2) - 1.0).toFloat()
            }

            // 6. Warm Detuned Chord Pad (Stereo)
            val padRoot = midiToFreq(baseMidi + rootOffset + 12)
            val padThird = midiToFreq(baseMidi + rootOffset + 15)
            val padFifth = midiToFreq(baseMidi + rootOffset + 19)
            val padL = (sin(2.0 * PI * padRoot * t) +
                0.7 * sin(2.0 * PI * padThird * 1.003 * t) +
                0.6 * sin(2.0 * PI * padFifth * 0.997 * t)).toFloat() * 0.11f
            val padR = (sin(2.0 * PI * padRoot * 1.002 * t) +
                0.7 * sin(2.0 * PI * padThird * 0.997 * t) +
                0.6 * sin(2.0 * PI * padFifth * 1.003 * t)).toFloat() * 0.11f

            // Dynamic Filter Sweep on bass+arp
            val cutoff = (0.18f + 0.32f * (0.5f + 0.5f * sin(t * 0.45).toFloat())).coerceIn(0.08f, 0.75f)
            val synthL = bass + arpL * arpEnv * 0.32f + padL
            val synthR = bass + arpR * arpEnv * 0.32f + padR
            lpFilterL += cutoff * (synthL - lpFilterL)
            lpFilterR += cutoff * (synthR - lpFilterR)

            val pan = 0.12f * sin(t * 1.3).toFloat()
            val mixL = tanh((kick + snare + hat * (1f - pan) + lpFilterL).toDouble()).toFloat() * 0.86f
            val mixR = tanh((kick + snare + hat * (1f + pan) + lpFilterR).toDouble()).toFloat() * 0.86f

            out[i * 2] = (mixL * 32767f).toInt().coerceIn(-32767, 32767).toShort()
            out[i * 2 + 1] = (mixR * 32767f).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun midiToFreq(midi: Int): Double {
        return 440.0 * 2.0.pow((midi - 69) / 12.0)
    }

    private fun pseudoNoise(seed: Long): Float {
        var x = seed * 6364136223846793005L + 1442695040888963407L
        x = x xor (x ushr 21)
        x = x xor (x shl 35)
        x = x xor (x ushr 4)
        return ((x and 0xFFFF).toFloat() / 32768f) - 1f
    }
}
