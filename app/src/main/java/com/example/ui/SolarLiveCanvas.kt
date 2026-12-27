package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.wallpaper.MotionTracker
import com.example.wallpaper.SolarWorldRenderer
import com.example.wallpaper.WallpaperPhase
import com.example.wallpaper.WallpaperSettings

@Composable
fun SolarLiveCanvas(
    phase: WallpaperPhase,
    phaseTriggerCount: Int,
    settings: WallpaperSettings,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val canvasCd = stringResource(R.string.cd_wallpaper_canvas)

    val renderer = remember { SolarWorldRenderer() }
    val motionTracker = remember(context) { MotionTracker(context) }

    val latestSettings by rememberUpdatedState(settings)
    var frameTick by remember { mutableLongStateOf(0L) }
    var lastFrameNanos by remember { mutableLongStateOf(0L) }
    var dtSeconds by remember { mutableStateOf(0.016f) }
    var isStarted by remember { mutableStateOf(true) }

    // Synchronize phase changes and trigger Home Screen pull-away-then-return choreography
    LaunchedEffect(phase, phaseTriggerCount) {
        renderer.setPhase(phase, immediate = phaseTriggerCount == 0 && phase == WallpaperPhase.HOME_SCREEN)
    }

    // Track lifecycle to pause/resume hardware sensors cleanly
    DisposableEffect(lifecycleOwner, motionTracker, settings.motionFollowEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                    isStarted = true
                    if (latestSettings.motionFollowEnabled) motionTracker.start()
                }
                Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_PAUSE -> {
                    isStarted = false
                    motionTracker.stop()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
            settings.motionFollowEnabled
        ) {
            motionTracker.start()
        } else {
            motionTracker.stop()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            motionTracker.stop()
        }
    }

    // Smooth vsync frame loop while screen is active
    LaunchedEffect(isStarted) {
        if (!isStarted) return@LaunchedEffect
        lastFrameNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                val dt = if (lastFrameNanos == 0L) {
                    0.016f
                } else {
                    ((nanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                }
                lastFrameNanos = nanos
                dtSeconds = dt
                frameTick = nanos
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = canvasCd }
            .pointerInput(settings.touchFollowEnabled) {
                if (!settings.touchFollowEnabled) return@pointerInput
                detectTapGestures(
                    onPress = { offset ->
                        if (size.width > 0 && size.height > 0) {
                            renderer.onTouchStartOrMove(
                                (offset.x / size.width.toFloat()).coerceIn(0f, 1f),
                                (offset.y / size.height.toFloat()).coerceIn(0f, 1f),
                                spawnRipple = true,
                            )
                            tryAwaitRelease()
                            renderer.onTouchUp()
                        }
                    },
                )
            }
            .pointerInput(settings.touchFollowEnabled) {
                if (!settings.touchFollowEnabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { offset ->
                        if (size.width > 0 && size.height > 0) {
                            renderer.onTouchStartOrMove(
                                (offset.x / size.width.toFloat()).coerceIn(0f, 1f),
                                (offset.y / size.height.toFloat()).coerceIn(0f, 1f),
                                spawnRipple = true,
                            )
                        }
                    },
                    onDragEnd = { renderer.onTouchUp() },
                    onDragCancel = { renderer.onTouchUp() },
                    onDrag = { change, _ ->
                        change.consume()
                        if (size.width > 0 && size.height > 0) {
                            renderer.onTouchStartOrMove(
                                (change.position.x / size.width.toFloat()).coerceIn(0f, 1f),
                                (change.position.y / size.height.toFloat()).coerceIn(0f, 1f),
                                spawnRipple = false,
                            )
                        }
                    },
                )
            },
    ) {
        // Read frameTick so Compose redraws cleanly every vsync
        val unusedTick = frameTick
        if (unusedTick >= 0L) {
            drawIntoCanvas { canvas ->
                renderer.updateAndDraw(
                    canvas = canvas.nativeCanvas,
                    width = size.width.toInt(),
                    height = size.height.toInt(),
                    dtSeconds = dtSeconds,
                    settings = latestSettings,
                    motionX = motionTracker.targetX,
                    motionY = motionTracker.targetY,
                )
            }
        }
    }
}
