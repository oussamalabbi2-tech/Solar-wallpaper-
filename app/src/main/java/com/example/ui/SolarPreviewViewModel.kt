package com.example.ui

import android.app.Application
import android.app.WallpaperManager
import android.content.ComponentName
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.wallpaper.ScreenStateDetector
import com.example.wallpaper.ScreenStateSnapshot
import com.example.wallpaper.SolarPalette
import com.example.wallpaper.SunWallpaperService
import com.example.wallpaper.WallpaperPhase
import com.example.wallpaper.WallpaperPreferencesStore
import com.example.wallpaper.WallpaperSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SolarStudioUiState(
    val currentPhase: WallpaperPhase = WallpaperPhase.HOME_SCREEN,
    val phaseTriggerCount: Int = 0,
    val detectedState: ScreenStateSnapshot? = null,
    val settings: WallpaperSettings = WallpaperSettings(),
    val showClockOverlay: Boolean = true,
    val isSequencePlaying: Boolean = false,
    val isSettingsSheetOpen: Boolean = false,
    val isWallpaperActive: Boolean = false,
    val autoSyncWithSystem: Boolean = true,
)

class SolarPreviewViewModel(application: Application) : AndroidViewModel(application) {
    private val prefsStore = WallpaperPreferencesStore(application)

    private val screenStateDetector = ScreenStateDetector(application) { snapshot ->
        handleSystemScreenState(snapshot)
    }

    private val _uiState = MutableStateFlow(
        SolarStudioUiState(
            settings = prefsStore.readSettings(),
            detectedState = screenStateDetector.queryCurrentState(),
            isWallpaperActive = checkIsWallpaperActive(application),
        ),
    )
    val uiState: StateFlow<SolarStudioUiState> = _uiState.asStateFlow()

    private var sequenceJob: Job? = null
    private var hasHandledInitialDetection = false

    init {
        viewModelScope.launch {
            prefsStore.settings.collect { newSettings ->
                _uiState.update { it.copy(settings = newSettings) }
            }
        }
        screenStateDetector.start()
    }

    private fun handleSystemScreenState(snapshot: ScreenStateSnapshot) {
        prefsStore.saveLastDetectedPhase(snapshot.phase)
        val shouldSyncPhase = _uiState.value.autoSyncWithSystem && !_uiState.value.isSequencePlaying
        val isFirst = !hasHandledInitialDetection
        hasHandledInitialDetection = true

        _uiState.update { state ->
            state.copy(
                detectedState = snapshot,
                currentPhase = if (shouldSyncPhase && !isFirst) snapshot.phase else state.currentPhase,
                phaseTriggerCount = if (shouldSyncPhase && !isFirst && state.currentPhase != snapshot.phase) {
                    state.phaseTriggerCount + 1
                } else {
                    state.phaseTriggerCount
                },
            )
        }
    }

    fun selectPhase(phase: WallpaperPhase) {
        stopSequence()
        _uiState.update {
            it.copy(
                currentPhase = phase,
                phaseTriggerCount = it.phaseTriggerCount + 1,
            )
        }
    }

    fun toggleSequence() {
        if (_uiState.value.isSequencePlaying) {
            stopSequence()
            return
        }
        sequenceJob?.cancel()
        sequenceJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSequencePlaying = true,
                    currentPhase = WallpaperPhase.AOD,
                    phaseTriggerCount = it.phaseTriggerCount + 1,
                )
            }
            delay(2000L)
            _uiState.update {
                it.copy(
                    currentPhase = WallpaperPhase.LOCK_SCREEN,
                    phaseTriggerCount = it.phaseTriggerCount + 1,
                )
            }
            delay(2350L)
            _uiState.update {
                it.copy(
                    currentPhase = WallpaperPhase.HOME_SCREEN,
                    phaseTriggerCount = it.phaseTriggerCount + 1,
                )
            }
            delay(2900L)
            _uiState.update { it.copy(isSequencePlaying = false) }
        }
    }

    private fun stopSequence() {
        sequenceJob?.cancel()
        sequenceJob = null
        if (_uiState.value.isSequencePlaying) {
            _uiState.update { it.copy(isSequencePlaying = false) }
        }
    }

    fun toggleClockOverlay() {
        _uiState.update { it.copy(showClockOverlay = !it.showClockOverlay) }
    }

    fun setSettingsSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isSettingsSheetOpen = open) }
    }

    fun setPalette(palette: SolarPalette) {
        prefsStore.update { it.copy(palette = palette) }
    }

    fun setMotionFollow(enabled: Boolean) {
        prefsStore.update { it.copy(motionFollowEnabled = enabled) }
    }

    fun setTouchFollow(enabled: Boolean) {
        prefsStore.update { it.copy(touchFollowEnabled = enabled) }
    }

    fun setShootingStars(enabled: Boolean) {
        prefsStore.update { it.copy(shootingStarsEnabled = enabled) }
    }

    fun setSensitivity(value: Float) {
        prefsStore.update { it.copy(sensitivity = value) }
    }

    fun setSunScale(value: Float) {
        prefsStore.update { it.copy(sunScale = value) }
    }

    fun setAnimSpeed(value: Float) {
        prefsStore.update { it.copy(animSpeed = value) }
    }

    fun resetDefaults() {
        prefsStore.resetDefaults()
    }

    fun refreshActiveStatus() {
        screenStateDetector.evaluateNow(forceEmit = false)
        _uiState.update {
            it.copy(isWallpaperActive = checkIsWallpaperActive(getApplication()))
        }
    }

    override fun onCleared() {
        sequenceJob?.cancel()
        screenStateDetector.stop()
        prefsStore.dispose()
        super.onCleared()
    }

    private fun checkIsWallpaperActive(app: Application): Boolean {
        return try {
            val info = WallpaperManager.getInstance(app).wallpaperInfo ?: return false
            val serviceComponent = ComponentName(app, SunWallpaperService::class.java)
            info.component == serviceComponent
        } catch (_: Throwable) {
            false
        }
    }
}
