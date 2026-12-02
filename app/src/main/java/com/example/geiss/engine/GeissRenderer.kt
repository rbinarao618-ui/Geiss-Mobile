package com.example.geiss.engine

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import com.example.audio.AudioAnalyzer
import com.example.audio.AudioFrameSnapshot
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class GeissTelemetry(
    val fps: Int = 60,
    val bass: Float = 0f,
    val mid: Float = 0f,
    val treb: Float = 0f,
    val isBeat: Boolean = false,
    val evalError: String? = null
)

/**
 * OpenGL ES 2.0 port of the Geiss / MilkDrop 1 & 2 rendering pipeline:
 * - Capped 512px FBO ping-pong render targets with strictly ES 2.0-compliant GL_CLAMP_TO_EDGE + shader wrap
 * - 64x64 POT RGBA noise texture + optional MilkDrop 2 HLSL->GLSL warp/comp shader execution with safe fallback
 * - Exact zoomexp, aspect-normalized rad/ang, mirror-safe sx/sy, per-vertex warp, and fShader hue modulation
 * - Isolated per-section equation compilation + persistent wave/shape t1..t8 & reg00..reg99/megabuf state
 */
class GeissRenderer(
    private val audioAnalyzer: AudioAnalyzer,
    private val isPlayingProvider: () -> Boolean,
    private val onTelemetry: ((GeissTelemetry) -> Unit)? = null
) : GLSurfaceView.Renderer {

    companion object {
        private const val GRID_X = 20
        private const val GRID_Y = 16
        private const val VERTEX_COUNT = (GRID_X + 1) * (GRID_Y + 1)
        private const val INDEX_COUNT = GRID_X * GRID_Y * 6
        private const val MAX_FBO_DIM = 512
        private const val NOISE_SIZE = 64
    }

    private class WarpProgramHandles(val program: Int) {
        val posLoc = GLES20.glGetAttribLocation(program, "aPosition")
        val uvLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        val warpAttrLoc = GLES20.glGetAttribLocation(program, "aWarp")
        val prevTexLoc = GLES20.glGetUniformLocation(program, "uPrevTex")
        val noiseTexLoc = GLES20.glGetUniformLocation(program, "uNoiseTex")
        val decayLoc = GLES20.glGetUniformLocation(program, "uDecay")
        val darkenCenterLoc = GLES20.glGetUniformLocation(program, "uDarkenCenter")
        val texWrapLoc = GLES20.glGetUniformLocation(program, "uTexWrap")
        val warpTimeLoc = GLES20.glGetUniformLocation(program, "uWarpTime")
        val warpScaleLoc = GLES20.glGetUniformLocation(program, "uWarpScale")
        val qLoc = GLES20.glGetUniformLocation(program, "uQ")
        val audioLoc = GLES20.glGetUniformLocation(program, "uAudio")
        val audioAttLoc = GLES20.glGetUniformLocation(program, "uAudioAtt")
        val timeFrameLoc = GLES20.glGetUniformLocation(program, "uTimeFrame")
        val texSizeLoc = GLES20.glGetUniformLocation(program, "uTexSize")
        val roamCosLoc = GLES20.glGetUniformLocation(program, "uRoamCos")
        val roamSinLoc = GLES20.glGetUniformLocation(program, "uRoamSin")
        val slowRoamCosLoc = GLES20.glGetUniformLocation(program, "uSlowRoamCos")
        val slowRoamSinLoc = GLES20.glGetUniformLocation(program, "uSlowRoamSin")
        val randPresetLoc = GLES20.glGetUniformLocation(program, "uRandPreset")
        val randFrameLoc = GLES20.glGetUniformLocation(program, "uRandFrame")
    }

    private class CompProgramHandles(val program: Int) {
        val posLoc = GLES20.glGetAttribLocation(program, "aPosition")
        val uvLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        val currTexLoc = GLES20.glGetUniformLocation(program, "uCurrTex")
        val oldTexLoc = GLES20.glGetUniformLocation(program, "uOldTex")
        val noiseTexLoc = GLES20.glGetUniformLocation(program, "uNoiseTex")
        val invGammaLoc = GLES20.glGetUniformLocation(program, "uInvGamma")
        val echoZoomLoc = GLES20.glGetUniformLocation(program, "uEchoZoom")
        val echoAlphaLoc = GLES20.glGetUniformLocation(program, "uEchoAlpha")
        val echoOrientLoc = GLES20.glGetUniformLocation(program, "uEchoOrient")
        val brightenLoc = GLES20.glGetUniformLocation(program, "uBrighten")
        val darkenLoc = GLES20.glGetUniformLocation(program, "uDarken")
        val solarizeLoc = GLES20.glGetUniformLocation(program, "uSolarize")
        val invertLoc = GLES20.glGetUniformLocation(program, "uInvert")
        val shaderAmountLoc = GLES20.glGetUniformLocation(program, "uShaderAmount")
        val shaderTimeLoc = GLES20.glGetUniformLocation(program, "uShaderTime")
        val crossfadeLoc = GLES20.glGetUniformLocation(program, "uCrossfade")
        val qLoc = GLES20.glGetUniformLocation(program, "uQ")
        val audioLoc = GLES20.glGetUniformLocation(program, "uAudio")
        val audioAttLoc = GLES20.glGetUniformLocation(program, "uAudioAtt")
        val timeFrameLoc = GLES20.glGetUniformLocation(program, "uTimeFrame")
        val texSizeLoc = GLES20.glGetUniformLocation(program, "uTexSize")
        val roamCosLoc = GLES20.glGetUniformLocation(program, "uRoamCos")
        val roamSinLoc = GLES20.glGetUniformLocation(program, "uRoamSin")
        val slowRoamCosLoc = GLES20.glGetUniformLocation(program, "uSlowRoamCos")
        val slowRoamSinLoc = GLES20.glGetUniformLocation(program, "uSlowRoamSin")
        val randPresetLoc = GLES20.glGetUniformLocation(program, "uRandPreset")
        val randFrameLoc = GLES20.glGetUniformLocation(program, "uRandFrame")
        val hueShaderLoc = GLES20.glGetUniformLocation(program, "uHueShader")
    }

    private var baseWarpHandles: WarpProgramHandles? = null
    private var customWarpHandles: WarpProgramHandles? = null
    private var baseCompHandles: CompProgramHandles? = null
    private var customCompHandles: CompProgramHandles? = null

    private var colorProgram = 0
    private var colorPosLoc = 0
    private var colorColLoc = 0
    private var colorPointSizeLoc = 0

    private val fbos = IntArray(3)
    private val textures = IntArray(3)
    private var noiseTexId = 0
    private var currPing = 0
    private var fboWidth = 384
    private var fboHeight = 512
    private var screenWidth = 384
    private var screenHeight = 512

    private val meshPos = FloatArray(VERTEX_COUNT * 2)
    private val meshUv = FloatArray(VERTEX_COUNT * 2)
    private val meshWarp = FloatArray(VERTEX_COUNT)
    private val meshPosBuf: FloatBuffer = allocFloatBuffer(VERTEX_COUNT * 2)
    private val meshUvBuf: FloatBuffer = allocFloatBuffer(VERTEX_COUNT * 2)
    private val meshWarpBuf: FloatBuffer = allocFloatBuffer(VERTEX_COUNT)
    private val meshIndexBuf: ShortBuffer = allocShortBuffer(INDEX_COUNT)

    private val quadPosBuf: FloatBuffer = allocFloatBuffer(8).apply {
        put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        position(0)
    }
    private val quadUvBuf: FloatBuffer = allocFloatBuffer(8).apply {
        put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
        position(0)
    }
    private val quadWarpBuf: FloatBuffer = allocFloatBuffer(4).apply {
        put(floatArrayOf(0f, 0f, 0f, 0f))
        position(0)
    }

    private val geomMaxVerts = 4096
    private val geomData = FloatArray(geomMaxVerts * 6)
    private val geomBuf: FloatBuffer = allocFloatBuffer(geomMaxVerts * 6)

    private val qUniformBuf = FloatArray(32)
    private val randPresetVec = FloatArray(4) { Random.nextFloat() }

    private val ctx = MilkVariableContext()
    private val snapshot = AudioFrameSnapshot()

    @Volatile private var pendingPreset: MilkPreset? = null
    @Volatile private var activePreset: MilkPreset = MilkPresets.builtInPresets.first()
    private var compiledInit: ExprNode? = null
    private var compiledPerFrame: ExprNode? = null
    private var compiledPerPixel: ExprNode? = null

    private class CompiledWave(
        val config: CustomWaveConfig,
        val initExpr: ExprNode?,
        val perFrame: ExprNode?,
        val perPoint: ExprNode?,
        val tRegs: DoubleArray = DoubleArray(8)
    )

    private class CompiledShape(
        val config: CustomShapeConfig,
        val initExpr: ExprNode?,
        val perFrame: ExprNode?,
        val tRegs: DoubleArray = DoubleArray(8)
    )

    private var compiledWaves: List<CompiledWave> = emptyList()
    private var compiledShapes: List<CompiledShape> = emptyList()
    private var compileError: String? = null

    private var startTimeNs = System.nanoTime()
    private var lastFrameNs = System.nanoTime()
    private var fpsAccumFrames = 0
    private var fpsAccumTimeNs = 0L
    private var currentFps = 60
    private var frameCounter = 0L

    private var crossfadeStartNs = 0L
    private var crossfadeProgress = 1.0f
    private val crossfadeDurationNs = 900_000_000L

    @Volatile private var touchX = 0.5f
    @Volatile private var touchY = 0.5f
    @Volatile private var touchDown = false
    @Volatile private var wallpaperOffsetX = 0.5f

    init {
        initMeshGeometry()
    }

    fun setPreset(preset: MilkPreset, crossfade: Boolean = true) {
        if (preset == activePreset) return
        pendingPreset = preset
        if (crossfade) {
            crossfadeProgress = 0.0f
            crossfadeStartNs = System.nanoTime()
        } else {
            crossfadeProgress = 1.0f
        }
    }

    fun updateTouch(nx: Float, ny: Float, isDown: Boolean) {
        touchX = nx.coerceIn(0f, 1f)
        touchY = ny.coerceIn(0f, 1f)
        touchDown = isDown
    }

    fun updateWallpaperOffset(xOffset: Float) {
        wallpaperOffsetX = xOffset.coerceIn(0f, 1f)
    }

    private fun initMeshGeometry() {
        var vi = 0
        for (iy in 0..GRID_Y) {
            val ny = iy / GRID_Y.toFloat()
            val py = ny * 2f - 1f
            for (ix in 0..GRID_X) {
                val nx = ix / GRID_X.toFloat()
                val px = nx * 2f - 1f
                meshPos[vi * 2] = px
                meshPos[vi * 2 + 1] = py
                vi++
            }
        }
        meshPosBuf.put(meshPos)
        meshPosBuf.position(0)

        val indices = ShortArray(INDEX_COUNT)
        var ii = 0
        val stride = GRID_X + 1
        for (iy in 0 until GRID_Y) {
            for (ix in 0 until GRID_X) {
                val tl = (iy * stride + ix).toShort()
                val tr = (tl + 1).toShort()
                val bl = ((iy + 1) * stride + ix).toShort()
                val br = (bl + 1).toShort()
                indices[ii++] = tl
                indices[ii++] = bl
                indices[ii++] = tr
                indices[ii++] = tr
                indices[ii++] = bl
                indices[ii++] = br
            }
        }
        meshIndexBuf.put(indices)
        meshIndexBuf.position(0)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)

        fbos.fill(0)
        textures.fill(0)
        noiseTexId = 0
        customWarpHandles = null
        customCompHandles = null

        val wp = buildProgramChecked(GeissShaders.WARP_VERTEX, GeissShaders.WARP_FRAGMENT)
        if (wp != 0) baseWarpHandles = WarpProgramHandles(wp)

        colorProgram = buildProgramChecked(GeissShaders.COLOR_VERTEX, GeissShaders.COLOR_FRAGMENT)
        if (colorProgram != 0) {
            colorPosLoc = GLES20.glGetAttribLocation(colorProgram, "aPosition")
            colorColLoc = GLES20.glGetAttribLocation(colorProgram, "aColor")
            colorPointSizeLoc = GLES20.glGetUniformLocation(colorProgram, "uPointSize")
        }

        val cp = buildProgramChecked(GeissShaders.COMPOSITE_VERTEX, GeissShaders.COMPOSITE_FRAGMENT)
        if (cp != 0) baseCompHandles = CompProgramHandles(cp)

        createNoiseTexture()
        applyPresetOnGlThread(activePreset, captureCrossfade = false)
    }

    private fun createNoiseTexture() {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        noiseTexId = ids[0]
        val buf = ByteBuffer.allocateDirect(NOISE_SIZE * NOISE_SIZE * 4)
        val rng = java.util.Random(0x47454953L)
        for (i in 0 until NOISE_SIZE * NOISE_SIZE * 4) {
            buf.put(rng.nextInt(256).toByte())
        }
        buf.position(0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, noiseTexId)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
            NOISE_SIZE, NOISE_SIZE, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf
        )
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        // 64x64 is a Power-of-Two texture, so GL_REPEAT is 100% legal in OpenGL ES 2.0
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        screenWidth = width.coerceAtLeast(1)
        screenHeight = height.coerceAtLeast(1)

        val maxSide = max(screenWidth, screenHeight)
        val scale = if (maxSide > MAX_FBO_DIM) MAX_FBO_DIM.toFloat() / maxSide else 1f
        fboWidth = (screenWidth * scale).toInt().coerceAtLeast(128)
        fboHeight = (screenHeight * scale).toInt().coerceAtLeast(128)

        recreateFbos()
    }

    private fun recreateFbos() {
        if (fbos[0] != 0) {
            GLES20.glDeleteFramebuffers(3, fbos, 0)
            GLES20.glDeleteTextures(3, textures, 0)
        }
        currPing = 0
        GLES20.glGenFramebuffers(3, fbos, 0)
        GLES20.glGenTextures(3, textures, 0)

        for (i in 0 until 3) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[i])
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
                fboWidth, fboHeight, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
            )
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            // Always CLAMP_TO_EDGE on NPOT FBOs to satisfy ES 2.0 spec across all mobile GPUs; wrapping is handled in GLSL
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbos[i])
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, textures[i], 0
            )
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    }

    private fun applyPresetOnGlThread(preset: MilkPreset, captureCrossfade: Boolean) {
        val baseWarp = baseWarpHandles
        if (captureCrossfade && fbos[2] != 0 && baseWarp != null) {
            val prevTex = textures[currPing]
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbos[2])
            GLES20.glViewport(0, 0, fboWidth, fboHeight)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glUseProgram(baseWarp.program)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, prevTex)
            GLES20.glUniform1i(baseWarp.prevTexLoc, 0)
            GLES20.glUniform1f(baseWarp.decayLoc, 1.0f)
            GLES20.glUniform1f(baseWarp.darkenCenterLoc, 0.0f)
            GLES20.glUniform1f(baseWarp.texWrapLoc, 0.0f)
            GLES20.glUniform1f(baseWarp.warpTimeLoc, 0.0f)
            GLES20.glUniform1f(baseWarp.warpScaleLoc, 1.0f)
            GLES20.glEnableVertexAttribArray(baseWarp.posLoc)
            GLES20.glVertexAttribPointer(baseWarp.posLoc, 2, GLES20.GL_FLOAT, false, 0, quadPosBuf)
            GLES20.glEnableVertexAttribArray(baseWarp.uvLoc)
            GLES20.glVertexAttribPointer(baseWarp.uvLoc, 2, GLES20.GL_FLOAT, false, 0, quadUvBuf)
            if (baseWarp.warpAttrLoc >= 0) {
                GLES20.glEnableVertexAttribArray(baseWarp.warpAttrLoc)
                GLES20.glVertexAttribPointer(baseWarp.warpAttrLoc, 1, GLES20.GL_FLOAT, false, 0, quadWarpBuf)
            }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(baseWarp.posLoc)
            GLES20.glDisableVertexAttribArray(baseWarp.uvLoc)
            if (baseWarp.warpAttrLoc >= 0) GLES20.glDisableVertexAttribArray(baseWarp.warpAttrLoc)
        }

        // Clean up any previous custom MilkDrop 2 shaders
        customWarpHandles?.let { GLES20.glDeleteProgram(it.program) }
        customWarpHandles = null
        customCompHandles?.let { GLES20.glDeleteProgram(it.program) }
        customCompHandles = null

        for (k in 0..3) randPresetVec[k] = Random.nextFloat()

        activePreset = preset
        ctx.clearUserVariables()
        compileError = null
        val errors = ArrayList<String>(2)

        compiledInit = runCatching { MilkExpressionCompiler.compile(preset.perFrameInitCode, ctx) }
            .onFailure { errors.add("init: ${it.message}") }.getOrNull()
        compiledPerFrame = runCatching { MilkExpressionCompiler.compile(preset.perFrameCode, ctx) }
            .onFailure { errors.add("per_frame: ${it.message}") }.getOrNull()
        compiledPerPixel = runCatching { MilkExpressionCompiler.compile(preset.perPixelCode, ctx) }
            .onFailure { errors.add("per_pixel: ${it.message}") }.getOrNull()

        compiledWaves = preset.customWaves.filter { it.enabled }.map { w ->
            CompiledWave(
                config = w,
                initExpr = runCatching { MilkExpressionCompiler.compile(w.initCode, ctx) }
                    .onFailure { errors.add("wave${w.index}_init: ${it.message}") }.getOrNull(),
                perFrame = runCatching { MilkExpressionCompiler.compile(w.perFrameCode, ctx) }
                    .onFailure { errors.add("wave${w.index}_pf: ${it.message}") }.getOrNull(),
                perPoint = runCatching { MilkExpressionCompiler.compile(w.perPointCode, ctx) }
                    .onFailure { errors.add("wave${w.index}_pp: ${it.message}") }.getOrNull()
            )
        }
        compiledShapes = preset.customShapes.filter { it.enabled }.map { s ->
            CompiledShape(
                config = s,
                initExpr = runCatching { MilkExpressionCompiler.compile(s.initCode, ctx) }
                    .onFailure { errors.add("shape${s.index}_init: ${it.message}") }.getOrNull(),
                perFrame = runCatching { MilkExpressionCompiler.compile(s.perFrameCode, ctx) }
                    .onFailure { errors.add("shape${s.index}_pf: ${it.message}") }.getOrNull()
            )
        }

        // Best-effort MilkDrop 2 HLSL->GLSL shader compilation with verified fallback
        MilkShaderTranslator.translateWarp(preset.warpShaderCode)?.let { fs ->
            val prog = buildProgramChecked(GeissShaders.WARP_VERTEX, fs)
            if (prog != 0) customWarpHandles = WarpProgramHandles(prog)
        }
        MilkShaderTranslator.translateComp(preset.compShaderCode)?.let { fs ->
            val prog = buildProgramChecked(GeissShaders.COMPOSITE_VERTEX, fs)
            if (prog != 0) customCompHandles = CompProgramHandles(prog)
        }

        if (errors.isNotEmpty()) {
            compileError = errors.joinToString("; ")
        }

        seedPresetDefaults(preset)
        compiledInit?.eval(ctx)

        // Run wave_X_init and shape_X_init once on preset load, storing their initial t1..t8
        for (cw in compiledWaves) {
            if (cw.initExpr != null) {
                loadTRegs(cw.tRegs)
                cw.initExpr.eval(ctx)
                saveTRegs(cw.tRegs)
            }
        }
        for (cs in compiledShapes) {
            if (cs.initExpr != null) {
                loadTRegs(cs.tRegs)
                cs.initExpr.eval(ctx)
                saveTRegs(cs.tRegs)
            }
        }
    }

    private fun loadTRegs(tRegs: DoubleArray) {
        val v = ctx.vars
        for (i in 0 until 8) v[ctx.slotT[i]] = tRegs[i]
    }

    private fun saveTRegs(tRegs: DoubleArray) {
        val v = ctx.vars
        for (i in 0 until 8) tRegs[i] = v[ctx.slotT[i]]
    }

    private fun seedPresetDefaults(p: MilkPreset) {
        val v = ctx.vars
        v[ctx.slotZoom] = p.zoom.toDouble()
        v[ctx.slotZoomExp] = p.fZoomExponent.toDouble()
        v[ctx.slotRot] = p.rot.toDouble()
        v[ctx.slotWarp] = p.warp.toDouble()
        v[ctx.slotCx] = p.cx.toDouble()
        v[ctx.slotCy] = p.cy.toDouble()
        v[ctx.slotDx] = p.dx.toDouble()
        v[ctx.slotDy] = p.dy.toDouble()
        v[ctx.slotSx] = p.sx.toDouble()
        v[ctx.slotSy] = p.sy.toDouble()

        v[ctx.slotWaveR] = p.waveR.toDouble()
        v[ctx.slotWaveG] = p.waveG.toDouble()
        v[ctx.slotWaveB] = p.waveB.toDouble()
        v[ctx.slotWaveA] = p.fWaveAlpha.toDouble()
        v[ctx.slotWaveX] = p.waveX.toDouble()
        v[ctx.slotWaveY] = p.waveY.toDouble()
        v[ctx.slotWaveMystery] = p.fWaveParam.toDouble()
        v[ctx.slotWaveMode] = p.nWaveMode.toDouble()
        v[ctx.slotWaveUseDots] = if (p.bWaveDots) 1.0 else 0.0
        v[ctx.slotWaveThick] = if (p.bWaveThick) 1.0 else 0.0
        v[ctx.slotWaveAdditive] = if (p.bAdditiveWaves) 1.0 else 0.0
        v[ctx.slotWaveBrighten] = if (p.bMaximizeWaveColor) 1.0 else 0.0

        v[ctx.slotDecay] = p.fDecay.toDouble()
        v[ctx.slotGammaAdj] = p.fGammaAdj.toDouble()
        v[ctx.slotEchoZoom] = p.fVideoEchoZoom.toDouble()
        v[ctx.slotEchoAlpha] = p.fVideoEchoAlpha.toDouble()
        v[ctx.slotEchoOrient] = p.nVideoEchoOrientation.toDouble()

        v[ctx.slotObSize] = p.obSize.toDouble()
        v[ctx.slotObR] = p.obR.toDouble()
        v[ctx.slotObG] = p.obG.toDouble()
        v[ctx.slotObB] = p.obB.toDouble()
        v[ctx.slotObA] = p.obA.toDouble()

        v[ctx.slotIbSize] = p.ibSize.toDouble()
        v[ctx.slotIbR] = p.ibR.toDouble()
        v[ctx.slotIbG] = p.ibG.toDouble()
        v[ctx.slotIbB] = p.ibB.toDouble()
        v[ctx.slotIbA] = p.ibA.toDouble()

        v[ctx.slotMvX] = p.nMotionVectorsX.toDouble()
        v[ctx.slotMvY] = p.nMotionVectorsY.toDouble()
        v[ctx.slotMvDx] = p.mvDx.toDouble()
        v[ctx.slotMvDy] = p.mvDy.toDouble()
        v[ctx.slotMvL] = p.mvL.toDouble()
        v[ctx.slotMvR] = p.mvR.toDouble()
        v[ctx.slotMvG] = p.mvG.toDouble()
        v[ctx.slotMvB] = p.mvB.toDouble()
        v[ctx.slotMvA] = if (p.bMotionVectorsOn) p.mvA.toDouble() else 0.0

        v[ctx.slotDarkenCenter] = if (p.bDarkenCenter) 1.0 else 0.0
        v[ctx.slotWrap] = if (p.bTexWrap) 1.0 else 0.0
        v[ctx.slotBrighten] = if (p.bBrighten) 1.0 else 0.0
        v[ctx.slotDarken] = if (p.bDarken) 1.0 else 0.0
        v[ctx.slotSolarize] = if (p.bSolarize) 1.0 else 0.0
        v[ctx.slotInvert] = if (p.bInvert) 1.0 else 0.0
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowNs = System.nanoTime()
        val dtNs = nowNs - lastFrameNs
        lastFrameNs = nowNs

        fpsAccumFrames++
        fpsAccumTimeNs += dtNs
        if (fpsAccumTimeNs >= 500_000_000L) {
            currentFps = ((fpsAccumFrames * 1_000_000_000.0) / fpsAccumTimeNs).toInt().coerceIn(1, 144)
            fpsAccumFrames = 0
            fpsAccumTimeNs = 0L
            onTelemetry?.invoke(
                GeissTelemetry(
                    fps = currentFps,
                    bass = snapshot.bass,
                    mid = snapshot.mid,
                    treb = snapshot.treb,
                    isBeat = snapshot.isBeat,
                    evalError = compileError
                )
            )
        }

        val pending = pendingPreset
        if (pending != null) {
            pendingPreset = null
            applyPresetOnGlThread(pending, captureCrossfade = crossfadeProgress < 0.99f)
        }

        if (crossfadeProgress < 1.0f) {
            crossfadeProgress = ((nowNs - crossfadeStartNs).toFloat() / crossfadeDurationNs).coerceIn(0f, 1f)
        }

        val timeSec = ((nowNs - startTimeNs) / 1_000_000_000.0).toFloat()
        frameCounter++
        audioAnalyzer.captureSnapshot(snapshot, timeSec, isPlayingProvider())

        val aspect = fboWidth.toFloat() / fboHeight.toFloat()
        val aspectX = if (aspect > 1f) 1.0 / aspect else 1.0
        val aspectY = if (aspect < 1f) aspect.toDouble() else 1.0

        val preset = activePreset
        val v = ctx.vars

        seedPresetDefaults(preset)
        v[ctx.slotTime] = timeSec.toDouble()
        v[ctx.slotFrame] = frameCounter.toDouble()
        v[ctx.slotFps] = currentFps.toDouble()
        v[ctx.slotProgress] = crossfadeProgress.toDouble()
        v[ctx.slotAspectX] = aspectX
        v[ctx.slotAspectY] = aspectY
        v[ctx.slotPixelsX] = fboWidth.toDouble()
        v[ctx.slotPixelsY] = fboHeight.toDouble()
        v[ctx.slotMeshX] = GRID_X.toDouble()
        v[ctx.slotMeshY] = GRID_Y.toDouble()
        v[ctx.slotBass] = snapshot.bass.toDouble()
        v[ctx.slotMid] = snapshot.mid.toDouble()
        v[ctx.slotTreb] = snapshot.treb.toDouble()
        v[ctx.slotBassAtt] = snapshot.bassAtt.toDouble()
        v[ctx.slotMidAtt] = snapshot.midAtt.toDouble()
        v[ctx.slotTrebAtt] = snapshot.trebAtt.toDouble()
        v[ctx.slotTouchX] = touchX.toDouble()
        v[ctx.slotTouchY] = touchY.toDouble()
        v[ctx.slotTouchDown] = if (touchDown) 1.0 else 0.0

        compiledPerFrame?.eval(ctx)

        val frameZoom = v[ctx.slotZoom]
        val frameZoomExp = v[ctx.slotZoomExp]
        val frameRot = v[ctx.slotRot]
        val frameWarp = v[ctx.slotWarp]
        val frameCx = v[ctx.slotCx]
        val frameCy = v[ctx.slotCy]
        val frameDx = v[ctx.slotDx] + (wallpaperOffsetX - 0.5) * 0.008
        val frameDy = v[ctx.slotDy]
        val frameSx = v[ctx.slotSx]
        val frameSy = v[ctx.slotSy]

        val decay = v[ctx.slotDecay].toFloat().coerceIn(0.5f, 0.998f)
        val darkenCenter = if (v[ctx.slotDarkenCenter] >= 0.5) 1f else 0f
        val texWrap = v[ctx.slotWrap] >= 0.5

        val warpAnimTime = timeSec * preset.fWarpAnimSpeed
        val perPixel = compiledPerPixel
        val hasTouch = touchDown
        val tX = touchX.toDouble()
        val tY = 1.0 - touchY.toDouble()

        val frameCr = cos(frameRot)
        val frameSr = sin(frameRot)
        val needPolar = perPixel != null || abs(frameZoomExp - 1.0) > 1e-3
        val invAspectX = 1.0 / aspectX
        val invAspectY = 1.0 / aspectY

        var vi = 0
        for (iy in 0..GRID_Y) {
            val ny = iy / GRID_Y.toDouble()
            for (ix in 0..GRID_X) {
                val nx = ix / GRID_X.toDouble()

                var vZoom = frameZoom
                var vZoomExp = frameZoomExp
                var vRot = frameRot
                var vWarp = frameWarp
                var vCx = frameCx
                var vCy = frameCy
                var vDx = frameDx
                var vDy = frameDy
                var vSx = frameSx
                var vSy = frameSy
                var rad = 0.0

                if (needPolar) {
                    val rx = (nx - 0.5) * 2.0 * invAspectX
                    val ry = (ny - 0.5) * 2.0 * invAspectY
                    rad = sqrt(rx * rx + ry * ry)
                    if (perPixel != null) {
                        v[ctx.slotX] = nx
                        v[ctx.slotY] = ny
                        v[ctx.slotRad] = rad
                        v[ctx.slotAng] = atan2(ry, rx)
                        v[ctx.slotZoom] = frameZoom
                        v[ctx.slotZoomExp] = frameZoomExp
                        v[ctx.slotRot] = frameRot
                        v[ctx.slotWarp] = frameWarp
                        v[ctx.slotCx] = frameCx
                        v[ctx.slotCy] = frameCy
                        v[ctx.slotDx] = frameDx
                        v[ctx.slotDy] = frameDy
                        v[ctx.slotSx] = frameSx
                        v[ctx.slotSy] = frameSy

                        perPixel.eval(ctx)

                        vZoom = v[ctx.slotZoom]
                        vZoomExp = v[ctx.slotZoomExp]
                        vRot = v[ctx.slotRot]
                        vWarp = v[ctx.slotWarp]
                        vCx = v[ctx.slotCx]
                        vCy = v[ctx.slotCy]
                        vDx = v[ctx.slotDx]
                        vDy = v[ctx.slotDy]
                        vSx = v[ctx.slotSx]
                        vSy = v[ctx.slotSy]
                    }
                }

                val zoomSafe = vZoom.coerceIn(0.25, 4.0)
                val zoomFactor = if (abs(vZoomExp - 1.0) < 1e-3) {
                    zoomSafe
                } else {
                    zoomSafe.pow(vZoomExp.coerceIn(0.05, 8.0).pow(rad * 2.0 - 1.0))
                }

                val safeSx = if (abs(vSx) < 0.05) (if (vSx >= 0.0) 0.05 else -0.05) else vSx.coerceIn(-4.0, 4.0)
                val safeSy = if (abs(vSy) < 0.05) (if (vSy >= 0.0) 0.05 else -0.05) else vSy.coerceIn(-4.0, 4.0)

                var u = (nx - vCx) / (zoomFactor * safeSx)
                var w = (ny - vCy) / (zoomFactor * safeSy)

                if (vRot != 0.0) {
                    val cr: Double
                    val sr: Double
                    if (vRot == frameRot) {
                        cr = frameCr
                        sr = frameSr
                    } else {
                        cr = cos(vRot)
                        sr = sin(vRot)
                    }
                    val ru = u * cr - w * sr
                    val rw = u * sr + w * cr
                    u = ru
                    w = rw
                }

                u += vCx - vDx
                w += vCy - vDy

                if (hasTouch) {
                    val tdx = nx - tX
                    val tdy = ny - tY
                    val dist2 = tdx * tdx + tdy * tdy
                    if (dist2 < 0.08) {
                        val strength = (1.0 - dist2 * 12.5) * 0.03
                        u -= tdy * strength
                        w += tdx * strength
                    }
                }

                meshUv[vi * 2] = u.toFloat()
                meshUv[vi * 2 + 1] = w.toFloat()
                meshWarp[vi] = vWarp.coerceIn(-4.0, 4.0).toFloat()
                vi++
            }
        }
        meshUvBuf.put(meshUv)
        meshUvBuf.position(0)
        meshWarpBuf.put(meshWarp)
        meshWarpBuf.position(0)

        val prevPing = currPing
        val nextPing = 1 - currPing
        currPing = nextPing

        for (i in 0 until 32) qUniformBuf[i] = v[ctx.slotQ[i]].toFloat()

        // === PASS 1: Render Warped Previous Frame into nextPing FBO ===
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbos[nextPing])
        GLES20.glViewport(0, 0, fboWidth, fboHeight)
        GLES20.glDisable(GLES20.GL_BLEND)

        val warpHandles = customWarpHandles ?: baseWarpHandles
        if (warpHandles != null) {
            GLES20.glUseProgram(warpHandles.program)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[prevPing])
            if (warpHandles.prevTexLoc >= 0) GLES20.glUniform1i(warpHandles.prevTexLoc, 0)

            if (warpHandles.noiseTexLoc >= 0 && noiseTexId != 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, noiseTexId)
                GLES20.glUniform1i(warpHandles.noiseTexLoc, 2)
            }

            if (warpHandles.decayLoc >= 0) GLES20.glUniform1f(warpHandles.decayLoc, decay)
            if (warpHandles.darkenCenterLoc >= 0) GLES20.glUniform1f(warpHandles.darkenCenterLoc, darkenCenter)
            if (warpHandles.texWrapLoc >= 0) GLES20.glUniform1f(warpHandles.texWrapLoc, if (texWrap) 1f else 0f)
            if (warpHandles.warpTimeLoc >= 0) GLES20.glUniform1f(warpHandles.warpTimeLoc, warpAnimTime)
            if (warpHandles.warpScaleLoc >= 0) GLES20.glUniform1f(warpHandles.warpScaleLoc, preset.fWarpScale)

            uploadMd2Uniforms(
                timeSec = timeSec,
                qLoc = warpHandles.qLoc,
                audioLoc = warpHandles.audioLoc,
                audioAttLoc = warpHandles.audioAttLoc,
                timeFrameLoc = warpHandles.timeFrameLoc,
                texSizeLoc = warpHandles.texSizeLoc,
                roamCosLoc = warpHandles.roamCosLoc,
                roamSinLoc = warpHandles.roamSinLoc,
                slowRoamCosLoc = warpHandles.slowRoamCosLoc,
                slowRoamSinLoc = warpHandles.slowRoamSinLoc,
                randPresetLoc = warpHandles.randPresetLoc,
                randFrameLoc = warpHandles.randFrameLoc,
                hueShaderLoc = -1
            )

            GLES20.glEnableVertexAttribArray(warpHandles.posLoc)
            GLES20.glVertexAttribPointer(warpHandles.posLoc, 2, GLES20.GL_FLOAT, false, 0, meshPosBuf)
            GLES20.glEnableVertexAttribArray(warpHandles.uvLoc)
            GLES20.glVertexAttribPointer(warpHandles.uvLoc, 2, GLES20.GL_FLOAT, false, 0, meshUvBuf)
            if (warpHandles.warpAttrLoc >= 0) {
                GLES20.glEnableVertexAttribArray(warpHandles.warpAttrLoc)
                GLES20.glVertexAttribPointer(warpHandles.warpAttrLoc, 1, GLES20.GL_FLOAT, false, 0, meshWarpBuf)
            }
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, INDEX_COUNT, GLES20.GL_UNSIGNED_SHORT, meshIndexBuf)
            GLES20.glDisableVertexAttribArray(warpHandles.posLoc)
            GLES20.glDisableVertexAttribArray(warpHandles.uvLoc)
            if (warpHandles.warpAttrLoc >= 0) GLES20.glDisableVertexAttribArray(warpHandles.warpAttrLoc)
        }

        // === PASS 2: Draw Borders, Motion Vectors, Custom Shapes, Waveforms ===
        drawBorders()
        drawMotionVectors()
        drawCustomShapes()
        val waveDrawn = drawMainWaveform(preset, timeSec, aspect)
        drawCustomWaves()

        // If an MD2 preset hid the main waveform expecting a custom shader that didn't compile on ES 2.0,
        // inject a subtle audio-reactive seed ring so the feedback buffer doesn't stay pitch-black.
        if (!waveDrawn && compiledWaves.isEmpty() && compiledShapes.isEmpty() && customWarpHandles == null) {
            drawFallbackSeedRing(timeSec, aspect)
        }

        // === PASS 3: Composite Output to Screen ===
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, screenWidth, screenHeight)
        GLES20.glDisable(GLES20.GL_BLEND)

        val compHandles = customCompHandles ?: baseCompHandles
        if (compHandles != null) {
            GLES20.glUseProgram(compHandles.program)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[nextPing])
            if (compHandles.currTexLoc >= 0) GLES20.glUniform1i(compHandles.currTexLoc, 0)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[2])
            if (compHandles.oldTexLoc >= 0) GLES20.glUniform1i(compHandles.oldTexLoc, 1)

            if (compHandles.noiseTexLoc >= 0 && noiseTexId != 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, noiseTexId)
                GLES20.glUniform1i(compHandles.noiseTexLoc, 2)
            }

            val gamma = v[ctx.slotGammaAdj].toFloat().coerceAtLeast(0.35f)
            if (compHandles.invGammaLoc >= 0) GLES20.glUniform1f(compHandles.invGammaLoc, 1.0f / gamma)
            if (compHandles.echoZoomLoc >= 0) GLES20.glUniform1f(compHandles.echoZoomLoc, v[ctx.slotEchoZoom].toFloat())
            if (compHandles.echoAlphaLoc >= 0) GLES20.glUniform1f(compHandles.echoAlphaLoc, v[ctx.slotEchoAlpha].toFloat().coerceIn(0f, 0.85f))
            if (compHandles.echoOrientLoc >= 0) GLES20.glUniform1i(compHandles.echoOrientLoc, v[ctx.slotEchoOrient].toInt().coerceIn(0, 3))
            if (compHandles.brightenLoc >= 0) GLES20.glUniform1f(compHandles.brightenLoc, if (v[ctx.slotBrighten] >= 0.5) 1f else 0f)
            if (compHandles.darkenLoc >= 0) GLES20.glUniform1f(compHandles.darkenLoc, if (v[ctx.slotDarken] >= 0.5) 1f else 0f)
            if (compHandles.solarizeLoc >= 0) GLES20.glUniform1f(compHandles.solarizeLoc, if (v[ctx.slotSolarize] >= 0.5) 1f else 0f)
            if (compHandles.invertLoc >= 0) GLES20.glUniform1f(compHandles.invertLoc, if (v[ctx.slotInvert] >= 0.5) 1f else 0f)
            if (compHandles.shaderAmountLoc >= 0) GLES20.glUniform1f(compHandles.shaderAmountLoc, preset.fShader.coerceIn(0f, 1f))
            if (compHandles.shaderTimeLoc >= 0) GLES20.glUniform1f(compHandles.shaderTimeLoc, timeSec)
            if (compHandles.crossfadeLoc >= 0) GLES20.glUniform1f(compHandles.crossfadeLoc, crossfadeProgress)

            uploadMd2Uniforms(
                timeSec = timeSec,
                qLoc = compHandles.qLoc,
                audioLoc = compHandles.audioLoc,
                audioAttLoc = compHandles.audioAttLoc,
                timeFrameLoc = compHandles.timeFrameLoc,
                texSizeLoc = compHandles.texSizeLoc,
                roamCosLoc = compHandles.roamCosLoc,
                roamSinLoc = compHandles.roamSinLoc,
                slowRoamCosLoc = compHandles.slowRoamCosLoc,
                slowRoamSinLoc = compHandles.slowRoamSinLoc,
                randPresetLoc = compHandles.randPresetLoc,
                randFrameLoc = compHandles.randFrameLoc,
                hueShaderLoc = compHandles.hueShaderLoc
            )

            GLES20.glEnableVertexAttribArray(compHandles.posLoc)
            GLES20.glVertexAttribPointer(compHandles.posLoc, 2, GLES20.GL_FLOAT, false, 0, quadPosBuf)
            GLES20.glEnableVertexAttribArray(compHandles.uvLoc)
            GLES20.glVertexAttribPointer(compHandles.uvLoc, 2, GLES20.GL_FLOAT, false, 0, quadUvBuf)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(compHandles.posLoc)
            GLES20.glDisableVertexAttribArray(compHandles.uvLoc)
        }
    }

    private fun uploadMd2Uniforms(
        timeSec: Float,
        qLoc: Int,
        audioLoc: Int,
        audioAttLoc: Int,
        timeFrameLoc: Int,
        texSizeLoc: Int,
        roamCosLoc: Int,
        roamSinLoc: Int,
        slowRoamCosLoc: Int,
        slowRoamSinLoc: Int,
        randPresetLoc: Int,
        randFrameLoc: Int,
        hueShaderLoc: Int
    ) {
        if (qLoc >= 0) GLES20.glUniform4fv(qLoc, 8, qUniformBuf, 0)
        if (audioLoc >= 0) GLES20.glUniform4f(audioLoc, snapshot.bass, snapshot.mid, snapshot.treb, 1f)
        if (audioAttLoc >= 0) GLES20.glUniform4f(audioAttLoc, snapshot.bassAtt, snapshot.midAtt, snapshot.trebAtt, 1f)
        if (timeFrameLoc >= 0) GLES20.glUniform4f(timeFrameLoc, timeSec, frameCounter.toFloat(), currentFps.toFloat(), crossfadeProgress)
        if (texSizeLoc >= 0) GLES20.glUniform4f(texSizeLoc, fboWidth.toFloat(), fboHeight.toFloat(), 1f / fboWidth, 1f / fboHeight)
        if (roamCosLoc >= 0) {
            GLES20.glUniform4f(
                roamCosLoc,
                0.5f + 0.5f * cos(timeSec * 0.30f),
                0.5f + 0.5f * cos(timeSec * 0.43f),
                0.5f + 0.5f * cos(timeSec * 0.57f),
                0.5f + 0.5f * cos(timeSec * 0.71f)
            )
        }
        if (roamSinLoc >= 0) {
            GLES20.glUniform4f(
                roamSinLoc,
                0.5f + 0.5f * sin(timeSec * 0.30f),
                0.5f + 0.5f * sin(timeSec * 0.43f),
                0.5f + 0.5f * sin(timeSec * 0.57f),
                0.5f + 0.5f * sin(timeSec * 0.71f)
            )
        }
        if (slowRoamCosLoc >= 0) {
            GLES20.glUniform4f(
                slowRoamCosLoc,
                0.5f + 0.5f * cos(timeSec * 0.08f),
                0.5f + 0.5f * cos(timeSec * 0.11f),
                0.5f + 0.5f * cos(timeSec * 0.15f),
                0.5f + 0.5f * cos(timeSec * 0.19f)
            )
        }
        if (slowRoamSinLoc >= 0) {
            GLES20.glUniform4f(
                slowRoamSinLoc,
                0.5f + 0.5f * sin(timeSec * 0.08f),
                0.5f + 0.5f * sin(timeSec * 0.11f),
                0.5f + 0.5f * sin(timeSec * 0.15f),
                0.5f + 0.5f * sin(timeSec * 0.19f)
            )
        }
        if (randPresetLoc >= 0) {
            GLES20.glUniform4f(randPresetLoc, randPresetVec[0], randPresetVec[1], randPresetVec[2], randPresetVec[3])
        }
        if (randFrameLoc >= 0) {
            GLES20.glUniform4f(randFrameLoc, Random.nextFloat(), Random.nextFloat(), Random.nextFloat(), Random.nextFloat())
        }
        if (hueShaderLoc >= 0) {
            GLES20.glUniform3f(
                hueShaderLoc,
                0.6f + 0.4f * sin(timeSec * 0.4f),
                0.6f + 0.4f * sin(timeSec * 0.4f + 2.094f),
                0.6f + 0.4f * sin(timeSec * 0.4f + 4.188f)
            )
        }
    }

    private fun drawBorders() {
        val v = ctx.vars
        val obA = v[ctx.slotObA].toFloat().coerceIn(0f, 1f)
        val obSize = v[ctx.slotObSize].toFloat().coerceIn(0f, 0.4f)
        if (obA > 0.005f && obSize > 0.001f) {
            drawBorderFrame(
                outer = 1.0f,
                inner = 1.0f - obSize * 2f,
                r = v[ctx.slotObR].toFloat(),
                g = v[ctx.slotObG].toFloat(),
                b = v[ctx.slotObB].toFloat(),
                a = obA
            )
        }
        val ibA = v[ctx.slotIbA].toFloat().coerceIn(0f, 1f)
        val ibSize = v[ctx.slotIbSize].toFloat().coerceIn(0f, 0.4f)
        if (ibA > 0.005f && ibSize > 0.001f) {
            val outer = (1.0f - obSize * 2f).coerceAtLeast(0.2f)
            drawBorderFrame(
                outer = outer,
                inner = (outer - ibSize * 2f).coerceAtLeast(0.05f),
                r = v[ctx.slotIbR].toFloat(),
                g = v[ctx.slotIbG].toFloat(),
                b = v[ctx.slotIbB].toFloat(),
                a = ibA
            )
        }
    }

    private fun drawBorderFrame(outer: Float, inner: Float, r: Float, g: Float, b: Float, a: Float) {
        val pts = floatArrayOf(
            -outer, -outer, -inner, -inner,
            outer, -outer, inner, -inner,
            outer, outer, inner, inner,
            -outer, outer, -inner, inner,
            -outer, -outer, -inner, -inner
        )
        var ptr = 0
        val cr = r.coerceIn(0f, 1f)
        val cg = g.coerceIn(0f, 1f)
        val cb = b.coerceIn(0f, 1f)
        for (i in 0 until 10) {
            geomData[ptr++] = pts[i * 2]
            geomData[ptr++] = pts[i * 2 + 1]
            geomData[ptr++] = cr
            geomData[ptr++] = cg
            geomData[ptr++] = cb
            geomData[ptr++] = a
        }
        flushColoredGeometry(GLES20.GL_TRIANGLE_STRIP, 10, additive = false, lineWidth = 1f)
    }

    private fun drawMotionVectors() {
        val v = ctx.vars
        val mvA = v[ctx.slotMvA].toFloat().coerceIn(0f, 1f)
        if (mvA <= 0.005f) return
        val nx = v[ctx.slotMvX].toInt().coerceIn(1, 32)
        val ny = v[ctx.slotMvY].toInt().coerceIn(1, 24)
        val dx = v[ctx.slotMvDx].toFloat() * 2f
        val dy = v[ctx.slotMvDy].toFloat() * 2f
        val len = v[ctx.slotMvL].toFloat().coerceIn(0.1f, 3f)
        val r = v[ctx.slotMvR].toFloat().coerceIn(0f, 1f)
        val g = v[ctx.slotMvG].toFloat().coerceIn(0f, 1f)
        val b = v[ctx.slotMvB].toFloat().coerceIn(0f, 1f)

        var ptr = 0
        var count = 0
        for (iy in 0 until ny) {
            val y = ((iy + 0.5f) / ny) * 2f - 1f
            for (ix in 0 until nx) {
                if (count + 2 >= geomMaxVerts) break
                val x = ((ix + 0.5f) / nx) * 2f - 1f
                geomData[ptr++] = x
                geomData[ptr++] = y
                geomData[ptr++] = r
                geomData[ptr++] = g
                geomData[ptr++] = b
                geomData[ptr++] = mvA

                geomData[ptr++] = x + dx * len
                geomData[ptr++] = y + dy * len
                geomData[ptr++] = r
                geomData[ptr++] = g
                geomData[ptr++] = b
                geomData[ptr++] = mvA * 0.25f
                count += 2
            }
        }
        flushColoredGeometry(GLES20.GL_LINES, count, additive = true, lineWidth = 1.5f)
    }

    private fun drawMainWaveform(preset: MilkPreset, timeSec: Float, aspect: Float): Boolean {
        val v = ctx.vars
        val mode = v[ctx.slotWaveMode].toInt().coerceIn(0, 7)
        val alphaBase = v[ctx.slotWaveA].toFloat().coerceIn(0f, 1f)
        if (alphaBase <= 0.005f) return false

        var r = v[ctx.slotWaveR].toFloat().coerceIn(0f, 1f)
        var g = v[ctx.slotWaveG].toFloat().coerceIn(0f, 1f)
        var b = v[ctx.slotWaveB].toFloat().coerceIn(0f, 1f)
        val maximize = v[ctx.slotWaveBrighten] >= 0.5
        if (maximize) {
            val m = maxOf(r, g, b, 0.001f)
            if (m < 0.85f) {
                val boost = 0.95f / m
                r = (r * boost).coerceIn(0f, 1f)
                g = (g * boost).coerceIn(0f, 1f)
                b = (b * boost).coerceIn(0f, 1f)
            }
        }

        val cx = v[ctx.slotWaveX].toFloat() * 2f - 1f
        val cy = v[ctx.slotWaveY].toFloat() * 2f - 1f
        val mystery = v[ctx.slotWaveMystery].toFloat()
        val scale = preset.fWaveScale
        val n = 192
        val useThick = v[ctx.slotWaveThick] >= 0.5
        val useDots = v[ctx.slotWaveUseDots] >= 0.5
        val useAdditive = v[ctx.slotWaveAdditive] >= 0.5
        val lineW = if (useThick) 2.8f else 1.6f
        val modAlpha = if (preset.bModWaveAlphaByVolume) {
            val vol = ((snapshot.bass + snapshot.mid) * 0.5f).coerceIn(0f, 2f)
            (alphaBase * vol.coerceIn(0.25f, 1.2f)).coerceIn(0f, 1f)
        } else alphaBase

        var ptr = 0
        val scaleX = if (aspect > 1f) 1f / aspect else 1f
        val scaleY = if (aspect < 1f) aspect else 1f

        for (i in 0 until n) {
            val t = i / (n - 1).toFloat()
            val sampleIdx = ((i * 511) / (n - 1)).coerceIn(0, 511)
            val wl = snapshot.waveLeft[sampleIdx] * scale
            val wr = snapshot.waveRight[sampleIdx] * scale
            val wm = 0.5f * (wl + wr)

            val x: Float
            val y: Float
            when (mode) {
                0 -> {
                    val angle = t * (2f * PI.toFloat()) + mystery
                    val rad = 0.42f + wm * 0.28f
                    x = cx + rad * cos(angle) * scaleX
                    y = cy + rad * sin(angle) * scaleY
                }
                1 -> {
                    x = cx + wl * 0.55f * scaleX
                    y = cy + wr * 0.55f * scaleY
                }
                2 -> {
                    val angle = t * (6f * PI.toFloat()) + timeSec * 0.7f
                    val rad = (0.12f + 0.45f * t) + wm * 0.22f
                    x = cx + rad * cos(angle) * scaleX
                    y = cy + rad * sin(angle) * scaleY
                }
                3 -> {
                    x = (t * 2f - 1f) * 0.92f
                    y = cy + wm * 0.45f + mystery * 0.25f * (t - 0.5f)
                }
                4 -> {
                    x = cx + wm * 0.45f * scaleX
                    y = (t * 2f - 1f) * 0.92f
                }
                5 -> {
                    val angle = t * (2f * PI.toFloat()) * 2f
                    val rad = if (i < n / 2) 0.28f + wl * 0.2f else 0.56f + wr * 0.22f
                    x = cx + rad * cos(angle) * scaleX
                    y = cy + rad * sin(angle) * scaleY
                }
                6 -> {
                    val specIdx = (t * 110f).toInt().coerceIn(0, 255)
                    val mag = snapshot.spectrum[specIdx] * 0.24f * scale
                    val angle = t * (2f * PI.toFloat()) - PI.toFloat() * 0.5f
                    val rad = 0.24f + mag
                    x = cx + rad * cos(angle) * scaleX
                    y = cy + rad * sin(angle) * scaleY
                }
                else -> {
                    x = (t * 2f - 1f) * 0.96f
                    y = cy + 0.35f * sin(t * 6.283f + timeSec) * 0.15f + wm * 0.45f
                }
            }

            geomData[ptr++] = x.coerceIn(-2.2f, 2.2f)
            geomData[ptr++] = y.coerceIn(-2.2f, 2.2f)
            geomData[ptr++] = r
            geomData[ptr++] = g
            geomData[ptr++] = b
            geomData[ptr++] = modAlpha
        }

        val prim = if (useDots) GLES20.GL_POINTS else GLES20.GL_LINE_STRIP
        flushColoredGeometry(prim, n, additive = useAdditive, lineWidth = lineW)
        return true
    }

    private fun drawFallbackSeedRing(timeSec: Float, aspect: Float) {
        val n = 96
        val scaleX = if (aspect > 1f) 1f / aspect else 1f
        val scaleY = if (aspect < 1f) aspect else 1f
        val r = (0.5f + 0.5f * sin(timeSec * 0.9f + snapshot.bass)).coerceIn(0.1f, 1f)
        val g = (0.5f + 0.5f * sin(timeSec * 1.1f + 2.09f)).coerceIn(0.1f, 1f)
        val b = (0.5f + 0.5f * cos(timeSec * 1.3f + snapshot.treb)).coerceIn(0.2f, 1f)
        var ptr = 0
        for (i in 0 until n) {
            val t = i / (n - 1).toFloat()
            val sIdx = ((i * 511) / (n - 1)).coerceIn(0, 511)
            val wm = 0.5f * (snapshot.waveLeft[sIdx] + snapshot.waveRight[sIdx])
            val rad = 0.34f + wm * 0.24f
            val angle = t * 2f * PI.toFloat() + timeSec * 0.25f
            geomData[ptr++] = rad * cos(angle) * scaleX
            geomData[ptr++] = rad * sin(angle) * scaleY
            geomData[ptr++] = r
            geomData[ptr++] = g
            geomData[ptr++] = b
            geomData[ptr++] = 0.55f
        }
        flushColoredGeometry(GLES20.GL_LINE_STRIP, n, additive = true, lineWidth = 2.0f)
    }

    private fun drawCustomWaves() {
        if (compiledWaves.isEmpty()) return
        val v = ctx.vars
        for (cw in compiledWaves) {
            val cfg = cw.config
            loadTRegs(cw.tRegs)
            v[ctx.slotSamples] = cfg.samples.toDouble()
            v[ctx.slotSpectrum] = if (cfg.bSpectrum) 1.0 else 0.0
            v[ctx.slotScaling] = cfg.scaling.toDouble()
            v[ctx.slotSmoothing] = cfg.smoothing.toDouble()
            v[ctx.slotAdditive] = if (cfg.bAdditive) 1.0 else 0.0
            v[ctx.slotThick] = if (cfg.bDrawThick) 1.0 else 0.0
            v[ctx.slotR] = cfg.r.toDouble()
            v[ctx.slotG] = cfg.g.toDouble()
            v[ctx.slotB] = cfg.b.toDouble()
            v[ctx.slotA] = cfg.a.toDouble()

            cw.perFrame?.eval(ctx)
            saveTRegs(cw.tRegs)

            val baseR = v[ctx.slotR]
            val baseG = v[ctx.slotG]
            val baseB = v[ctx.slotB]
            val baseA = v[ctx.slotA]
            val isSpectrum = v[ctx.slotSpectrum] >= 0.5
            val waveScale = v[ctx.slotScaling].toFloat()
            val useAdditive = v[ctx.slotAdditive] >= 0.5
            val useThick = v[ctx.slotThick] >= 0.5
            val n = v[ctx.slotSamples].toInt().coerceIn(16, 512)
            var ptr = 0

            for (i in 0 until n) {
                val sample = i / (n - 1).toDouble()
                val sIdx = ((i * 511) / max(1, n - 1)).coerceIn(0, 511)
                val val1 = if (isSpectrum) snapshot.spectrum[sIdx / 2] * waveScale else snapshot.waveLeft[sIdx] * waveScale
                val val2 = if (isSpectrum) snapshot.spectrum[sIdx / 2] * waveScale else snapshot.waveRight[sIdx] * waveScale

                v[ctx.slotSample] = sample
                v[ctx.slotValue1] = val1.toDouble()
                v[ctx.slotValue2] = val2.toDouble()
                v[ctx.slotX] = sample
                v[ctx.slotY] = 0.5 + val1 * 0.25
                v[ctx.slotR] = baseR
                v[ctx.slotG] = baseG
                v[ctx.slotB] = baseB
                v[ctx.slotA] = baseA

                cw.perPoint?.eval(ctx)

                geomData[ptr++] = (v[ctx.slotX].toFloat() * 2f - 1f).coerceIn(-2.5f, 2.5f)
                geomData[ptr++] = (v[ctx.slotY].toFloat() * 2f - 1f).coerceIn(-2.5f, 2.5f)
                geomData[ptr++] = v[ctx.slotR].toFloat().coerceIn(0f, 1f)
                geomData[ptr++] = v[ctx.slotG].toFloat().coerceIn(0f, 1f)
                geomData[ptr++] = v[ctx.slotB].toFloat().coerceIn(0f, 1f)
                geomData[ptr++] = v[ctx.slotA].toFloat().coerceIn(0f, 1f)
            }

            val prim = if (cfg.bUseDots) GLES20.GL_POINTS else GLES20.GL_LINE_STRIP
            val lw = if (useThick) 2.8f else 1.6f
            flushColoredGeometry(prim, n, additive = useAdditive, lineWidth = lw)
        }
    }

    private fun drawCustomShapes() {
        if (compiledShapes.isEmpty()) return
        val v = ctx.vars
        val aspect = fboWidth.toFloat() / fboHeight.toFloat()
        val scaleX = if (aspect > 1f) 1f / aspect else 1f
        val scaleY = if (aspect < 1f) aspect else 1f

        for (cs in compiledShapes) {
            val cfg = cs.config
            loadTRegs(cs.tRegs)
            v[ctx.slotInstances] = cfg.numInst.toDouble()
            for (inst in 0 until cfg.numInst) {
                v[ctx.slotInstance] = inst.toDouble()
                v[ctx.slotX] = cfg.x.toDouble()
                v[ctx.slotY] = cfg.y.toDouble()
                v[ctx.slotRad] = cfg.rad.toDouble()
                v[ctx.slotAng] = cfg.ang.toDouble()
                v[ctx.slotTexAng] = cfg.texAng.toDouble()
                v[ctx.slotTexZoom] = cfg.texZoom.toDouble()
                v[ctx.slotSides] = cfg.sides.toDouble()
                v[ctx.slotAdditive] = if (cfg.additive) 1.0 else 0.0
                v[ctx.slotThick] = if (cfg.thickOutline) 1.0 else 0.0
                v[ctx.slotTextured] = if (cfg.textured) 1.0 else 0.0
                v[ctx.slotR] = cfg.r.toDouble()
                v[ctx.slotG] = cfg.g.toDouble()
                v[ctx.slotB] = cfg.b.toDouble()
                v[ctx.slotA] = cfg.a.toDouble()
                v[ctx.slotR2] = cfg.r2.toDouble()
                v[ctx.slotG2] = cfg.g2.toDouble()
                v[ctx.slotB2] = cfg.b2.toDouble()
                v[ctx.slotA2] = cfg.a2.toDouble()
                v[ctx.slotBorderR] = cfg.borderR.toDouble()
                v[ctx.slotBorderG] = cfg.borderG.toDouble()
                v[ctx.slotBorderB] = cfg.borderB.toDouble()
                v[ctx.slotBorderA] = cfg.borderA.toDouble()

                cs.perFrame?.eval(ctx)

                val cx = v[ctx.slotX].toFloat() * 2f - 1f
                val cy = v[ctx.slotY].toFloat() * 2f - 1f
                val rad = v[ctx.slotRad].toFloat().coerceIn(0.002f, 2.0f) * 1.8f
                val ang0 = v[ctx.slotAng].toFloat()
                val sides = v[ctx.slotSides].toInt().coerceIn(3, 64)
                val useAdditive = v[ctx.slotAdditive] >= 0.5
                val useThick = v[ctx.slotThick] >= 0.5

                val r1 = v[ctx.slotR].toFloat().coerceIn(0f, 1f)
                val g1 = v[ctx.slotG].toFloat().coerceIn(0f, 1f)
                val b1 = v[ctx.slotB].toFloat().coerceIn(0f, 1f)
                val a1 = v[ctx.slotA].toFloat().coerceIn(0f, 1f)

                val r2 = v[ctx.slotR2].toFloat().coerceIn(0f, 1f)
                val g2 = v[ctx.slotG2].toFloat().coerceIn(0f, 1f)
                val b2 = v[ctx.slotB2].toFloat().coerceIn(0f, 1f)
                val a2 = v[ctx.slotA].toFloat().coerceIn(0f, 1f)

                if (a1 > 0.005f || a2 > 0.005f) {
                    var ptr = 0
                    geomData[ptr++] = cx
                    geomData[ptr++] = cy
                    geomData[ptr++] = r1
                    geomData[ptr++] = g1
                    geomData[ptr++] = b1
                    geomData[ptr++] = a1

                    for (s in 0..sides) {
                        val a = ang0 + (s * 2f * PI.toFloat()) / sides
                        geomData[ptr++] = cx + rad * cos(a) * scaleX
                        geomData[ptr++] = cy + rad * sin(a) * scaleY
                        geomData[ptr++] = r2
                        geomData[ptr++] = g2
                        geomData[ptr++] = b2
                        geomData[ptr++] = a2
                    }
                    flushColoredGeometry(GLES20.GL_TRIANGLE_FAN, sides + 2, additive = useAdditive, lineWidth = 1f)
                }

                val ba = v[ctx.slotBorderA].toFloat().coerceIn(0f, 1f)
                if (ba > 0.005f) {
                    val br = v[ctx.slotBorderR].toFloat().coerceIn(0f, 1f)
                    val bg = v[ctx.slotBorderG].toFloat().coerceIn(0f, 1f)
                    val bb = v[ctx.slotBorderB].toFloat().coerceIn(0f, 1f)
                    var ptr = 0
                    for (s in 0..sides) {
                        val a = ang0 + (s * 2f * PI.toFloat()) / sides
                        geomData[ptr++] = cx + rad * cos(a) * scaleX
                        geomData[ptr++] = cy + rad * sin(a) * scaleY
                        geomData[ptr++] = br
                        geomData[ptr++] = bg
                        geomData[ptr++] = bb
                        geomData[ptr++] = ba
                    }
                    flushColoredGeometry(
                        GLES20.GL_LINE_STRIP,
                        sides + 1,
                        additive = useAdditive,
                        lineWidth = if (useThick) 2.8f else 1.6f
                    )
                }
            }
            saveTRegs(cs.tRegs)
        }
    }

    private fun flushColoredGeometry(mode: Int, vertexCount: Int, additive: Boolean, lineWidth: Float) {
        if (vertexCount <= 0 || colorProgram == 0) return
        val clampedVerts = vertexCount.coerceAtMost(geomMaxVerts)
        geomBuf.position(0)
        geomBuf.put(geomData, 0, clampedVerts * 6)
        geomBuf.position(0)

        GLES20.glEnable(GLES20.GL_BLEND)
        if (additive) {
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        } else {
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        }
        GLES20.glLineWidth(lineWidth)

        GLES20.glUseProgram(colorProgram)
        GLES20.glUniform1f(colorPointSizeLoc, lineWidth * 1.5f)

        val strideBytes = 6 * 4
        geomBuf.position(0)
        GLES20.glEnableVertexAttribArray(colorPosLoc)
        GLES20.glVertexAttribPointer(colorPosLoc, 2, GLES20.GL_FLOAT, false, strideBytes, geomBuf)

        geomBuf.position(2)
        GLES20.glEnableVertexAttribArray(colorColLoc)
        GLES20.glVertexAttribPointer(colorColLoc, 4, GLES20.GL_FLOAT, false, strideBytes, geomBuf)

        GLES20.glDrawArrays(mode, 0, clampedVerts)
        GLES20.glDisableVertexAttribArray(colorPosLoc)
        GLES20.glDisableVertexAttribArray(colorColLoc)
    }

    private fun buildProgramChecked(vsSource: String, fsSource: String): Int {
        val vs = compileShaderChecked(GLES20.GL_VERTEX_SHADER, vsSource)
        if (vs == 0) return 0
        val fs = compileShaderChecked(GLES20.GL_FRAGMENT_SHADER, fsSource)
        if (fs == 0) {
            GLES20.glDeleteShader(vs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        if (prog == 0) {
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            return 0
        }
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)

        val linked = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linked, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linked[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShaderChecked(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun allocFloatBuffer(size: Int): FloatBuffer {
        return ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    }

    private fun allocShortBuffer(size: Int): ShortBuffer {
        return ByteBuffer.allocateDirect(size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
    }
}
