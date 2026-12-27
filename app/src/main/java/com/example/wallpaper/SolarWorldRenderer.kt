package com.example.wallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure-space procedural Super Live Wallpaper renderer shared between SunWallpaperService
 * and the in-app Compose live preview.
 *
 * Zero Earth elements — 100% deep outer space & colossal animated Sun.
 *
 * Choreography:
 * - AOD: Small calm sun floating in the center of pitch-dark OLED space.
 * - LOCK_SCREEN: Medium radiant sun framed on the RIGHT side of deep space.
 * - HOME_SCREEN: Two-stage Super Wallpaper transition:
 *     1) Shrinks down small and glides from the right into the CENTER of space.
 *     2) Expands massively downward until the lower half of the screen is the blazing Sun
 *        and the upper half is pure star-filled outer space.
 */
class SolarWorldRenderer {

    private data class Star(
        val xNorm: Float,
        val yNorm: Float,
        val sizeNorm: Float,
        val depth: Float,
        val twinkleSpeed: Float,
        val twinkleOffset: Float,
        val tint: Int,
        val hasFlare: Boolean,
    )

    private data class SolarSpark(
        val angleOffset: Float,
        val speed: Float,
        val sizeNorm: Float,
        val phase: Float,
    )

    private data class PlasmaPatch(
        val angleNorm: Float,
        val radialNorm: Float,
        val sizeNorm: Float,
        val driftSpeed: Float,
        val phase: Float,
        val isHot: Boolean,
    )

    private data class ProminenceArc(
        val angleOffset: Float,
        val spanRad: Float,
        val heightFactor: Float,
        val phase: Float,
        val speed: Float,
    )

    private data class ShootingStar(
        var active: Boolean = false,
        var startX: Float = 0f,
        var startY: Float = 0f,
        var dirX: Float = 0f,
        var dirY: Float = 0f,
        var progress: Float = 0f,
        var duration: Float = 1f,
        var lengthNorm: Float = 0.22f,
    )

    private data class TouchRipple(
        var active: Boolean = false,
        var x: Float = 0f,
        var y: Float = 0f,
        var age: Float = 0f,
        var duration: Float = 1.1f,
    )

    // Pre-allocated paints & paths for GC-free 60fps drawing
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val fxPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val sunClipPath = Path()
    private val rayPath = Path()
    private val arcPath = Path()

    private var cachedWidth = 0
    private var cachedHeight = 0
    private var cachedPalette: SolarPalette? = null
    private var spaceBgShader: LinearGradient? = null

    private val rng = Random(91337)

    // Deep outer space starfield across the entire canvas (covered by giant sun on Home)
    private val stars: List<Star> = List(220) { i ->
        val depth = when {
            i < 130 -> 0.18f + rng.nextFloat() * 0.24f
            i < 195 -> 0.46f + rng.nextFloat() * 0.26f
            else -> 0.78f + rng.nextFloat() * 0.22f
        }
        val tintChoice = rng.nextFloat()
        val tint = when {
            tintChoice < 0.24f -> 0xFFC5DCFF.toInt()
            tintChoice < 0.42f -> 0xFFFFE6C2.toInt()
            else -> 0xFFFFFFFF.toInt()
        }
        Star(
            xNorm = rng.nextFloat() * 1.28f - 0.14f,
            yNorm = rng.nextFloat() * 1.24f - 0.12f,
            sizeNorm = 0.0011f + depth * 0.0028f + (if (i > 206) 0.0022f else 0f),
            depth = depth,
            twinkleSpeed = 0.7f + rng.nextFloat() * 2.3f,
            twinkleOffset = rng.nextFloat() * (2f * PI.toFloat()),
            tint = tint,
            hasFlare = i >= 206,
        )
    }

    // Animated solar convection plasma pockets inside the disc
    private val plasmaPatches: List<PlasmaPatch> = List(22) { i ->
        PlasmaPatch(
            angleNorm = rng.nextFloat(),
            radialNorm = 0.12f + rng.nextFloat() * 0.80f,
            sizeNorm = 0.14f + rng.nextFloat() * 0.22f,
            driftSpeed = (if (i % 2 == 0) 1f else -1f) * (0.015f + rng.nextFloat() * 0.032f),
            phase = rng.nextFloat() * 20f,
            isHot = i % 2 == 0,
        )
    }

    // Subtle looping solar prominences rising off the blazing surface into vacuum
    private val prominences: List<ProminenceArc> = List(7) { i ->
        ProminenceArc(
            angleOffset = -0.34f + i * 0.11f + (rng.nextFloat() - 0.5f) * 0.04f,
            spanRad = 0.06f + rng.nextFloat() * 0.055f,
            heightFactor = 0.045f + rng.nextFloat() * 0.065f,
            phase = rng.nextFloat() * (2f * PI.toFloat()),
            speed = 0.5f + rng.nextFloat() * 0.7f,
        )
    }

    // Solar wind embers escaping upward from the Sun into outer space
    private val sparks: List<SolarSpark> = List(38) {
        SolarSpark(
            angleOffset = (rng.nextFloat() - 0.5f) * 1.1f,
            speed = 0.045f + rng.nextFloat() * 0.085f,
            sizeNorm = 0.0014f + rng.nextFloat() * 0.0032f,
            phase = rng.nextFloat() * 10f,
        )
    }

    private val shootingStar = ShootingStar()
    private var nextShootingStarCooldown = 2.4f

    private val ripples = Array(3) { TouchRipple() }
    private var rippleCursor = 0

