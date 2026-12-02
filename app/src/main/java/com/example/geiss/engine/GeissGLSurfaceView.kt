package com.example.geiss.engine

import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.audio.AudioAnalyzer
import kotlinx.coroutines.flow.StateFlow

@Composable
fun GeissGLSurfaceView(
    presetFlow: StateFlow<MilkPreset>,
    audioAnalyzer: AudioAnalyzer,
    onTelemetry: (GeissTelemetry) -> Unit,
    onTapCanvas: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val renderer = remember(audioAnalyzer) {
        GeissRenderer(
            audioAnalyzer = audioAnalyzer,
            isPlayingProvider = { GeissEngineBus.isAudioPlaying },
            onTelemetry = onTelemetry
        )
    }

    // Collect preset changes cleanly inside LaunchedEffect without recomposing AndroidView
    LaunchedEffect(presetFlow, renderer) {
        presetFlow.collect { preset ->
            renderer.setPreset(preset, crossfade = true)
        }
    }

    val glView = remember {
        var downX = 0f
        var downY = 0f
        var downTime = 0L

        object : GLSurfaceView(context) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                val w = width.coerceAtLeast(1).toFloat()
                val h = height.coerceAtLeast(1).toFloat()
                val nx = event.x / w
                val ny = event.y / h

                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.x
                        downY = event.y
                        downTime = System.currentTimeMillis()
                        renderer.updateTouch(nx, ny, true)
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        renderer.updateTouch(nx, ny, true)
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        renderer.updateTouch(nx, ny, false)
                        val dx = event.x - downX
                        val dy = event.y - downY
                        val dt = System.currentTimeMillis() - downTime
                        if (dt < 260L && (dx * dx + dy * dy) < 900f) {
                            performClick()
                            onTapCanvas()
                        }
                        return true
                    }
                }
                return super.onTouchEvent(event)
            }

            override fun performClick(): Boolean {
                return super.performClick()
            }
        }.apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.onPause()
        }
    }

    val cdText = context.getString(R.string.cd_visualizer_canvas)
    AndroidView(
        factory = { glView },
        modifier = modifier.semantics {
            contentDescription = cdText
        }
    )
}
