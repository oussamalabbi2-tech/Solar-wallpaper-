package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.ActiveEmerald
import com.example.ui.theme.DeepSpaceObsidian
import com.example.ui.theme.GlassBackground
import com.example.ui.theme.GlassBackgroundStrong
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.SolarCoreLight
import com.example.ui.theme.SolarGold
import com.example.wallpaper.SolarPalette
import com.example.wallpaper.WallpaperPhase
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SolarStudioScreen(
    state: SolarStudioUiState,
    snackbarHostState: SnackbarHostState,
    onSelectPhase: (WallpaperPhase) -> Unit,
    onToggleSequence: () -> Unit,
    onToggleClockOverlay: () -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onSetLiveWallpaper: () -> Unit,
    onSelectPalette: (SolarPalette) -> Unit,
    onToggleMotion: (Boolean) -> Unit,
    onToggleTouch: (Boolean) -> Unit,
    onToggleShootingStars: (Boolean) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onSunScaleChange: (Float) -> Unit,
    onAnimSpeedChange: (Float) -> Unit,
    onResetDefaults: () -> Unit,
) {
    // Live clock string refreshed periodically for authentic AOD / Lock Screen preview
    var clockText by remember { mutableStateOf(formatTime()) }
    var dateText by remember { mutableStateOf(formatArabicDate()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatTime()
            dateText = formatArabicDate()
            delay(15_000L)
        }
    }

    Scaffold(
        containerColor = DeepSpaceObsidian,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            // 1. Full-bleed live animated Super Wallpaper canvas
            SolarLiveCanvas(
                phase = state.currentPhase,
                phaseTriggerCount = state.phaseTriggerCount,
                settings = state.settings,
                modifier = Modifier.fillMaxSize(),
            )

            // 2. Subtle top gradient scrim for clean readable top controls
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x8803040A),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )

            // 3. Subtle bottom gradient scrim for clean floating glass deck
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xB805040B),
                            ),
                        ),
                    ),
            )

            // 4. Optional AOD / Lock Screen clock preview overlay
            AnimatedVisibility(
                visible = state.showClockOverlay && state.currentPhase != WallpaperPhase.HOME_SCREEN,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 112.dp),
            ) {
                ClockPreviewOverlay(
                    phase = state.currentPhase,
                    clockText = clockText,
                    dateText = dateText,
                )
            }

            // 5. Floating minimal top bar + Live ScreenStateDetector status pill
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GlassBackground,
                        border = BorderStroke(1.dp, GlassBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = stringResource(R.string.cd_sun_icon),
                                tint = Color(state.settings.palette.previewSwatch),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (state.isWallpaperActive) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(ActiveEmerald),
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = if (state.showClockOverlay) {
                                Color(state.settings.palette.previewSwatch).copy(alpha = 0.24f)
                            } else {
                                GlassBackground
                            },
                            border = BorderStroke(
                                1.dp,
                                if (state.showClockOverlay) {
                                    Color(state.settings.palette.previewSwatch).copy(alpha = 0.65f)
                                } else {
                                    GlassBorder
                                },
                            ),
                        ) {
                            IconButton(
                                onClick = onToggleClockOverlay,
                                modifier = Modifier.testTag("toggle_clock_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = stringResource(R.string.action_toggle_clock),
                                    tint = if (state.showClockOverlay) SolarCoreLight else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = GlassBackground,
                            border = BorderStroke(1.dp, GlassBorder),
                        ) {
                            IconButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.testTag("open_settings_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.action_settings),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Real-time ScreenStateDetector status pill
                val detectedPhase = state.detectedState?.phase ?: state.currentPhase
                val detectorBadgeRes = when (detectedPhase) {
                    WallpaperPhase.AOD -> R.string.detector_badge_aod
                    WallpaperPhase.LOCK_SCREEN -> R.string.detector_badge_lock
                    WallpaperPhase.HOME_SCREEN -> R.string.detector_badge_home
                }
                val detectorDotColor = when (detectedPhase) {
                    WallpaperPhase.AOD -> SolarCoreLight.copy(alpha = 0.72f)
                    WallpaperPhase.LOCK_SCREEN -> Color(state.settings.palette.previewSwatch)
                    WallpaperPhase.HOME_SCREEN -> ActiveEmerald
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = GlassBackground,
                    border = BorderStroke(1.dp, GlassBorder),
                    modifier = Modifier.testTag("detector_status_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(detectorDotColor),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(detectorBadgeRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                        )
                    }
                }
            }

            // 6. Bottom floating control deck
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Contextual detector message (explicitly notifies user in Lock Screen / AOD / Home)
                val hintText = when {
                    state.currentPhase == WallpaperPhase.LOCK_SCREEN ->
                        stringResource(R.string.detector_msg_lock_required)
                    state.currentPhase == WallpaperPhase.AOD ->
                        stringResource(R.string.detector_msg_aod)
                    state.isSequencePlaying && state.currentPhase == WallpaperPhase.HOME_SCREEN ->
                        stringResource(R.string.detector_msg_home)
                    else -> stringResource(R.string.hint_drag_or_tilt)
                }
                AnimatedContent(
                    targetState = hintText,
                    transitionSpec = {
                        (fadeIn() + slideInVertically { it / 2 }) togetherWith
                            (fadeOut() + slideOutVertically { -it / 2 })
                    },
                    label = "hint_transition",
                ) { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }

                // Lock screen subtle chevron cue when previewing lock screen
                AnimatedVisibility(
                    visible = state.currentPhase == WallpaperPhase.LOCK_SCREEN && state.showClockOverlay,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Row(
                        modifier = Modifier.padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = null,
                            tint = SolarCoreLight.copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.hint_unlock_swipe),
                            style = MaterialTheme.typography.labelMedium,
                            color = SolarCoreLight.copy(alpha = 0.72f),
                        )
                    }
                }

                // Phase Switcher Capsule + Sequence Play button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PhaseSegmentedPill(
                        selectedPhase = state.currentPhase,
                        accentColor = Color(state.settings.palette.previewSwatch),
                        onSelectPhase = onSelectPhase,
                        modifier = Modifier.weight(1f),
                    )

                    Surface(
                        shape = CircleShape,
                        color = if (state.isSequencePlaying) {
                            Color(state.settings.palette.previewSwatch)
                        } else {
                            GlassBackgroundStrong
                        },
                        border = BorderStroke(
                            1.dp,
                            if (state.isSequencePlaying) {
                                Color(state.settings.palette.previewSwatch)
                            } else {
                                GlassBorder
                            },
                        ),
                    ) {
                        IconButton(
                            onClick = onToggleSequence,
                            modifier = Modifier
                                .size(56.dp)
                                .testTag("play_sequence_button"),
                        ) {
                            Icon(
                                imageVector = if (state.isSequencePlaying) {
                                    Icons.Rounded.Stop
                                } else {
                                    Icons.Rounded.PlayArrow
                                },
                                contentDescription = if (state.isSequencePlaying) {
                                    stringResource(R.string.action_stop_sequence)
                                } else {
                                    stringResource(R.string.action_play_sequence)
                                },
                                tint = if (state.isSequencePlaying) {
                                    DeepSpaceObsidian
                                } else {
                                    SolarCoreLight
                                },
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Primary CTA: Set as Live Wallpaper
                Button(
                    onClick = onSetLiveWallpaper,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("set_wallpaper_button"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isWallpaperActive) {
                            GlassBackgroundStrong
                        } else {
                            Color(state.settings.palette.previewSwatch)
                        },
                        contentColor = if (state.isWallpaperActive) {
                            ActiveEmerald
                        } else {
                            DeepSpaceObsidian
                        },
                    ),
                    border = if (state.isWallpaperActive) {
                        BorderStroke(1.dp, ActiveEmerald.copy(alpha = 0.55f))
                    } else {
                        null
                    },
                ) {
                    Icon(
                        imageVector = if (state.isWallpaperActive) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.Wallpaper
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (state.isWallpaperActive) {
                            stringResource(R.string.action_wallpaper_active)
                        } else {
                            stringResource(R.string.action_set_wallpaper)
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }

    if (state.isSettingsSheetOpen) {
        SettingsBottomSheet(
            settings = state.settings,
            onDismiss = onCloseSettings,
            onSelectPalette = onSelectPalette,
            onToggleMotion = onToggleMotion,
            onToggleTouch = onToggleTouch,
            onToggleShootingStars = onToggleShootingStars,
            onSensitivityChange = onSensitivityChange,
            onSunScaleChange = onSunScaleChange,
            onAnimSpeedChange = onAnimSpeedChange,
            onResetDefaults = onResetDefaults,
        )
    }
}

@Composable
private fun ClockPreviewOverlay(
    phase: WallpaperPhase,
    clockText: String,
    dateText: String,
) {
    val isAod = phase == WallpaperPhase.AOD
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = dateText,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White.copy(alpha = if (isAod) 0.52f else 0.85f),
            textAlign = TextAlign.Center,
        )
        Text(
            text = clockText,
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = if (isAod) 52.sp else 74.sp,
                fontWeight = if (isAod) FontWeight.Thin else FontWeight.Light,
                letterSpacing = if (isAod) 2.sp else 0.sp,
            ),
            color = if (isAod) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.96f),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PhaseSegmentedPill(
    selectedPhase: WallpaperPhase,
    accentColor: Color,
    onSelectPhase: (WallpaperPhase) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        WallpaperPhase.AOD to R.string.phase_aod,
        WallpaperPhase.LOCK_SCREEN to R.string.phase_lock,
        WallpaperPhase.HOME_SCREEN to R.string.phase_home,
    )

    Surface(
        modifier = modifier.height(56.dp),
        shape = RoundedCornerShape(999.dp),
        color = GlassBackgroundStrong,
        border = BorderStroke(1.dp, GlassBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (phase, labelRes) ->
                val selected = selectedPhase == phase
                val bgColor by animateColorAsState(
                    targetValue = if (selected) accentColor.copy(alpha = 0.24f) else Color.Transparent,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "phase_bg",
                )
                val borderColor by animateColorAsState(
                    targetValue = if (selected) accentColor.copy(alpha = 0.65f) else Color.Transparent,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "phase_border",
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) SolarGold else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "phase_text",
                )

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onSelectPhase(phase) }
                        .testTag("phase_tab_${phase.name.lowercase(Locale.ROOT)}"),
                    shape = RoundedCornerShape(999.dp),
                    color = bgColor,
                    border = BorderStroke(1.dp, borderColor),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) SolarCoreLight else textColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun formatTime(): String =
    SimpleDateFormat("HH:mm", Locale.US).format(Date())

private fun formatArabicDate(): String =
    SimpleDateFormat("EEEE، d MMMM", Locale.forLanguageTag("ar")).format(Date())
