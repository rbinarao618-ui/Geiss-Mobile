package com.example.geiss.wallpaper

import android.opengl.GLSurfaceView
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import com.example.data.PresetPreferencesRepository
import com.example.geiss.engine.GeissEngineBus
import com.example.geiss.engine.GeissRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface

/**
 * Official Android Live Wallpaper API service rendering the Geiss / MilkDrop OpenGL ES 2.0 engine.
 * Reacts live to GeissEngineBus audio playback, home screen swipe offsets, and touch ripples,
 * and pauses cleanly whenever the wallpaper is hidden.
 */
class GeissLiveWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = GeissWallpaperEngine()

    inner class GeissWallpaperEngine : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var glThread: WallpaperGLThread? = null
        private var renderer: GeissRenderer? = null
        private var surfaceWidth = 1
        private var surfaceHeight = 1

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)

            val r = GeissRenderer(
                audioAnalyzer = GeissEngineBus.analyzer,
                isPlayingProvider = { GeissEngineBus.isAudioPlaying },
                onTelemetry = null
            )
            renderer = r

            // Load persisted favorite or active preset if app isn't open
            scope.launch {
                val repo = PresetPreferencesRepository(applicationContext)
                val prefs = runCatching { repo.preferences.first() }.getOrNull()
                val busPreset = GeissEngineBus.activePreset.value
                val initial = prefs?.customPresets?.firstOrNull() ?: busPreset
                r.setPreset(initial, crossfade = false)

                GeissEngineBus.activePreset.collect { preset ->
                    r.setPreset(preset, crossfade = true)
                }
            }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            val r = renderer ?: return
            glThread?.requestExitAndWait()
            glThread = WallpaperGLThread(holder, r).apply { start() }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceWidth = width.coerceAtLeast(1)
            surfaceHeight = height.coerceAtLeast(1)
            glThread?.onWindowResize(surfaceWidth, surfaceHeight)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            glThread?.setVisible(visible)
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int
        ) {
            renderer?.updateWallpaperOffset(xOffset)
        }

        override fun onTouchEvent(event: MotionEvent) {
            val nx = event.x / surfaceWidth
            val ny = event.y / surfaceHeight
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    renderer?.updateTouch(nx, ny, true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    renderer?.updateTouch(nx, ny, false)
                }
            }
            super.onTouchEvent(event)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            glThread?.requestExitAndWait()
            glThread = null
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            glThread?.requestExitAndWait()
            glThread = null
            scope.cancel()
            super.onDestroy()
        }
    }

    private class WallpaperGLThread(
        private val surfaceHolder: SurfaceHolder,
        private val renderer: GLSurfaceView.Renderer
    ) : Thread("GeissWallpaperGL") {

        private val lock = Object()
        private var shouldExit = false
        private var isVisible = true
        private var width = 1
        private var height = 1
        private var sizeChanged = false

        fun setVisible(visible: Boolean) {
            synchronized(lock) {
                isVisible = visible
                lock.notifyAll()
            }
        }

        fun onWindowResize(w: Int, h: Int) {
            synchronized(lock) {
                width = w
                height = h
                sizeChanged = true
                lock.notifyAll()
            }
        }

        fun requestExitAndWait() {
            synchronized(lock) {
                shouldExit = true
                lock.notifyAll()
            }
            runCatching { join(1500) }
        }

        override fun run() {
            val egl = EGLContext.getEGL() as EGL10
            val display: EGLDisplay = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            if (display === EGL10.EGL_NO_DISPLAY) return

            val version = IntArray(2)
            if (!egl.eglInitialize(display, version)) return

            val configSpec = intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, 4, // EGL_OPENGL_ES2_BIT
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!egl.eglChooseConfig(display, configSpec, configs, 1, numConfigs) || numConfigs[0] == 0) {
                egl.eglTerminate(display)
                return
            }
            val config = configs[0]!!

            val attribList = intArrayOf(0x3098 /* EGL_CONTEXT_CLIENT_VERSION */, 2, EGL10.EGL_NONE)
            val eglContext = egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, attribList)
            if (eglContext === EGL10.EGL_NO_CONTEXT) {
                egl.eglTerminate(display)
                return
            }

            var eglSurface: EGLSurface? = null
            try {
                eglSurface = egl.eglCreateWindowSurface(display, config, surfaceHolder, null)
                if (eglSurface == null || eglSurface === EGL10.EGL_NO_SURFACE) return
                if (!egl.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) return

                renderer.onSurfaceCreated(null, config)

                while (true) {
                    var w: Int
                    var h: Int
                    var resized: Boolean

                    synchronized(lock) {
                        while (!shouldExit && !isVisible) {
                            lock.wait()
                        }
                        if (shouldExit) return
                        w = width
                        h = height
                        resized = sizeChanged
                        sizeChanged = false
                    }

                    if (resized) {
                        renderer.onSurfaceChanged(null, w, h)
                    }

                    val frameStart = System.nanoTime()
                    renderer.onDrawFrame(null)
                    egl.eglSwapBuffers(display, eglSurface)

                    // Cap at ~60fps cleanly without burning CPU on non-vsynced surfaces
                    val elapsedMs = (System.nanoTime() - frameStart) / 1_000_000L
                    if (elapsedMs < 15L) {
                        sleep(15L - elapsedMs)
                    }
                }
            } catch (_: InterruptedException) {
                // Clean exit
            } finally {
                runCatching {
                    egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
                    if (eglSurface != null && eglSurface !== EGL10.EGL_NO_SURFACE) {
                        egl.eglDestroySurface(display, eglSurface)
                    }
                    egl.eglDestroyContext(display, eglContext)
                    egl.eglTerminate(display)
                }
            }
        }
    }
}
