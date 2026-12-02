package com.example.geiss.engine

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

sealed interface AiPresetGenState {
    data object Idle : AiPresetGenState
    data object Loading : AiPresetGenState
    data class Error(val message: String) : AiPresetGenState
}

/**
 * Generates authentic MilkDrop (.milk) presets from natural-language prompts
 * via Firebase AI Logic (Gemini 3.8 Flash) using structured JSON Schema output.
 */
object AiPresetGenerator {
    private const val TAG = "AiPresetGenerator"

    private val presetSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Creative short preset title (2-4 words)"),
            "category" to Schema.enumeration(
                values = listOf("Classic", "Psychedelic", "Geometric", "Bass Reactor", "Ambient", "Vortex"),
                description = "Visual category"
            ),
            "fDecay" to Schema.double(description = "Frame feedback decay between 0.94 and 0.992"),
            "fGammaAdj" to Schema.double(description = "Gamma brightness boost between 1.2 and 2.1"),
            "nWaveMode" to Schema.integer(description = "Waveform mode integer 0 to 7 (0=Circle, 1=XY, 2=Spiro, 3=Horiz, 4=Vert, 5=DualRing, 6=Spectrum, 7=Ribbon)"),
            "bAdditiveWaves" to Schema.boolean(description = "Use additive blending for waveform"),
            "bWaveThick" to Schema.boolean(description = "Draw thicker waveform lines"),
            "bDarkenCenter" to Schema.boolean(description = "Prevent center blowout"),
            "fVideoEchoAlpha" to Schema.double(description = "Video echo overlay alpha 0.0 to 0.45"),
            "nVideoEchoOrientation" to Schema.integer(description = "Echo flip mode 0 to 3"),
            "zoom" to Schema.double(description = "Base zoom factor 0.96 to 1.07"),
            "rot" to Schema.double(description = "Base rotation per frame -0.05 to 0.05"),
            "warp" to Schema.double(description = "Spatial warp strength 0.0 to 0.45"),
            "wave_r" to Schema.double(description = "Initial wave red 0.0 to 1.0"),
            "wave_g" to Schema.double(description = "Initial wave green 0.0 to 1.0"),
            "wave_b" to Schema.double(description = "Initial wave blue 0.0 to 1.0"),
            "perFrameCode" to Schema.string(description = "Semicolon-terminated MilkDrop ns-eel equations evaluated once per frame"),
            "perPixelCode" to Schema.string(description = "Semicolon-terminated MilkDrop ns-eel equations evaluated per vertex using x, y, rad, ang")
        )
    )

    private val model by lazy {
        val config = generationConfig {
            responseMimeType = "application/json"
            responseSchema = presetSchema
            temperature = 0.85f
        }
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = config,
            systemInstruction = content {
                text(
                    """
                    You are an expert MilkDrop / Geiss preset author. Given a user visual theme prompt, generate a vivid, smooth, beat-reactive MilkDrop preset.
                    Strictly use only these MilkDrop ns-eel variables:
                    Globals: time, frame, bass, mid, treb, bass_att, mid_att, treb_att, q1..q8
                    Frame/Vertex outputs: zoom, zoomexp, rot, warp, cx, cy, dx, dy, sx, sy, wave_r, wave_g, wave_b, wave_a, wave_x, wave_y, wave_mystery, decay, ob_size, ob_r, ob_g, ob_b, ob_a, solarize, invert
                    Per-pixel inputs (only in perPixelCode): x, y, rad, ang
                    Allowed functions ONLY: sin, cos, tan, atan2, sqr, sqrt, pow, exp, log, abs, sign, int, floor, ceil, min, max, sigmoid, rand, equal, above, below, if.
                    Every statement MUST end with a semicolon (;). Keep perFrameCode to 3-7 lines and perPixelCode to 1-4 lines. Never invent unknown functions or array syntax.
                    """.trimIndent()
                )
            }
        )
    }

    suspend fun generatePreset(userPrompt: String): Result<MilkPreset> {
        val cleanPrompt = userPrompt.trim()
        if (cleanPrompt.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a description for the preset."))
        }
        val firebaseReady = runCatching { FirebaseApp.getInstance() }.isSuccess
        if (!firebaseReady) {
            return Result.failure(
                IllegalStateException(
                    "Firebase is not initialized in this build. Include app/google-services.json or run from AI Studio."
                )
            )
        }
        return try {
            val response = withTimeout(60_000L) {
                model.generateContent(
                    "Design a vivid audio-reactive MilkDrop / Geiss preset inspired by: $cleanPrompt"
                )
            }
            val rawJson = response.text?.takeIf { it.isNotBlank() }
                ?: return Result.failure(IllegalStateException("Gemini returned an empty response."))

            val obj = JSONObject(rawJson)
            val name = obj.optString("name", "AI Preset").ifBlank { "AI Preset" }
            val category = obj.optString("category", "AI Studio").ifBlank { "AI Studio" }
            val fDecay = obj.optDouble("fDecay", 0.98).toFloat().coerceIn(0.85f, 0.994f)
            val fGamma = obj.optDouble("fGammaAdj", 1.6).toFloat().coerceIn(0.8f, 2.5f)
            val nWaveMode = obj.optInt("nWaveMode", 0).coerceIn(0, 7)
            val bAdditive = obj.optBoolean("bAdditiveWaves", true)
            val bThick = obj.optBoolean("bWaveThick", true)
            val bDarkenCenter = obj.optBoolean("bDarkenCenter", true)
            val echoAlpha = obj.optDouble("fVideoEchoAlpha", 0.3).toFloat().coerceIn(0f, 0.55f)
            val echoOrient = obj.optInt("nVideoEchoOrientation", 0).coerceIn(0, 3)
            val zoom = obj.optDouble("zoom", 1.02).toFloat().coerceIn(0.92f, 1.12f)
            val rot = obj.optDouble("rot", 0.01).toFloat().coerceIn(-0.08f, 0.08f)
            val warp = obj.optDouble("warp", 0.15).toFloat().coerceIn(0f, 0.65f)
            val waveR = obj.optDouble("wave_r", 0.2).toFloat().coerceIn(0f, 1f)
            val waveG = obj.optDouble("wave_g", 0.9).toFloat().coerceIn(0f, 1f)
            val waveB = obj.optDouble("wave_b", 1.0).toFloat().coerceIn(0f, 1f)
            val perFrameCode = obj.optString("perFrameCode", "").trim()
            val perPixelCode = obj.optString("perPixelCode", "").trim()

            // Verify generated equations compile cleanly in our MilkDrop AST compiler
            val validationCtx = MilkVariableContext()
            MilkExpressionCompiler.compile(perFrameCode, validationCtx)
            MilkExpressionCompiler.compile(perPixelCode, validationCtx)

            val preset = MilkPreset(
                id = "ai_${UUID.randomUUID()}",
                name = name,
                author = "Gemini AI Studio",
                category = category,
                fDecay = fDecay,
                fGammaAdj = fGamma,
                fVideoEchoZoom = 1.02f,
                fVideoEchoAlpha = echoAlpha,
                nVideoEchoOrientation = echoOrient,
                nWaveMode = nWaveMode,
                bAdditiveWaves = bAdditive,
                bWaveThick = bThick,
                bDarkenCenter = bDarkenCenter,
                bTexWrap = true,
                zoom = zoom,
                rot = rot,
                warp = warp,
                waveR = waveR,
                waveG = waveG,
                waveB = waveB,
                perFrameCode = perFrameCode,
                perPixelCode = perPixelCode,
                isUserImported = true
            )
            Result.success(preset.copy(rawSource = MilkPresetParser.toMilkText(preset)))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI preset generation timed out", e)
            Result.failure(Exception("AI preset generation timed out after 60 seconds. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "AI preset generation failed", t)
            val msg = t.localizedMessage ?: t.javaClass.simpleName ?: "Failed to generate preset."
            Result.failure(Exception(msg))
        }
    }
}