    // Time & phase state
    private var elapsedTime = 0f
    private var currentPhase: WallpaperPhase = WallpaperPhase.HOME_SCREEN

    // Smooth interpolated sun geometry (normalized against canvas & giant radius)
    private var curCxNorm = 0.50f
    private var curCyPxFactor = 0f // computed relative to active state
    private var curRadiusRatio = 1f // 1f = full giant Home radius
    private var transitionActive = false
    private var transitionFromPhase = WallpaperPhase.AOD
    private var transitionProgress = 1f
    private var transitionDuration = 1.65f

    private var startCxNorm = 0.50f
    private var startCyOffset = 0.50f
    private var startRadius = 0.10f

    // Captured exact geometry from last frame so mid-transition retargeting is buttery smooth
    private var lastDrawnCxNorm = 0.50f
    private var lastDrawnCyNorm = 1.0f
    private var lastDrawnRadiusOverMinDim = 0.11f

    // Ambient space & corona intensity interpolation
    private var spaceGlowAnim = 1f
    private var aodRingAlpha = 0f

    // Shockwave ring spawned during the shrink->expand Home moment
    private var shockwaveActive = false
    private var shockwaveProgress = 1f

    // Spring-damped follow coordinates in [-1, 1]
    private var followX = 0f
    private var followY = 0f
    private var followVelX = 0f
    private var followVelY = 0f

    // Touch override target
    private var touchTargetX = 0f
    private var touchTargetY = 0f
    private var touchActive = false

    // Home screen horizontal page scroll offset [-1, 1]
    private var scrollOffsetX = 0f

    fun setPhase(phase: WallpaperPhase, immediate: Boolean = false) {
        if (immediate) {
            currentPhase = phase
            transitionActive = false
            transitionProgress = 1f
            shockwaveActive = false
            shockwaveProgress = 1f
            spaceGlowAnim = when (phase) {
                WallpaperPhase.AOD -> 0.22f
                WallpaperPhase.LOCK_SCREEN -> 0.85f
                WallpaperPhase.HOME_SCREEN -> 1.0f
            }
            aodRingAlpha = if (phase == WallpaperPhase.AOD) 1f else 0f
            return
        }

        // Capture exact visual position on screen right now so transitions never jump
        startCxNorm = lastDrawnCxNorm
        startCyOffset = lastDrawnCyNorm
        startRadius = lastDrawnRadiusOverMinDim

        transitionFromPhase = currentPhase
        currentPhase = phase
        transitionActive = true
        transitionProgress = 0f

        transitionDuration = when (phase) {
            WallpaperPhase.HOME_SCREEN -> 1.85f // shrink -> move center -> expand to fill lower half
            WallpaperPhase.LOCK_SCREEN -> 0.85f
            WallpaperPhase.AOD -> 0.90f
        }

        if (phase == WallpaperPhase.HOME_SCREEN) {
            shockwaveActive = true
            shockwaveProgress = 0f
        } else {
            shockwaveActive = false
        }
    }

    fun getPhase(): WallpaperPhase = currentPhase

    fun setScrollOffset(normalizedX: Float) {
        scrollOffsetX = normalizedX.coerceIn(-1f, 1f)
    }

    fun onTouchStartOrMove(normX: Float, normY: Float, spawnRipple: Boolean) {
        touchTargetX = ((normX - 0.5f) * 2f).coerceIn(-1f, 1f)
        touchTargetY = ((normY - 0.5f) * 2f).coerceIn(-1f, 1f)
        touchActive = true
        if (spawnRipple && cachedWidth > 0 && cachedHeight > 0) {
            addRipple(normX * cachedWidth, normY * cachedHeight)
        }
    }

    fun onTouchUp() {
        touchActive = false
    }

    private fun addRipple(x: Float, y: Float) {
        val ripple = ripples[rippleCursor % ripples.size]
        rippleCursor++
        ripple.active = true
        ripple.x = x
        ripple.y = y
        ripple.age = 0f
        ripple.duration = 1.1f
    }

