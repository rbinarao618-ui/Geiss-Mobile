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

data class GeissTelemetry(
    val fps: Int = 60,
    val bass: Float = 0f,
    val mid: Float = 0f,
    val treb: Float = 0f,
    val isBeat: Boolean = false,
    val evalError: String? = null
)

/**
 * High-performance OpenGL ES 2.0 port of the Geiss / MilkDrop rendering pipeline:
 * - Capped 512px FBO ping-pong render targets (sharp plasma glow + 4x-6x lower mobile fillrate)
 * - 20x16 warp mesh with fast-path transforms when per_pixel is absent or zoomexp == 1.0
 * - GPU fragment-shader spatial warp field (zero CPU sin/cos per vertex for base warp)
 * - Borders (ob_*, ib_*), motion vectors (mv_*), 8 waveform modes, custom waves & shapes
 * - Smooth preset crossfading + Live Wallpaper offset/touch support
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
    }

    private var warpProgram = 0
    private var colorProgram = 0
    private var compProgram = 0

    private var warpPosLoc = 0
    private var warpUvLoc = 0
    private var warpPrevTexLoc = 0
    private var warpDecayLoc = 0
    private var warpDarkenCenterLoc = 0
    private var warpAmountLoc = 0
    private var warpTimeLoc = 0
    private var warpScaleLoc = 0

    private var colorPosLoc = 0
    private var colorColLoc = 0
    private var colorPointSizeLoc = 0

    private var compPosLoc = 0
    private var compUvLoc = 0
    private var compCurrTexLoc = 0
    private var compOldTexLoc = 0
    private var compInvGammaLoc = 0
    private var compEchoZoomLoc = 0
    private var compEchoAlphaLoc = 0
    private var compEchoOrientLoc = 0
    private var compBrightenLoc = 0
    private var compDarkenLoc = 0
    private var compSolarizeLoc = 0
    private var compInvertLoc = 0
    private var compCrossfadeLoc = 0

    private val fbos = IntArray(3)
    private val textures = IntArray(3)
    private var currPing = 0
    private var fboWidth = 384
    private var fboHeight = 512
    private var screenWidth = 384
    private var screenHeight = 512

    private val meshPos = FloatArray(VERTEX_COUNT * 2)
    private val meshUv = FloatArray(VERTEX_COUNT * 2)
    private val meshPosBuf: FloatBuffer = allocFloatBuffer(VERTEX_COUNT * 2)
    private val meshUvBuf: FloatBuffer = allocFloatBuffer(VERTEX_COUNT * 2)
    private val meshIndexBuf: ShortBuffer = allocShortBuffer(INDEX_COUNT)

    private val quadPosBuf: FloatBuffer = allocFloatBuffer(8).apply {
        put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        position(0)
    }
    private val quadUvBuf: FloatBuffer = allocFloatBuffer(8).apply {
        put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
        position(0)
    }

    private val geomMaxVerts = 1536
    private val geomData = FloatArray(geomMaxVerts * 6)
    private val geomBuf: FloatBuffer = allocFloatBuffer(geomMaxVerts * 6)

    private val ctx = MilkVariableContext()
    private val snapshot = AudioFrameSnapshot()

    @Volatile private var pendingPreset: MilkPreset? = null
    @Volatile private var activePreset: MilkPreset = MilkPresets.builtInPresets.first()
    private var compiledInit: ExprNode? = null
    private var compiledPerFrame: ExprNode? = null
    private var compiledPerPixel: ExprNode? = null

    private class CompiledWave(
        val config: CustomWaveConfig,
        val perFrame: ExprNode?,
        val perPoint: ExprNode?
    )

    private class CompiledShape(
        val config: CustomShapeConfig,
        val perFrame: ExprNode?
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
        if (preset.id == activePreset.id && preset.rawSource == activePreset.rawSource &&
            preset.perFrameCode == activePreset.perFrameCode &&
            preset.perPixelCode == activePreset.perPixelCode &&
            preset.fDecay == activePreset.fDecay &&
            preset.nWaveMode == activePreset.nWaveMode &&
            preset.zoom == activePreset.zoom &&
            preset.warp == activePreset.warp
        ) {
            return
        }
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

        warpProgram = buildProgram(GeissShaders.WARP_VERTEX, GeissShaders.WARP_FRAGMENT)
        warpPosLoc = GLES20.glGetAttribLocation(warpProgram, "aPosition")
        warpUvLoc = GLES20.glGetAttribLocation(warpProgram, "aTexCoord")
        warpPrevTexLoc = GLES20.glGetUniformLocation(warpProgram, "uPrevTex")
        warpDecayLoc = GLES20.glGetUniformLocation(warpProgram, "uDecay")
        warpDarkenCenterLoc = GLES20.glGetUniformLocation(warpProgram, "uDarkenCenter")
        warpAmountLoc = GLES20.glGetUniformLocation(warpProgram, "uWarpAmount")
        warpTimeLoc = GLES20.glGetUniformLocation(warpProgram, "uWarpTime")
        warpScaleLoc = GLES20.glGetUniformLocation(warpProgram, "uWarpScale")

        colorProgram = buildProgram(GeissShaders.COLOR_VERTEX, GeissShaders.COLOR_FRAGMENT)
        colorPosLoc = GLES20.glGetAttribLocation(colorProgram, "aPosition")
        colorColLoc = GLES20.glGetAttribLocation(colorProgram, "aColor")
        colorPointSizeLoc = GLES20.glGetUniformLocation(colorProgram, "uPointSize")

        compProgram = buildProgram(GeissShaders.COMPOSITE_VERTEX, GeissShaders.COMPOSITE_FRAGMENT)
        compPosLoc = GLES20.glGetAttribLocation(compProgram, "aPosition")
        compUvLoc = GLES20.glGetAttribLocation(compProgram, "aTexCoord")
        compCurrTexLoc = GLES20.glGetUniformLocation(compProgram, "uCurrTex")
        compOldTexLoc = GLES20.glGetUniformLocation(compProgram, "uOldTex")
        compInvGammaLoc = GLES20.glGetUniformLocation(compProgram, "uInvGamma")
        compEchoZoomLoc = GLES20.glGetUniformLocation(compProgram, "uEchoZoom")
        compEchoAlphaLoc = GLES20.glGetUniformLocation(compProgram, "uEchoAlpha")
        compEchoOrientLoc = GLES20.glGetUniformLocation(compProgram, "uEchoOrient")
        compBrightenLoc = GLES20.glGetUniformLocation(compProgram, "uBrighten")
        compDarkenLoc = GLES20.glGetUniformLocation(compProgram, "uDarken")
        compSolarizeLoc = GLES20.glGetUniformLocation(compProgram, "uSolarize")
        compInvertLoc = GLES20.glGetUniformLocation(compProgram, "uInvert")
        compCrossfadeLoc = GLES20.glGetUniformLocation(compProgram, "uCrossfade")

        applyPresetOnGlThread(activePreset, captureCrossfade = false)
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
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)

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
        if (captureCrossfade && fbos[2] != 0) {
            val prevTex = textures[currPing]
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbos[2])
            GLES20.glViewport(0, 0, fboWidth, fboHeight)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glUseProgram(warpProgram)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, prevTex)
            GLES20.glUniform1i(warpPrevTexLoc, 0)
            GLES20.glUniform1f(warpDecayLoc, 1.0f)
            GLES20.glUniform1f(warpDarkenCenterLoc, 0.0f)
            GLES20.glUniform1f(warpAmountLoc, 0.0f)
            GLES20.glUniform1f(warpTimeLoc, 0.0f)
            GLES20.glUniform1f(warpScaleLoc, 1.0f)
            GLES20.glEnableVertexAttribArray(warpPosLoc)
            GLES20.glVertexAttribPointer(warpPosLoc, 2, GLES20.GL_FLOAT, false, 0, quadPosBuf)
            GLES20.glEnableVertexAttribArray(warpUvLoc)
            GLES20.glVertexAttribPointer(warpUvLoc, 2, GLES20.GL_FLOAT, false, 0, quadUvBuf)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(warpPosLoc)
            GLES20.glDisableVertexAttribArray(warpUvLoc)
        }

        activePreset = preset
        ctx.clearUserVariables()
        compileError = null

        try {
            compiledInit = MilkExpressionCompiler.compile(preset.perFrameInitCode, ctx)
            compiledPerFrame = MilkExpressionCompiler.compile(preset.perFrameCode, ctx)
            compiledPerPixel = MilkExpressionCompiler.compile(preset.perPixelCode, ctx)

            compiledWaves = preset.customWaves.filter { it.enabled }.map { w ->
                CompiledWave(
                    config = w,
                    perFrame = MilkExpressionCompiler.compile(w.perFrameCode, ctx),
                    perPoint = MilkExpressionCompiler.compile(w.perPointCode, ctx)
                )
            }
            compiledShapes = preset.customShapes.filter { it.enabled }.map { s ->
                CompiledShape(
                    config = s,
                    perFrame = MilkExpressionCompiler.compile(s.perFrameCode, ctx)
                )
            }
        } catch (e: Exception) {
            compileError = e.message
            compiledInit = null
            compiledPerFrame = null
            compiledPerPixel = null
            compiledWaves = emptyList()
            compiledShapes = emptyList()
        }

        seedPresetDefaults(preset)
        compiledInit?.eval(ctx)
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
        v[ctx.slotMvA] = p.mvA.toDouble()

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

        val preset = activePreset
        val v = ctx.vars

        seedPresetDefaults(preset)
        v[ctx.slotTime] = timeSec.toDouble()
        v[ctx.slotFrame] = frameCounter.toDouble()
        v[ctx.slotFps] = currentFps.toDouble()
        v[ctx.slotProgress] = crossfadeProgress.toDouble()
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

        val aspect = fboWidth.toFloat() / fboHeight.toFloat()
        val warpAnimTime = timeSec * preset.fWarpAnimSpeed
        val perPixel = compiledPerPixel
        val hasTouch = touchDown
        val tX = touchX.toDouble()
        val tY = 1.0 - touchY.toDouble()

        val frameCr = cos(frameRot)
        val frameSr = sin(frameRot)
        val needPolar = perPixel != null || abs(frameZoomExp - 1.0) > 1e-3

        var vi = 0
        for (iy in 0..GRID_Y) {
            val ny = iy / GRID_Y.toDouble()
            for (ix in 0..GRID_X) {
                val nx = ix / GRID_X.toDouble()

                var vZoom = frameZoom
                var vZoomExp = frameZoomExp
                var vRot = frameRot
                var vCx = frameCx
                var vCy = frameCy
                var vDx = frameDx
                var vDy = frameDy
                var vSx = frameSx
                var vSy = frameSy
                var rad = 0.0

                if (needPolar) {
                    val rx = (nx - 0.5) * aspect
                    val ry = ny - 0.5
                    rad = sqrt(rx * rx + ry * ry) * 1.4142135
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
                    zoomSafe.pow((vZoomExp.coerceIn(0.1, 8.0) * (rad * 2.0 - 1.0)) * 0.5 + 1.0)
                }

                var u = (nx - vCx) / (zoomFactor * vSx.coerceIn(0.25, 4.0))
                var w = (ny - vCy) / (zoomFactor * vSy.coerceIn(0.25, 4.0))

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
                vi++
            }
        }
        meshUvBuf.put(meshUv)
        meshUvBuf.position(0)

        val prevPing = currPing
        val nextPing = 1 - currPing
        currPing = nextPing

        // === PASS 1: Render Warped Previous Frame into nextPing FBO ===
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbos[nextPing])
        GLES20.glViewport(0, 0, fboWidth, fboHeight)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glUseProgram(warpProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[prevPing])
        val wrapMode = if (texWrap) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrapMode)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrapMode)

        GLES20.glUniform1i(warpPrevTexLoc, 0)
        GLES20.glUniform1f(warpDecayLoc, decay)
        GLES20.glUniform1f(warpDarkenCenterLoc, darkenCenter)
        GLES20.glUniform1f(warpAmountLoc, (frameWarp * 0.0085).toFloat())
        GLES20.glUniform1f(warpTimeLoc, warpAnimTime)
        GLES20.glUniform1f(warpScaleLoc, preset.fWarpScale)

        GLES20.glEnableVertexAttribArray(warpPosLoc)
        GLES20.glVertexAttribPointer(warpPosLoc, 2, GLES20.GL_FLOAT, false, 0, meshPosBuf)
        GLES20.glEnableVertexAttribArray(warpUvLoc)
        GLES20.glVertexAttribPointer(warpUvLoc, 2, GLES20.GL_FLOAT, false, 0, meshUvBuf)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, INDEX_COUNT, GLES20.GL_UNSIGNED_SHORT, meshIndexBuf)
        GLES20.glDisableVertexAttribArray(warpPosLoc)
        GLES20.glDisableVertexAttribArray(warpUvLoc)

        // === PASS 2: Draw Borders, Motion Vectors, Custom Shapes, Waveforms ===
        drawBorders()
        drawMotionVectors()
        drawCustomShapes()
        drawMainWaveform(preset, timeSec, aspect)
        drawCustomWaves()

        // === PASS 3: Composite Output to Screen ===
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, screenWidth, screenHeight)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glUseProgram(compProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[nextPing])
        GLES20.glUniform1i(compCurrTexLoc, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[2])
        GLES20.glUniform1i(compOldTexLoc, 1)

        val gamma = v[ctx.slotGammaAdj].toFloat().coerceAtLeast(0.35f)
        GLES20.glUniform1f(compInvGammaLoc, 1.0f / gamma)
        GLES20.glUniform1f(compEchoZoomLoc, v[ctx.slotEchoZoom].toFloat())
        GLES20.glUniform1f(compEchoAlphaLoc, v[ctx.slotEchoAlpha].toFloat().coerceIn(0f, 0.85f))
        GLES20.glUniform1i(compEchoOrientLoc, v[ctx.slotEchoOrient].toInt().coerceIn(0, 3))
        GLES20.glUniform1f(compBrightenLoc, if (v[ctx.slotBrighten] >= 0.5) 1f else 0f)
        GLES20.glUniform1f(compDarkenLoc, if (v[ctx.slotDarken] >= 0.5) 1f else 0f)
        GLES20.glUniform1f(compSolarizeLoc, if (v[ctx.slotSolarize] >= 0.5) 1f else 0f)
        GLES20.glUniform1f(compInvertLoc, if (v[ctx.slotInvert] >= 0.5) 1f else 0f)
        GLES20.glUniform1f(compCrossfadeLoc, crossfadeProgress)

        GLES20.glEnableVertexAttribArray(compPosLoc)
        GLES20.glVertexAttribPointer(compPosLoc, 2, GLES20.GL_FLOAT, false, 0, quadPosBuf)
        GLES20.glEnableVertexAttribArray(compUvLoc)
        GLES20.glVertexAttribPointer(compUvLoc, 2, GLES20.GL_FLOAT, false, 0, quadUvBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(compPosLoc)
        GLES20.glDisableVertexAttribArray(compUvLoc)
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
        val nx = v[ctx.slotMvX].toInt().coerceIn(1, 24)
        val ny = v[ctx.slotMvY].toInt().coerceIn(1, 18)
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

    private fun drawMainWaveform(preset: MilkPreset, timeSec: Float, aspect: Float) {
        val v = ctx.vars
        val mode = v[ctx.slotWaveMode].toInt().coerceIn(0, 7)
        val alphaBase = v[ctx.slotWaveA].toFloat().coerceIn(0f, 1f)
        if (alphaBase <= 0.005f) return

        var r = v[ctx.slotWaveR].toFloat().coerceIn(0f, 1f)
        var g = v[ctx.slotWaveG].toFloat().coerceIn(0f, 1f)
        var b = v[ctx.slotWaveB].toFloat().coerceIn(0f, 1f)
        if (preset.bMaximizeWaveColor) {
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
        val lineW = if (preset.bWaveThick) 2.8f else 1.6f
        val modAlpha = if (preset.bModWaveAlphaByVolume) {
            val vol = ((snapshot.bass + snapshot.mid) * 0.5f).coerceIn(0f, 2f)
            (alphaBase * vol.coerceIn(0.25f, 1.2f)).coerceIn(0f, 1f)
        } else alphaBase

        var ptr = 0
        val invAspect = 1f / aspect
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
                    x = cx + (rad * cos(angle)) * invAspect
                    y = cy + rad * sin(angle)
                }
                1 -> {
                    x = cx + wl * 0.55f * invAspect
                    y = cy + wr * 0.55f
                }
                2 -> {
                    val angle = t * (6f * PI.toFloat()) + timeSec * 0.7f
                    val rad = (0.12f + 0.45f * t) + wm * 0.22f
                    x = cx + (rad * cos(angle)) * invAspect
                    y = cy + rad * sin(angle)
                }
                3 -> {
                    x = (t * 2f - 1f) * 0.92f
                    y = cy + wm * 0.45f + mystery * 0.25f * (t - 0.5f)
                }
                4 -> {
                    x = cx + wm * 0.45f * invAspect
                    y = (t * 2f - 1f) * 0.92f
                }
                5 -> {
                    val angle = t * (2f * PI.toFloat()) * 2f
                    val rad = if (i < n / 2) 0.28f + wl * 0.2f else 0.56f + wr * 0.22f
                    x = cx + (rad * cos(angle)) * invAspect
                    y = cy + rad * sin(angle)
                }
                6 -> {
                    val specIdx = (t * 110f).toInt().coerceIn(0, 255)
                    val mag = snapshot.spectrum[specIdx] * 0.24f * scale
                    val angle = t * (2f * PI.toFloat()) - PI.toFloat() * 0.5f
                    val rad = 0.24f + mag
                    x = cx + (rad * cos(angle)) * invAspect
                    y = cy + rad * sin(angle)
                }
                else -> {
                    x = (t * 2f - 1f) * 0.96f
                    y = cy + 0.35f * sin(t * 6.283f + timeSec) * 0.15f + wm * 0.45f
                }
            }

            geomData[ptr++] = x.coerceIn(-1.5f, 1.5f)
            geomData[ptr++] = y.coerceIn(-1.5f, 1.5f)
            geomData[ptr++] = r
            geomData[ptr++] = g
            geomData[ptr++] = b
            geomData[ptr++] = modAlpha
        }

        val prim = if (preset.bWaveDots) GLES20.GL_POINTS else GLES20.GL_LINE_STRIP
        flushColoredGeometry(prim, n, additive = preset.bAdditiveWaves, lineWidth = lineW)
    }

    private fun drawCustomWaves() {
        if (compiledWaves.isEmpty()) return
        val v = ctx.vars
        for (cw in compiledWaves) {
            val cfg = cw.config
            ctx.resetTRegisters()
            v[ctx.slotR] = cfg.r.toDouble()
            v[ctx.slotG] = cfg.g.toDouble()
            v[ctx.slotB] = cfg.b.toDouble()
            v[ctx.slotA] = cfg.a.toDouble()
            cw.perFrame?.eval(ctx)

            val baseR = v[ctx.slotR]
            val baseG = v[ctx.slotG]
            val baseB = v[ctx.slotB]
            val baseA = v[ctx.slotA]
            val n = cfg.samples.coerceIn(16, 256)
            var ptr = 0

            for (i in 0 until n) {
                val sample = i / (n - 1).toDouble()
                val sIdx = ((i * 511) / max(1, n - 1)).coerceIn(0, 511)
                val val1 = if (cfg.bSpectrum) snapshot.spectrum[sIdx / 2] * cfg.scaling else snapshot.waveLeft[sIdx] * cfg.scaling
                val val2 = if (cfg.bSpectrum) snapshot.spectrum[sIdx / 2] * cfg.scaling else snapshot.waveRight[sIdx] * cfg.scaling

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

                geomData[ptr++] = (v[ctx.slotX].toFloat() * 2f - 1f)
                geomData[ptr++] = (v[ctx.slotY].toFloat() * 2f - 1f)
                geomData[ptr++] = v[ctx.slotR].toFloat().coerceIn(0f, 1f)
                geomData[ptr++] = v[ctx.slotG].toFloat().coerceIn(0f, 1f)
                geomData[ptr++] = v[ctx.slotB].toFloat().coerceIn(0f, 1f)
                geomData[ptr++] = v[ctx.slotA].toFloat().coerceIn(0f, 1f)
            }

            val prim = if (cfg.bUseDots) GLES20.GL_POINTS else GLES20.GL_LINE_STRIP
            val lw = if (cfg.bDrawThick) 2.8f else 1.6f
            flushColoredGeometry(prim, n, additive = cfg.bAdditive, lineWidth = lw)
        }
    }

    private fun drawCustomShapes() {
        if (compiledShapes.isEmpty()) return
        val v = ctx.vars
        val invAspect = fboHeight.toFloat() / fboWidth.toFloat()

        for (cs in compiledShapes) {
            val cfg = cs.config
            v[ctx.slotInstances] = cfg.numInst.toDouble()
            for (inst in 0 until cfg.numInst) {
                ctx.resetTRegisters()
                v[ctx.slotInstance] = inst.toDouble()
                v[ctx.slotX] = cfg.x.toDouble()
                v[ctx.slotY] = cfg.y.toDouble()
                v[ctx.slotRad] = cfg.rad.toDouble()
                v[ctx.slotAng] = cfg.ang.toDouble()
                v[ctx.slotSides] = cfg.sides.toDouble()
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
                val rad = v[ctx.slotRad].toFloat().coerceIn(0.01f, 1.5f) * 2f
                val ang0 = v[ctx.slotAng].toFloat()
                val sides = v[ctx.slotSides].toInt().coerceIn(3, 48)

                val r1 = v[ctx.slotR].toFloat().coerceIn(0f, 1f)
                val g1 = v[ctx.slotG].toFloat().coerceIn(0f, 1f)
                val b1 = v[ctx.slotB].toFloat().coerceIn(0f, 1f)
                val a1 = v[ctx.slotA].toFloat().coerceIn(0f, 1f)

                val r2 = v[ctx.slotR2].toFloat().coerceIn(0f, 1f)
                val g2 = v[ctx.slotG2].toFloat().coerceIn(0f, 1f)
                val b2 = v[ctx.slotB2].toFloat().coerceIn(0f, 1f)
                val a2 = v[ctx.slotA2].toFloat().coerceIn(0f, 1f)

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
                        geomData[ptr++] = cx + (rad * cos(a)) * invAspect
                        geomData[ptr++] = cy + rad * sin(a)
                        geomData[ptr++] = r2
                        geomData[ptr++] = g2
                        geomData[ptr++] = b2
                        geomData[ptr++] = a2
                    }
                    flushColoredGeometry(GLES20.GL_TRIANGLE_FAN, sides + 2, additive = cfg.additive, lineWidth = 1f)
                }

                val ba = v[ctx.slotBorderA].toFloat().coerceIn(0f, 1f)
                if (ba > 0.005f) {
                    val br = v[ctx.slotBorderR].toFloat().coerceIn(0f, 1f)
                    val bg = v[ctx.slotBorderG].toFloat().coerceIn(0f, 1f)
                    val bb = v[ctx.slotBorderB].toFloat().coerceIn(0f, 1f)
                    var ptr = 0
                    for (s in 0..sides) {
                        val a = ang0 + (s * 2f * PI.toFloat()) / sides
                        geomData[ptr++] = cx + (rad * cos(a)) * invAspect
                        geomData[ptr++] = cy + rad * sin(a)
                        geomData[ptr++] = br
                        geomData[ptr++] = bg
                        geomData[ptr++] = bb
                        geomData[ptr++] = ba
                    }
                    flushColoredGeometry(
                        GLES20.GL_LINE_STRIP,
                        sides + 1,
                        additive = cfg.additive,
                        lineWidth = if (cfg.thickOutline) 2.8f else 1.6f
                    )
                }
            }
        }
    }

    private fun flushColoredGeometry(mode: Int, vertexCount: Int, additive: Boolean, lineWidth: Float) {
        if (vertexCount <= 0) return
        geomBuf.position(0)
        geomBuf.put(geomData, 0, vertexCount * 6)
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

        GLES20.glDrawArrays(mode, 0, vertexCount)
        GLES20.glDisableVertexAttribArray(colorPosLoc)
        GLES20.glDisableVertexAttribArray(colorColLoc)
    }

    private fun buildProgram(vsSource: String, fsSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSource)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSource)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    private fun allocFloatBuffer(size: Int): FloatBuffer {
        return ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    }

    private fun allocShortBuffer(size: Int): ShortBuffer {
        return ByteBuffer.allocateDirect(size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
    }
}
