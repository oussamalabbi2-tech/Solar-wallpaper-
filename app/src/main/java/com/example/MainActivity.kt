package com.example

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.SolarPreviewViewModel
import com.example.ui.SolarStudioScreen
import com.example.ui.theme.SolarisWallpaperTheme
import com.example.wallpaper.SunWallpaperService
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: SolarPreviewViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        setContent {
            SolarisWallpaperTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }
                val coroutineScope = rememberCoroutineScope()
                val unavailableMsg = getString(R.string.hint_live_wallpaper_unavailable)

                SolarStudioScreen(
                    state = uiState,
                    snackbarHostState = snackbarHostState,
                    onSelectPhase = viewModel::selectPhase,
                    onToggleSequence = viewModel::toggleSequence,
                    onToggleClockOverlay = viewModel::toggleClockOverlay,
                    onOpenSettings = { viewModel.setSettingsSheetOpen(true) },
                    onCloseSettings = { viewModel.setSettingsSheetOpen(false) },
                    onSetLiveWallpaper = {
                        if (!launchLiveWallpaperPicker()) {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(unavailableMsg)
                            }
                        }
                    },
                    onSelectPalette = viewModel::setPalette,
                    onToggleMotion = viewModel::setMotionFollow,
                    onToggleTouch = viewModel::setTouchFollow,
                    onToggleShootingStars = viewModel::setShootingStars,
                    onSensitivityChange = viewModel::setSensitivity,
                    onSunScaleChange = viewModel::setSunScale,
                    onAnimSpeedChange = viewModel::setAnimSpeed,
                    onResetDefaults = viewModel::resetDefaults,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshActiveStatus()
    }

    private fun launchLiveWallpaperPicker(): Boolean {
        val component = ComponentName(this, SunWallpaperService::class.java)
        val directIntent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
        }
        return try {
            startActivity(directIntent)
            true
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        } catch (_: SecurityException) {
            false
        }
    }
}
