package com.example.wallpaper

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WallpaperPhase {
    AOD,
    LOCK_SCREEN,
    HOME_SCREEN,
}

enum class SolarPalette(
    val id: String,
    val spaceTop: Int,
    val spaceMid: Int,
    val nebulaA: Int,
    val nebulaB: Int,
    val sunCoreHot: Int,
    val sunCoreMid: Int,
    val sunRim: Int,
    val coronaOuter: Int,
    val duskTop: Int,
    val duskMid: Int,
    val duskBottom: Int,
    val ridgeFar: Int,
    val ridgeNear: Int,
    val cloudLit: Int,
    val cloudShadow: Int,
    val previewSwatch: Long,
) {
    GOLDEN_DUSK(
        id = "golden_dusk",
        spaceTop = 0xFF03040A.toInt(),
        spaceMid = 0xFF0C122B.toInt(),
        nebulaA = 0xFF2B225E.toInt(),
        nebulaB = 0xFF6B2D3E.toInt(),
        sunCoreHot = 0xFFFFFCE6.toInt(),
        sunCoreMid = 0xFFFFC14D.toInt(),
        sunRim = 0xFFFF6E24.toInt(),
        coronaOuter = 0xFFFF7A2E.toInt(),
        duskTop = 0xFFFF8C3A.toInt(),
        duskMid = 0xFF7B2B4B.toInt(),
        duskBottom = 0xFF0D0916.toInt(),
        ridgeFar = 0xFF2E1730.toInt(),
        ridgeNear = 0xFF140A1A.toInt(),
        cloudLit = 0xFFFFB76B.toInt(),
        cloudShadow = 0xFF3E1C3D.toInt(),
        previewSwatch = 0xFFFFB74D,
    ),
    SOLAR_ROSE(
        id = "solar_rose",
        spaceTop = 0xFF05040E.toInt(),
        spaceMid = 0xFF171033.toInt(),
        nebulaA = 0xFF472169.toInt(),
        nebulaB = 0xFF8C2E5D.toInt(),
        sunCoreHot = 0xFFFFF4EE.toInt(),
        sunCoreMid = 0xFFFF9A76.toInt(),
        sunRim = 0xFFFF4B6E.toInt(),
        coronaOuter = 0xFFFF5F7E.toInt(),
        duskTop = 0xFFFF7A85.toInt(),
        duskMid = 0xFF5D245A.toInt(),
        duskBottom = 0xFF0F081B.toInt(),
        ridgeFar = 0xFF2A1436.toInt(),
        ridgeNear = 0xFF13091D.toInt(),
        cloudLit = 0xFFFFA3A6.toInt(),
        cloudShadow = 0xFF3B1A45.toInt(),
        previewSwatch = 0xFFFF7A85,
    ),
    AMBER_ECLIPSE(
        id = "amber_eclipse",
        spaceTop = 0xFF020205.toInt(),
        spaceMid = 0xFF110D14.toInt(),
        nebulaA = 0xFF422214.toInt(),
        nebulaB = 0xFF6B2814.toInt(),
        sunCoreHot = 0xFFFFF9DA.toInt(),
        sunCoreMid = 0xFFFFAE2B.toInt(),
        sunRim = 0xFFD9440D.toInt(),
        coronaOuter = 0xFFE85A14.toInt(),
        duskTop = 0xFFE66B1F.toInt(),
        duskMid = 0xFF591F14.toInt(),
        duskBottom = 0xFF0A0607.toInt(),
        ridgeFar = 0xFF24110C.toInt(),
        ridgeNear = 0xFF100706.toInt(),
        cloudLit = 0xFFFF9F4D.toInt(),
        cloudShadow = 0xFF33150E.toInt(),
        previewSwatch = 0xFFFF8A2B,
    );

    companion object {
        fun fromId(id: String?): SolarPalette =
            entries.firstOrNull { it.id == id } ?: GOLDEN_DUSK
    }
}

