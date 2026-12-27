package com.example.wallpaper

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import androidx.core.content.ContextCompat

enum class ScreenStateReason {
    DISPLAY_OFF,
    DISPLAY_DOZE,
    DREAMING,
    KEYGUARD_LOCKED,
    HOME_ACTIVE,
}

data class ScreenStateSnapshot(
    val phase: WallpaperPhase,
    val reason: ScreenStateReason,
    val displayState: Int,
    val isInteractive: Boolean,
    val isKeyguardLocked: Boolean,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Dedicated Android screen-state identifier that distinguishes:
 * - AOD (Always-On Display / Doze / Screen Off / Dreaming)
 * - LOCK_SCREEN (Display On while Keyguard is locked)
 * - HOME_SCREEN (Display On and Keyguard unlocked)
 *
 * Combines DisplayManager.DisplayListener (for real Doze/AOD changes),
 * PowerManager.isInteractive, KeyguardManager.isKeyguardLocked, and system broadcasts.
 */
class ScreenStateDetector(
    context: Context,
    private val onStateChanged: (ScreenStateSnapshot) -> Unit,
) {
    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val keyguardManager = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var isStarted = false
    private var isDreaming = false
    private var lastSnapshot: ScreenStateSnapshot? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                evaluateAndDispatch(forceReason = null)
            }
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isDreaming = false
                    evaluateAndDispatch(forcePhase = WallpaperPhase.AOD, forceReason = ScreenStateReason.DISPLAY_OFF)
                }
                Intent.ACTION_DREAMING_STARTED -> {
                    isDreaming = true
                    evaluateAndDispatch(forcePhase = WallpaperPhase.AOD, forceReason = ScreenStateReason.DREAMING)
                }
                Intent.ACTION_DREAMING_STOPPED -> {
                    isDreaming = false
                    evaluateAndDispatch(forceReason = null)
                }
                Intent.ACTION_SCREEN_ON -> {
                    evaluateAndDispatch(forceReason = null)
                }
                Intent.ACTION_USER_PRESENT -> {
                    isDreaming = false
                    evaluateAndDispatch(forcePhase = WallpaperPhase.HOME_SCREEN, forceReason = ScreenStateReason.HOME_ACTIVE)
                }
            }
        }
    }

    fun start() {
        if (isStarted) return
        isStarted = true

        displayManager?.registerDisplayListener(displayListener, mainHandler)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_DREAMING_STARTED)
            addAction(Intent.ACTION_DREAMING_STOPPED)
        }
        ContextCompat.registerReceiver(
            appContext,
            stateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        evaluateAndDispatch(forceReason = null, forceEmit = true)
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false
        displayManager?.unregisterDisplayListener(displayListener)
        try {
            appContext.unregisterReceiver(stateReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
        }
    }

    fun queryCurrentState(): ScreenStateSnapshot {
        val displayState = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.state
            ?: Display.STATE_UNKNOWN
        val isInteractive = powerManager?.isInteractive ?: true
        val isLocked = keyguardManager?.isKeyguardLocked == true

        val (phase, reason) = when {
            isDreaming -> WallpaperPhase.AOD to ScreenStateReason.DREAMING
            displayState == Display.STATE_DOZE || displayState == Display.STATE_DOZE_SUSPEND ->
                WallpaperPhase.AOD to ScreenStateReason.DISPLAY_DOZE
            displayState == Display.STATE_OFF || !isInteractive ->
                WallpaperPhase.AOD to ScreenStateReason.DISPLAY_OFF
            isLocked -> WallpaperPhase.LOCK_SCREEN to ScreenStateReason.KEYGUARD_LOCKED
            else -> WallpaperPhase.HOME_SCREEN to ScreenStateReason.HOME_ACTIVE
        }

        return ScreenStateSnapshot(
            phase = phase,
            reason = reason,
            displayState = displayState,
            isInteractive = isInteractive,
            isKeyguardLocked = isLocked,
        )
    }

    fun evaluateNow(forceEmit: Boolean = true) {
        evaluateAndDispatch(forceReason = null, forceEmit = forceEmit)
    }

    private fun evaluateAndDispatch(
        forcePhase: WallpaperPhase? = null,
        forceReason: ScreenStateReason? = null,
        forceEmit: Boolean = false,
    ) {
        val queried = queryCurrentState()
        val snapshot = if (forcePhase != null && forceReason != null) {
            queried.copy(phase = forcePhase, reason = forceReason)
        } else {
            queried
        }

        val previous = lastSnapshot
        if (forceEmit || previous == null || previous.phase != snapshot.phase || previous.reason != snapshot.reason) {
            lastSnapshot = snapshot
            onStateChanged(snapshot)
        }
    }
}