    fun updateAndDraw(
        canvas: Canvas,
        width: Int,
        height: Int,
        dtSeconds: Float,
        settings: WallpaperSettings,
        motionX: Float,
        motionY: Float,
    ) {
        if (width <= 0 || height <= 0) return
        val dt = dtSeconds.coerceIn(0.001f, 0.05f)
        val scaledDt = dt * settings.animSpeed
        elapsedTime += scaledDt

        ensureCachedShaders(width, height, settings.palette)
        stepAnimation(dt, scaledDt, settings, motionX, motionY)

        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = min(w, h)
        val palette = settings.palette

        // Compute exact target geometries for the 3 states (normalized)
        val giantRadiusPx = max(w * 1.18f, h * 0.70f) * (0.94f + (settings.sunScale - 1f) * 0.16f)
        val giantRadiusNorm = giantRadiusPx / minDim
        // Top crest of the giant sun sits precisely at 50% of screen height (lower half = sun, upper half = space)
        val giantCenterYNorm = 0.50f + (giantRadiusPx / h)

        val aodRadiusNorm = 0.105f * settings.sunScale
        val lockRadiusNorm = 0.34f * settings.sunScale

        val (rawCxNorm, rawCyNorm, rawRadiusNorm, flareBoost) = computeSunPose(
            aodRadiusNorm = aodRadiusNorm,
            lockRadiusNorm = lockRadiusNorm,
            giantRadiusNorm = giantRadiusNorm,
            giantCenterYNorm = giantCenterYNorm,
        )

        // Subtle ambient breathing
        val breathAmp = if (currentPhase == WallpaperPhase.HOME_SCREEN && !transitionActive) 0.008f else 0.022f
        val breath = sin(elapsedTime * 1.1f) * breathAmp

        lastDrawnCxNorm = rawCxNorm
        lastDrawnCyNorm = rawCyNorm
        lastDrawnRadiusOverMinDim = rawRadiusNorm

        val sunRadius = (rawRadiusNorm * minDim * (1f + breath)).coerceAtLeast(minDim * 0.04f)

        // Tracking response ("الشمس تتبعك"): larger offset for small/medium floating sun,
        // subtle orbital perspective shift when filling the bottom half on Home Screen
        val followAmpX = when {
            rawRadiusNorm > 0.65f -> w * 0.11f
            currentPhase == WallpaperPhase.AOD -> w * 0.07f
            currentPhase == WallpaperPhase.LOCK_SCREEN -> w * 0.045f
            else -> w * 0.14f
        } * settings.sensitivity
        val followAmpY = when {
            rawRadiusNorm > 0.65f -> h * 0.038f
            currentPhase == WallpaperPhase.AOD -> h * 0.045f
            else -> h * 0.085f
        } * settings.sensitivity

        val shiftX = followX * followAmpX
        val shiftY = followY * followAmpY

        val sunCenterX = rawCxNorm * w + shiftX
        val sunCenterY = rawCyNorm * h + shiftY

        // 1. Pure deep outer space backdrop (zero Earth / horizon gradients)
        drawPureSpaceBackdrop(canvas, w, h, palette, shiftX, shiftY)

        // 2. Multi-depth twinkling stars & shooting stars across space
        drawStars(canvas, w, h, shiftX, shiftY)
        if (settings.shootingStarsEnabled && spaceGlowAnim > 0.25f) {
            drawShootingStar(canvas, w, h)
        }

        // 3. Soft radial solar corona & volumetric rays glowing into outer space
        drawCoronaAndRays(canvas, sunCenterX, sunCenterY, sunRadius, palette, flareBoost)

        // 4. Delicate looping solar prominences emerging into vacuum from the giant solar limb
        if (rawRadiusNorm > 0.28f) {
            val promAlpha = ((rawRadiusNorm - 0.28f) / 0.55f).coerceIn(0f, 1f)
            drawSolarProminences(canvas, sunCenterX, sunCenterY, sunRadius, palette, promAlpha)
        }

        // 5. Expanding stardust shockwave halo during Home Screen transition
        if (shockwaveActive) {
            drawShockwave(canvas, sunCenterX, sunCenterY, sunRadius, palette)
        }

        // 6. Calm dotted orbital ring when in Always-On Display
        if (aodRingAlpha > 0.02f) {
            drawAodOrbitRing(canvas, sunCenterX, sunCenterY, sunRadius, palette)
        }

        // 7. Blazing 3D animated Sun sphere (small in AOD, medium on right in Lock, giant lower-half on Home)
        drawSunSphere(canvas, sunCenterX, sunCenterY, sunRadius, palette, flareBoost)

        // 8. Escaping coronal sparks drifting upward from the Sun into the cosmos
        if (spaceGlowAnim > 0.35f) {
            drawSolarSparks(canvas, w, h, sunCenterX, sunCenterY, sunRadius, palette)
        }

        // 9. Subtle optical lens flare echoes moving opposite the sun
        if (spaceGlowAnim > 0.55f && rawRadiusNorm < 0.72f) {
            drawLensFlares(canvas, w, h, minDim, sunCenterX, sunCenterY, palette, flareBoost)
        }

        // 10. Subtle golden touch ripples
        drawRipples(canvas, palette)
    }

    private data class SunPose(
        val cxNorm: Float,
        val cyNorm: Float,
        val radiusNorm: Float,
        val flareBoost: Float,
    )

    private fun computeSunPose(
        aodRadiusNorm: Float,
        lockRadiusNorm: Float,
        giantRadiusNorm: Float,
        giantCenterYNorm: Float,
    ): SunPose {
        val targetCx: Float
        val targetCy: Float
        val targetR: Float
        when (currentPhase) {
            WallpaperPhase.AOD -> {
                targetCx = 0.50f
                targetCy = 0.48f
                targetR = aodRadiusNorm
            }
            WallpaperPhase.LOCK_SCREEN -> {
                // Exact half-sun framed on the RIGHT edge: 50% visible inside screen, 50% off-screen right
                targetCx = 1.0f
                targetCy = 0.48f
                targetR = lockRadiusNorm
            }
            WallpaperPhase.HOME_SCREEN -> {
                // Giant blazing sun filling the entire bottom half of the screen
                targetCx = 0.50f
                targetCy = giantCenterYNorm
                targetR = giantRadiusNorm
            }
        }

        if (!transitionActive) {
            return SunPose(targetCx, targetCy, targetR, 0f)
        }

        val t = transitionProgress.coerceIn(0f, 1f)

        // Special requested choreography when entering HOME_SCREEN:
        // Stage 1 (0.00..0.40): Shrink to a small glowing orb & glide from RIGHT into CENTER!
        // Stage 2 (0.40..1.00): Expand massively downward until lower half is blazing Sun, upper half is space!
        if (currentPhase == WallpaperPhase.HOME_SCREEN) {
            val midCx = 0.50f
            val midCy = 0.47f
            val midR = aodRadiusNorm * 1.18f // visibly small centered orb before blooming!

            return if (t < 0.40f) {
                val u = t / 0.40f
                val ease = easeInOutCubic(u)
                val cx = lerp(startCxNorm, midCx, ease)
                val cy = lerp(startCyOffset, midCy, ease)
                val r = lerp(startRadius, midR, ease)
                val flare = 0.25f * sin(u * PI.toFloat())
                SunPose(cx, cy, r, flare)
            } else {
                val u = (t - 0.40f) / 0.60f
                val ease = easeOutBackSubtle(u)
                val cx = midCx
                // Move center downward cleanly while expanding radius so the top limb meets 50% height
                val r = lerp(midR, giantRadiusNorm, ease)
                val cy = lerp(midCy, giantCenterYNorm, easeInOutCubic(u))
                val flare = 0.55f * (1f - u)
                SunPose(cx, cy, r.coerceAtLeast(midR * 0.85f), flare)
            }
        }

        // Smooth transitions into AOD or LOCK_SCREEN
        val ease = easeInOutCubic(t)
        return SunPose(
            cxNorm = lerp(startCxNorm, targetCx, ease),
            cyNorm = lerp(startCyOffset, targetCy, ease),
            radiusNorm = lerp(startRadius, targetR, ease),
            flareBoost = 0.15f * sin(t * PI.toFloat()),
        )
    }

