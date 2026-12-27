package com.example.wallpaper

import android.content.SharedPreferences
import android.graphics.Canvas
import android.os.Build
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder

/**
 * Genuine Android Live Wallpaper Service hosting the Solaris Super Live Wallpaper.
 * Uses ScreenStateDetector to identify real Always-On Display (Doze/Off), Lock Screen,
 * and Home Screen states and choreographs the exact sun animation for each state.
 */
class SunWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = SolarisEngine()

    private inner class SolarisEngine : Engine(), Choreographer.FrameCallback {

        private val renderer = SolarWorldRenderer()
        private val motionTracker = MotionTracker(this@SunWallpaperService)
        private val prefsStore = WallpaperPreferencesStore(this@SunWallpaperService)

        private val screenStateDetector = ScreenStateDetector(this@SunWallpaperService) { snapshot ->
            handleDetectedState(snapshot, animate = true)
        }

        @Volatile
        private var currentSettings: WallpaperSettings = prefsStore.readSettings()
        private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

        private val choreographer: Choreographer = Choreographer.getInstance()
        private var isVisible = false
        private var isFrameScheduled = false
        private var lastFrameNanos = 0L
        private var surfaceWidth = 0
        private var surfaceHeight = 0

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setOffsetNotificationsEnabled(true)
            }

            currentSettings = prefsStore.readSettings()
            prefsListener = prefsStore.registerExternalListener { updated ->
                currentSettings = updated
                if (isVisible) {
                    if (updated.motionFollowEnabled) {
                        motionTracker.start()
                    } else {
                        motionTracker.stop()
                    }
                }
            }

            // Initialize directly from live ScreenStateDetector snapshot
            handleDetectedState(screenStateDetector.queryCurrentState(), animate = false)
            screenStateDetector.start()
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder?,
            format: Int,
            width: Int,
            height: Int,
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceWidth = width
            surfaceHeight = height
            drawFrame(dtSeconds = 0.016f)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            isVisible = visible
            if (visible) {
                // Re-evaluate screen state whenever wallpaper becomes visible
                screenStateDetector.evaluateNow(forceEmit = true)
                if (currentSettings.motionFollowEnabled) {
                    motionTracker.start()
                }
                startLoop()
            } else {
                stopLoop()
                motionTracker.stop()
            }
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int,
        ) {
            super.onOffsetsChanged(xOffset, yOffset, xOffsetStep, yOffsetStep, xPixelOffset, yPixelOffset)
            renderer.setScrollOffset((xOffset - 0.5f) * 2f)
        }

        override fun onTouchEvent(event: MotionEvent?) {
            super.onTouchEvent(event)
            val ev = event ?: return
            if (!currentSettings.touchFollowEnabled || surfaceWidth <= 0 || surfaceHeight <= 0) return

            val nx = (ev.x / surfaceWidth.toFloat()).coerceIn(0f, 1f)
            val ny = (ev.y / surfaceHeight.toFloat()).coerceIn(0f, 1f)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> renderer.onTouchStartOrMove(nx, ny, spawnRipple = true)
                MotionEvent.ACTION_MOVE -> renderer.onTouchStartOrMove(nx, ny, spawnRipple = false)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> renderer.onTouchUp()
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder?) {
            stopLoop()
            motionTracker.stop()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            stopLoop()
            motionTracker.stop()
            screenStateDetector.stop()
            prefsListener?.let { prefsStore.unregisterExternalListener(it) }
            prefsListener = null
            prefsStore.dispose()
            super.onDestroy()
        }

        override fun doFrame(frameTimeNanos: Long) {
            isFrameScheduled = false
            if (!isVisible) return

            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            }
            lastFrameNanos = frameTimeNanos

            drawFrame(dt)
            scheduleNextFrame()
        }

        private fun handleDetectedState(snapshot: ScreenStateSnapshot, animate: Boolean) {
            prefsStore.saveLastDetectedPhase(snapshot.phase)
            when (snapshot.phase) {
                WallpaperPhase.AOD -> {
                    val immediate = !animate || snapshot.reason == ScreenStateReason.DISPLAY_OFF
                    renderer.setPhase(WallpaperPhase.AOD, immediate = immediate)
                    motionTracker.recenter()
                }
                WallpaperPhase.LOCK_SCREEN -> {
                    renderer.setPhase(WallpaperPhase.LOCK_SCREEN, immediate = !animate)
                }
                WallpaperPhase.HOME_SCREEN -> {
                    renderer.setPhase(WallpaperPhase.HOME_SCREEN, immediate = !animate)
                }
            }
        }

        private fun startLoop() {
            lastFrameNanos = 0L
            scheduleNextFrame()
        }

        private fun stopLoop() {
            if (isFrameScheduled) {
                choreographer.removeFrameCallback(this)
                isFrameScheduled = false
            }
        }

        private fun scheduleNextFrame() {
            if (!isFrameScheduled && isVisible) {
                isFrameScheduled = true
                choreographer.postFrameCallback(this)
            }
        }

        private fun drawFrame(dtSeconds: Float) {
            val holder = surfaceHolder ?: return
            var canvas: Canvas? = null
            try {
                canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    holder.lockHardwareCanvas()
                } else {
                    holder.lockCanvas()
                }
                if (canvas != null) {
                    val w = canvas.width
                    val h = canvas.height
                    surfaceWidth = w
                    surfaceHeight = h
                    renderer.updateAndDraw(
                        canvas = canvas,
                        width = w,
                        height = h,
                        dtSeconds = dtSeconds,
                        settings = currentSettings,
                        motionX = motionTracker.targetX,
                        motionY = motionTracker.targetY,
                    )
                }
            } catch (_: Throwable) {
                // Surface might be tearing down during unlock or display reconfiguration
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (_: Throwable) {
                        // Ignore stale surface post errors
                    }
                }
            }
        }
    }
}