data class WallpaperSettings(
    val palette: SolarPalette = SolarPalette.GOLDEN_DUSK,
    val motionFollowEnabled: Boolean = true,
    val touchFollowEnabled: Boolean = true,
    val shootingStarsEnabled: Boolean = true,
    val sensitivity: Float = 0.72f,
    val sunScale: Float = 1.0f,
    val animSpeed: Float = 1.0f,
)

class WallpaperPreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<WallpaperSettings> = _settings.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _settings.value = readSettings()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun readSettings(): WallpaperSettings = WallpaperSettings(
        palette = SolarPalette.fromId(prefs.getString(KEY_PALETTE, SolarPalette.GOLDEN_DUSK.id)),
        motionFollowEnabled = prefs.getBoolean(KEY_MOTION_FOLLOW, true),
        touchFollowEnabled = prefs.getBoolean(KEY_TOUCH_FOLLOW, true),
        shootingStarsEnabled = prefs.getBoolean(KEY_SHOOTING_STARS, true),
        sensitivity = prefs.getFloat(KEY_SENSITIVITY, 0.72f).coerceIn(0.25f, 1.0f),
        sunScale = prefs.getFloat(KEY_SUN_SCALE, 1.0f).coerceIn(0.75f, 1.28f),
        animSpeed = prefs.getFloat(KEY_ANIM_SPEED, 1.0f).coerceIn(0.45f, 1.7f),
    )

    fun update(transform: (WallpaperSettings) -> WallpaperSettings) {
        val next = transform(_settings.value)
        save(next)
        _settings.value = next
    }

    fun save(value: WallpaperSettings) {
        prefs.edit()
            .putString(KEY_PALETTE, value.palette.id)
            .putBoolean(KEY_MOTION_FOLLOW, value.motionFollowEnabled)
            .putBoolean(KEY_TOUCH_FOLLOW, value.touchFollowEnabled)
            .putBoolean(KEY_SHOOTING_STARS, value.shootingStarsEnabled)
            .putFloat(KEY_SENSITIVITY, value.sensitivity.coerceIn(0.25f, 1.0f))
            .putFloat(KEY_SUN_SCALE, value.sunScale.coerceIn(0.75f, 1.28f))
            .putFloat(KEY_ANIM_SPEED, value.animSpeed.coerceIn(0.45f, 1.7f))
            .apply()
    }

    fun resetDefaults() {
        val defaults = WallpaperSettings()
        save(defaults)
        _settings.value = defaults
    }

    fun registerExternalListener(
        onChanged: (WallpaperSettings) -> Unit,
    ): SharedPreferences.OnSharedPreferenceChangeListener {
        val externalListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            onChanged(readSettings())
        }
        prefs.registerOnSharedPreferenceChangeListener(externalListener)
        return externalListener
    }

    fun unregisterExternalListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun dispose() {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun saveLastDetectedPhase(phase: WallpaperPhase) {
        prefs.edit()
            .putString(KEY_LAST_DETECTED_PHASE, phase.name)
            .apply()
    }

    fun readLastDetectedPhase(): WallpaperPhase? {
        val raw = prefs.getString(KEY_LAST_DETECTED_PHASE, null) ?: return null
        return WallpaperPhase.entries.firstOrNull { it.name == raw }
    }

    companion object {
        private const val PREFS_NAME = "solaris_wallpaper_prefs"
        private const val KEY_PALETTE = "palette"
        private const val KEY_MOTION_FOLLOW = "motion_follow"
        private const val KEY_TOUCH_FOLLOW = "touch_follow"
        private const val KEY_SHOOTING_STARS = "shooting_stars"
        private const val KEY_SENSITIVITY = "sensitivity"
        private const val KEY_SUN_SCALE = "sun_scale"
        private const val KEY_ANIM_SPEED = "anim_speed"
        private const val KEY_LAST_DETECTED_PHASE = "last_detected_phase"
    }
}