    private fun stepAnimation(
        dt: Float,
        scaledDt: Float,
        settings: WallpaperSettings,
        motionX: Float,
        motionY: Float,
    ) {
        val targetSpaceGlow = when (currentPhase) {
            WallpaperPhase.AOD -> 0.22f
            WallpaperPhase.LOCK_SCREEN -> 0.85f
            WallpaperPhase.HOME_SCREEN -> 1.0f
        }
        val glowRate = (1f - kotlin.math.exp(-dt * 3.4f)).coerceIn(0f, 1f)
        spaceGlowAnim += (targetSpaceGlow - spaceGlowAnim) * glowRate

        val targetRing = if (currentPhase == WallpaperPhase.AOD) 1f else 0f
        aodRingAlpha += (targetRing - aodRingAlpha) * glowRate

        if (transitionActive) {
            transitionProgress += dt / transitionDuration
            if (transitionProgress >= 1f) {
                transitionProgress = 1f
                transitionActive = false
            }
        }

        if (shockwaveActive) {
            // Delay shockwave pulse to fire right around the shrink-then-expand burst
            shockwaveProgress += dt / 1.55f
            if (shockwaveProgress >= 1f) {
                shockwaveProgress = 1f
                shockwaveActive = false
            }
        }

        // Spring-damped sun follow target
        if (!touchActive) {
            val decay = (1f - kotlin.math.exp(-dt * 1.45f)).coerceIn(0f, 1f)
            touchTargetX *= (1f - decay)
            touchTargetY *= (1f - decay)
        }

        val combinedTargetX = (
            (if (settings.motionFollowEnabled) motionX else 0f) +
                scrollOffsetX * 0.45f +
                (if (settings.touchFollowEnabled) touchTargetX * 0.90f else 0f)
            ).coerceIn(-1f, 1f)
        val combinedTargetY = (
            (if (settings.motionFollowEnabled) motionY else 0f) +
                (if (settings.touchFollowEnabled) touchTargetY * 0.72f else 0f)
            ).coerceIn(-1f, 1f)

        val stiffness = 36f
        val damping = 9.2f
        val ax = (combinedTargetX - followX) * stiffness - followVelX * damping
        val ay = (combinedTargetY - followY) * stiffness - followVelY * damping
        followVelX += ax * dt
        followVelY += ay * dt
        followX = (followX + followVelX * dt).coerceIn(-1.15f, 1.15f)
        followY = (followY + followVelY * dt).coerceIn(-1.15f, 1.15f)

        // Shooting star timer
        if (settings.shootingStarsEnabled && spaceGlowAnim > 0.25f) {
            if (shootingStar.active) {
                shootingStar.progress += scaledDt / shootingStar.duration
                if (shootingStar.progress >= 1f) {
                    shootingStar.active = false
                    nextShootingStarCooldown = 2.8f + rng.nextFloat() * 4.2f
                }
            } else {
                nextShootingStarCooldown -= scaledDt
                if (nextShootingStarCooldown <= 0f) {
                    spawnShootingStar()
                }
            }
        } else {
            shootingStar.active = false
        }

        for (r in ripples) {
            if (r.active) {
                r.age += dt
                if (r.age >= r.duration) r.active = false
            }
        }
    }

    private fun spawnShootingStar() {
        val fromLeft = rng.nextBoolean()
        shootingStar.active = true
        shootingStar.progress = 0f
        shootingStar.duration = 0.85f + rng.nextFloat() * 0.50f
        shootingStar.lengthNorm = 0.16f + rng.nextFloat() * 0.14f
        if (fromLeft) {
            shootingStar.startX = rng.nextFloat() * 0.35f
            shootingStar.startY = 0.05f + rng.nextFloat() * 0.28f
            shootingStar.dirX = 0.44f + rng.nextFloat() * 0.18f
            shootingStar.dirY = 0.12f + rng.nextFloat() * 0.10f
        } else {
            shootingStar.startX = 0.65f + rng.nextFloat() * 0.35f
            shootingStar.startY = 0.05f + rng.nextFloat() * 0.28f
            shootingStar.dirX = -(0.44f + rng.nextFloat() * 0.18f)
            shootingStar.dirY = 0.12f + rng.nextFloat() * 0.10f
        }
    }

    private fun ensureCachedShaders(width: Int, height: Int, palette: SolarPalette) {
        if (width == cachedWidth && height == cachedHeight && palette == cachedPalette) return
        cachedWidth = width
        cachedHeight = height
        cachedPalette = palette

        val h = height.toFloat()
        // Pure deep outer space vertical gradient (obsidian zenith -> cosmic indigo abyss)
        spaceBgShader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                0xFF010105.toInt(),
                palette.spaceTop,
                palette.spaceMid,
                0xFF020208.toInt(),
            ),
            floatArrayOf(0f, 0.38f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun drawPureSpaceBackdrop(
        canvas: Canvas,
        w: Float,
        h: Float,
        palette: SolarPalette,
        shiftX: Float,
        shiftY: Float,
    ) {
        canvas.drawColor(Color.rgb(1, 1, 4))

        val alpha = (spaceGlowAnim * 255f).toInt().coerceIn(0, 255)
        if (alpha <= 5) return

        bgPaint.shader = spaceBgShader
        bgPaint.alpha = alpha
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        // Subtle deep-space nebula dust clouds drifting behind the starfield
        val driftX = shiftX * 0.28f + sin(elapsedTime * 0.12f) * w * 0.03f
        val driftY = shiftY * 0.22f

        val nebAX = w * 0.24f + driftX
        val nebAY = h * 0.22f + driftY
        val nebAR = w * 0.75f
        fxPaint.shader = RadialGradient(
            nebAX, nebAY, nebAR,
            ColorUtils.setAlphaComponent(palette.nebulaA, (78 * spaceGlowAnim).toInt()),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(nebAX, nebAY, nebAR, fxPaint)

        val nebBX = w * 0.80f - driftX * 0.75f
        val nebBY = h * 0.30f + driftY * 0.65f
        val nebBR = w * 0.62f
        fxPaint.shader = RadialGradient(
            nebBX, nebBY, nebBR,
            ColorUtils.setAlphaComponent(palette.nebulaB, (58 * spaceGlowAnim).toInt()),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(nebBX, nebBY, nebBR, fxPaint)
        fxPaint.shader = null
    }

    private fun drawStars(
        canvas: Canvas,
        w: Float,
        h: Float,
        shiftX: Float,
        shiftY: Float,
    ) {
        val minDim = min(w, h)
        val aodDim = if (currentPhase == WallpaperPhase.AOD) 0.48f else 1f
        for (star in stars) {
            val sx = star.xNorm * w - shiftX * star.depth * 0.42f
            val sy = star.yNorm * h - shiftY * star.depth * 0.32f
            if (sx < -20f || sx > w + 20f || sy < -20f || sy > h + 20f) continue

            val twinkle = 0.42f + 0.58f * sin(elapsedTime * star.twinkleSpeed + star.twinkleOffset)
            val alpha = (twinkle * spaceGlowAnim.coerceAtLeast(0.32f) * aodDim * 255f)
                .toInt().coerceIn(0, 255)
            if (alpha < 10) continue

            val radius = star.sizeNorm * minDim
            fxPaint.color = ColorUtils.setAlphaComponent(star.tint, alpha)
            canvas.drawCircle(sx, sy, radius, fxPaint)

            if (star.hasFlare && alpha > 125) {
                val flareLen = radius * (3.6f + twinkle * 2.1f)
                strokePaint.strokeWidth = (radius * 0.46f).coerceAtLeast(1f)
                strokePaint.color = ColorUtils.setAlphaComponent(star.tint, (alpha * 0.55f).toInt())
                canvas.drawLine(sx - flareLen, sy, sx + flareLen, sy, strokePaint)
                canvas.drawLine(sx, sy - flareLen, sx, sy + flareLen, strokePaint)
            }
        }
    }

    private fun drawShootingStar(canvas: Canvas, w: Float, h: Float) {
        val s = shootingStar
        if (!s.active) return
        val p = s.progress.coerceIn(0f, 1f)
        val fade = when {
            p < 0.2f -> p / 0.2f
            p > 0.72f -> (1f - p) / 0.28f
            else -> 1f
        }
        val headX = (s.startX + s.dirX * p) * w
        val headY = (s.startY + s.dirY * p) * h
        val len = s.lengthNorm * min(w, h)
        val norm = sqrt(s.dirX * s.dirX + s.dirY * s.dirY).coerceAtLeast(0.001f)
        val tailX = headX - (s.dirX / norm) * len * (0.5f + p * 0.6f)
        val tailY = headY - (s.dirY / norm) * len * (0.5f + p * 0.6f)

        val alphaHead = (fade * 240 * spaceGlowAnim).toInt().coerceIn(0, 255)
        strokePaint.strokeWidth = (min(w, h) * 0.0042f).coerceAtLeast(2f)
        strokePaint.shader = LinearGradient(
            headX, headY, tailX, tailY,
            ColorUtils.setAlphaComponent(Color.WHITE, alphaHead),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )
        canvas.drawLine(headX, headY, tailX, tailY, strokePaint)
        strokePaint.shader = null

        fxPaint.color = ColorUtils.setAlphaComponent(0xFFFFF6D6.toInt(), alphaHead)
        canvas.drawCircle(headX, headY, min(w, h) * 0.0048f, fxPaint)
    }

    private fun drawCoronaAndRays(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        sunRadius: Float,
        palette: SolarPalette,
        flareBoost: Float,
    ) {
        val isGiant = sunRadius > min(cachedWidth, cachedHeight) * 0.55f
        val boost = (spaceGlowAnim * (if (isGiant) 1.0f else 0.92f)) + flareBoost * 0.7f

        // 1. Wide cosmic solar corona fading smoothly into vacuum
        val outerR = if (isGiant) {
            sunRadius * 1.44f
        } else {
            sunRadius * (3.6f + 0.30f * sin(elapsedTime * 0.85f))
        }
        val innerStop = if (isGiant) 0.64f else 0.18f
        val midStop = if (isGiant) 0.78f else 0.44f
        fxPaint.shader = RadialGradient(
            cx, cy, outerR,
            intArrayOf(
                ColorUtils.setAlphaComponent(palette.sunCoreHot, (175 * boost).toInt().coerceIn(0, 230)),
                ColorUtils.setAlphaComponent(palette.sunCoreMid, (125 * boost).toInt().coerceIn(0, 185)),
                ColorUtils.setAlphaComponent(palette.coronaOuter, (58 * boost).toInt().coerceIn(0, 110)),
                Color.TRANSPARENT,
            ),
            floatArrayOf(innerStop, midStop, (midStop + 0.12f).coerceAtMost(0.95f), 1.0f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, outerR, fxPaint)
        fxPaint.shader = null

        // 2. Soft rotating coronal rays for floating AOD / Lock sun (subtle glow rays when giant)
        if (spaceGlowAnim > 0.32f && !isGiant) {
            val rayCount = 12
            val baseAngle = elapsedTime * 0.07f
            val rayAlpha = (30f * spaceGlowAnim * (1f + flareBoost)).toInt().coerceIn(0, 75)
            for (i in 0 until rayCount) {
                val angle = baseAngle + i * (2f * PI.toFloat() / rayCount)
                val pulse = 0.78f + 0.22f * sin(elapsedTime * 0.9f + i * 1.3f)
                val len = sunRadius * (2.5f + (i % 3) * 0.55f) * pulse
                val spread = 0.085f + (i % 2) * 0.03f

                val x1 = cx + cos(angle - spread) * sunRadius * 0.85f
                val y1 = cy + sin(angle - spread) * sunRadius * 0.85f
                val x2 = cx + cos(angle + spread) * sunRadius * 0.85f
                val y2 = cy + sin(angle + spread) * sunRadius * 0.85f
                val tipX = cx + cos(angle) * len
                val tipY = cy + sin(angle) * len

                rayPath.reset()
                rayPath.moveTo(x1, y1)
                rayPath.lineTo(tipX, tipY)
                rayPath.lineTo(x2, y2)
                rayPath.close()

                fxPaint.shader = LinearGradient(
                    cx, cy, tipX, tipY,
                    ColorUtils.setAlphaComponent(palette.sunCoreHot, rayAlpha),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
                canvas.drawPath(rayPath, fxPaint)
            }
            fxPaint.shader = null
        }

        // 3. Intense blazing photosphere halo hugging the rim
        val innerR = if (isGiant) sunRadius * 1.11f else sunRadius * 1.48f
        val haloStart = if (isGiant) 0.88f else 0.60f
        fxPaint.shader = RadialGradient(
            cx, cy, innerR,
            intArrayOf(
                ColorUtils.setAlphaComponent(palette.sunCoreHot, (225 * boost).toInt().coerceIn(0, 250)),
                ColorUtils.setAlphaComponent(palette.sunCoreMid, (145 * boost).toInt().coerceIn(0, 200)),
                Color.TRANSPARENT,
            ),
            floatArrayOf(haloStart, (haloStart + 0.07f).coerceAtMost(0.96f), 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, innerR, fxPaint)
        fxPaint.shader = null
    }

    private fun drawSolarProminences(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        sunRadius: Float,
        palette: SolarPalette,
        alphaFactor: Float,
    ) {
        val topAngle = -PI.toFloat() / 2f
        for (p in prominences) {
            val pulse = 0.65f + 0.35f * sin(elapsedTime * p.speed + p.phase)
            val a1 = topAngle + p.angleOffset - p.spanRad * 0.5f
            val a2 = topAngle + p.angleOffset + p.spanRad * 0.5f
            val aMid = topAngle + p.angleOffset + sin(elapsedTime * 0.35f + p.phase) * 0.015f

            val x1 = cx + cos(a1) * sunRadius * 0.99f
            val y1 = cy + sin(a1) * sunRadius * 0.99f
            val x2 = cx + cos(a2) * sunRadius * 0.99f
            val y2 = cy + sin(a2) * sunRadius * 0.99f
            val ctrlR = sunRadius * (1f + p.heightFactor * pulse)
            val ctrlX = cx + cos(aMid) * ctrlR
            val ctrlY = cy + sin(aMid) * ctrlR

            arcPath.reset()
            arcPath.moveTo(x1, y1)
            arcPath.quadTo(ctrlX, ctrlY, x2, y2)

            val alpha = (alphaFactor * pulse * 105f).toInt().coerceIn(0, 140)
            strokePaint.strokeWidth = (sunRadius * 0.014f * pulse).coerceIn(3f, 22f)
            strokePaint.color = ColorUtils.setAlphaComponent(palette.sunRim, alpha)
            canvas.drawPath(arcPath, strokePaint)

            strokePaint.strokeWidth = (sunRadius * 0.005f * pulse).coerceIn(1.5f, 8f)
            strokePaint.color = ColorUtils.setAlphaComponent(palette.sunCoreHot, (alpha * 0.85f).toInt())
            canvas.drawPath(arcPath, strokePaint)
        }
    }

    private fun drawShockwave(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        sunRadius: Float,
        palette: SolarPalette,
    ) {
        val p = shockwaveProgress.coerceIn(0f, 1f)
        // Only peak as the sun transitions out from center into space
        if (p < 0.22f) return
        val u = ((p - 0.22f) / 0.78f).coerceIn(0f, 1f)
        val eased = 1f - (1f - u) * (1f - u) * (1f - u)
        val baseR = min(cachedWidth, cachedHeight) * 0.14f
        val ringR = baseR + eased * max(cachedWidth, cachedHeight) * 0.78f
        val alpha = ((1f - u) * (1f - u) * 145f).toInt().coerceIn(0, 165)
        if (alpha <= 2) return

        strokePaint.strokeWidth = (18f * (1f - u * 0.75f)).coerceAtLeast(2f)
        strokePaint.color = ColorUtils.setAlphaComponent(palette.sunCoreHot, alpha)
        canvas.drawCircle(cx, cy, ringR, strokePaint)
    }

    private fun drawAodOrbitRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        sunRadius: Float,
        palette: SolarPalette,
    ) {
        val orbitR = sunRadius * 1.62f
        val dotCount = 28
        val alpha = (aodRingAlpha * 115f).toInt().coerceIn(0, 150)
        val dotSpin = elapsedTime * 0.14f
        fxPaint.color = ColorUtils.setAlphaComponent(palette.sunCoreMid, alpha)
        for (i in 0 until dotCount) {
            val angle = dotSpin + i * (2f * PI.toFloat() / dotCount)
            val dx = cx + cos(angle) * orbitR
            val dy = cy + sin(angle) * orbitR
            canvas.drawCircle(dx, dy, 1.9f, fxPaint)
        }

        // Tiny glowing orbiting bead on the AOD ring
        val dotAngle = elapsedTime * 0.55f
        val dotX = cx + cos(dotAngle) * orbitR
        val dotY = cy + sin(dotAngle) * orbitR
        fxPaint.color = ColorUtils.setAlphaComponent(palette.sunCoreHot, (aodRingAlpha * 205f).toInt())
        canvas.drawCircle(dotX, dotY, 4.4f, fxPaint)
    }

    private fun drawSunSphere(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        sunRadius: Float,
        palette: SolarPalette,
        flareBoost: Float,
    ) {
        val isGiant = sunRadius > min(cachedWidth, cachedHeight) * 0.55f

        // Base radiant gradient inside the solar sphere
        if (isGiant) {
            // Super-detailed limb-to-core glow looking directly onto the blazing solar horizon
            fxPaint.shader = RadialGradient(
                cx - followX * sunRadius * 0.08f,
                cy - sunRadius * 0.34f - followY * sunRadius * 0.06f,
                sunRadius * 1.05f,
                intArrayOf(
                    palette.sunRim,
                    palette.sunCoreMid,
                    palette.sunCoreHot,
                    Color.WHITE,
                ),
                floatArrayOf(0.0f, 0.58f, 0.88f, 1.0f),
                Shader.TileMode.CLAMP,
            )
        } else {
            val hotspotX = cx - followX * sunRadius * 0.22f
            val hotspotY = cy - sunRadius * 0.24f - followY * sunRadius * 0.16f
            fxPaint.shader = RadialGradient(
                hotspotX, hotspotY, sunRadius * 1.24f,
                intArrayOf(
                    Color.WHITE,
                    palette.sunCoreHot,
                    palette.sunCoreMid,
                    palette.sunRim,
                ),
                floatArrayOf(0.0f, 0.26f, 0.68f, 1.0f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, sunRadius, fxPaint)
        fxPaint.shader = null

        // Clipped animated solar plasma turbulence / convection bands
        canvas.save()
        sunClipPath.reset()
        sunClipPath.addCircle(cx, cy, sunRadius, Path.Direction.CW)
        canvas.clipPath(sunClipPath)

        val topAngle = -PI.toFloat() / 2f
        val spinOffset = elapsedTime * 0.03f
        for (p in plasmaPatches) {
            val ang = if (isGiant) {
                // Keep granulation focused in the visible upper arc of the colossal sun!
                topAngle + ((p.angleNorm - 0.5f) * 1.25f) + sin(elapsedTime * p.driftSpeed * 12f + p.phase) * 0.16f
            } else {
                p.angleNorm * (2f * PI.toFloat()) + spinOffset + elapsedTime * p.driftSpeed * 8f
            }
            val rPos = if (isGiant) {
                sunRadius * (0.58f + p.radialNorm * 0.42f)
            } else {
                sunRadius * (p.radialNorm * 0.65f)
            }
            val bx = cx + cos(ang) * rPos
            val by = cy + sin(ang) * rPos
            val br = sunRadius * p.sizeNorm * (0.86f + 0.14f * sin(elapsedTime * 0.6f + p.phase))
            val color = if (p.isHot) palette.sunCoreHot else palette.sunRim
            val alpha = if (isGiant) {
                if (p.isHot) 64 else 88
            } else {
                if (p.isHot) 56 else 52
            }

            fxPaint.shader = RadialGradient(
                bx, by, br,
                ColorUtils.setAlphaComponent(color, alpha),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(bx, by, br, fxPaint)
        }
        fxPaint.shader = null

        // Deep glowing burning-amber lower body for the giant Sun so it feels monumental & cinematic
        if (isGiant) {
            fxPaint.shader = LinearGradient(
                0f, cy - sunRadius,
                0f, cachedHeight.toFloat(),
                intArrayOf(
                    ColorUtils.setAlphaComponent(palette.sunCoreHot, 90),
                    Color.TRANSPARENT,
                    ColorUtils.setAlphaComponent(palette.coronaOuter, 120),
                    ColorUtils.setAlphaComponent(0xFF4A0E04.toInt(), 155),
                ),
                floatArrayOf(0f, 0.25f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, cy - sunRadius, cachedWidth.toFloat(), cachedHeight.toFloat(), fxPaint)
            fxPaint.shader = null
        } else {
            // Soft limb-darkening vignette for 3D spherical volume
            fxPaint.shader = RadialGradient(
                cx, cy, sunRadius,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    ColorUtils.setAlphaComponent(palette.sunRim, 78),
                ),
                floatArrayOf(0f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, sunRadius, fxPaint)
            fxPaint.shader = null
        }

        if (flareBoost > 0.02f) {
            fxPaint.color = ColorUtils.setAlphaComponent(
                Color.WHITE,
                (flareBoost * 110f).toInt().coerceIn(0, 140),
            )
            canvas.drawCircle(cx, cy, sunRadius, fxPaint)
        }

        canvas.restore()

        // Super-bright incandescent photosphere rim outlining the curve against deep space
        strokePaint.strokeWidth = (if (isGiant) 5.5f else (sunRadius * 0.03f)).coerceAtLeast(1.4f)
        strokePaint.color = ColorUtils.setAlphaComponent(palette.sunCoreHot, if (isGiant) 220 else 185)
        canvas.drawCircle(cx, cy, sunRadius, strokePaint)
    }

    private fun drawSolarSparks(
        canvas: Canvas,
        w: Float,
        h: Float,
        cx: Float,
        cy: Float,
        sunRadius: Float,
        palette: SolarPalette,
    ) {
        val minDim = min(w, h)
        val topAngle = -PI.toFloat() / 2f
        val isGiant = sunRadius > minDim * 0.55f

        for (sp in sparks) {
            val cycle = (elapsedTime * sp.speed + sp.phase) % 1f
            val angle = if (isGiant) {
                topAngle + sp.angleOffset * 0.65f + sin(elapsedTime * 0.4f + sp.phase) * 0.03f
            } else {
                sp.angleOffset * (2f * PI.toFloat()) + elapsedTime * 0.08f
            }
            val lift = if (isGiant) minDim * 0.48f else sunRadius * 1.45f
            val r = sunRadius + cycle * lift
            val x = cx + cos(angle) * r
            val y = cy + sin(angle) * r
            if (x < -10f || x > w + 10f || y < -10f || y > h + 10f) continue

            val fade = (1f - cycle) * sin(cycle * PI.toFloat()).coerceIn(0f, 1f)
            val alpha = (fade * spaceGlowAnim * 165f).toInt().coerceIn(0, 190)
            if (alpha < 10) continue

            fxPaint.color = ColorUtils.setAlphaComponent(palette.sunCoreHot, alpha)
            canvas.drawCircle(x, y, sp.sizeNorm * minDim * (0.6f + 0.6f * (1f - cycle)), fxPaint)
        }
    }

    private fun drawLensFlares(
        canvas: Canvas,
        w: Float,
        h: Float,
        minDim: Float,
        sunX: Float,
        sunY: Float,
        palette: SolarPalette,
        flareBoost: Float,
    ) {
        val centerX = w * 0.5f
        val centerY = h * 0.5f
        val dx = centerX - sunX
        val dy = centerY - sunY
        val distRatio = (sqrt(dx * dx + dy * dy) / (minDim * 0.30f)).coerceIn(0.20f, 1f)
        val alphaScale = spaceGlowAnim * (0.55f + flareBoost * 0.65f) * distRatio

        val factors = floatArrayOf(0.56f, 1.04f, 1.48f)
        val sizes = floatArrayOf(0.030f, 0.052f, 0.020f)
        val colors = intArrayOf(palette.sunCoreHot, palette.cloudLit, palette.coronaOuter)

        for (i in factors.indices) {
            val fx = centerX + dx * factors[i]
            val fy = centerY + dy * factors[i]
            val fr = minDim * sizes[i]
            val a = (30f * alphaScale).toInt().coerceIn(0, 62)
            fxPaint.shader = RadialGradient(
                fx, fy, fr,
                ColorUtils.setAlphaComponent(colors[i], a),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(fx, fy, fr, fxPaint)
        }
        fxPaint.shader = null
    }

    private fun drawRipples(canvas: Canvas, palette: SolarPalette) {
        for (r in ripples) {
            if (!r.active) continue
            val p = (r.age / r.duration).coerceIn(0f, 1f)
            val eased = 1f - (1f - p) * (1f - p)
            val rad = 18f + eased * 185f
            val alpha = ((1f - p) * 115f).toInt().coerceIn(0, 140)
            strokePaint.strokeWidth = 2.6f * (1f - p * 0.5f)
            strokePaint.color = ColorUtils.setAlphaComponent(palette.sunCoreHot, alpha)
            canvas.drawCircle(r.x, r.y, rad, strokePaint)
        }
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun easeInOutCubic(t: Float): Float =
        if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f) * (-2f * t + 2f) * (-2f * t + 2f) / 2f

    private fun easeOutBackSubtle(t: Float): Float {
        val c1 = 0.85f
        val c3 = c1 + 1f
        val u = t - 1f
        return 1f + c3 * u * u * u + c1 * u * u
    }
}
