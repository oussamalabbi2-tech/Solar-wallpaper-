package com.example.wallpaper

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Tracks subtle device tilt using hardware sensors with DisplayManager rotation remapping.
 * Outputs smoothed normalized target coordinates in [-1f, 1f].
 */
class MotionTracker(context: Context) : SensorEventListener {
    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)

    private val rotationVectorSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gravitySensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val accelerometerSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var activeSensor: Sensor? = null
    private var isRunning = false

    private val rotationMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private val orientation = FloatArray(3)

    private var baselinePitch: Float? = null
    private var baselineRoll: Float? = null
    private var smoothX = 0f
    private var smoothY = 0f

    @Volatile
    var targetX: Float = 0f
        private set

    @Volatile
    var targetY: Float = 0f
        private set

    fun start() {
        if (isRunning) return
        val manager = sensorManager ?: return
        val sensor = rotationVectorSensor ?: gravitySensor ?: accelerometerSensor ?: return
        activeSensor = sensor
        baselinePitch = null
        baselineRoll = null
        isRunning = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (!isRunning) return
        sensorManager?.unregisterListener(this)
        isRunning = false
        activeSensor = null
        baselinePitch = null
        baselineRoll = null
    }

    fun recenter() {
        baselinePitch = null
        baselineRoll = null
        smoothX = 0f
        smoothY = 0f
        targetX = 0f
        targetY = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        val rawPitch: Float
        val rawRoll: Float

        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0

        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                val (axisX, axisY) = remapAxesForRotation(rotation)
                SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedMatrix)
                SensorManager.getOrientation(remappedMatrix, orientation)
                rawPitch = orientation[1]
                rawRoll = orientation[2]
            }

            Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                val gx: Float
                val gy: Float
                val gz = event.values[2]
                when (rotation) {
                    Surface.ROTATION_90 -> {
                        gx = -event.values[1]
                        gy = event.values[0]
                    }
                    Surface.ROTATION_180 -> {
                        gx = -event.values[0]
                        gy = -event.values[1]
                    }
                    Surface.ROTATION_270 -> {
                        gx = event.values[1]
                        gy = -event.values[0]
                    }
                    else -> {
                        gx = event.values[0]
                        gy = event.values[1]
                    }
                }
                val horiz = sqrt((gx * gx + gz * gz).toDouble()).toFloat().coerceAtLeast(0.001f)
                rawPitch = -atan2(gy.toDouble(), horiz.toDouble()).toFloat()
                rawRoll = atan2(gx.toDouble(), gz.toDouble().coerceAtLeast(0.1)).toFloat()
            }

            else -> return
        }

        val bp = baselinePitch
        val br = baselineRoll
        if (bp == null || br == null) {
            baselinePitch = rawPitch
            baselineRoll = rawRoll
            return
        }

        // Slowly adapt baseline so holding the phone in bed/tilted naturally re-centers
        baselinePitch = bp + (rawPitch - bp) * 0.004f
        baselineRoll = br + (rawRoll - br) * 0.004f

        val deltaRoll = normalizeAngle(rawRoll - (baselineRoll ?: rawRoll))
        val deltaPitch = normalizeAngle(rawPitch - (baselinePitch ?: rawPitch))

        // Map roughly +/- 28 degrees to [-1, 1]
        val clampedX = (-deltaRoll / 0.48f).coerceIn(-1f, 1f)
        val clampedY = (deltaPitch / 0.45f).coerceIn(-1f, 1f)

        // Low-pass filter for buttery inertia
        smoothX += (clampedX - smoothX) * 0.14f
        smoothY += (clampedY - smoothY) * 0.14f

        targetX = smoothX
        targetY = smoothY
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun remapAxesForRotation(rotation: Int): Pair<Int, Int> = when (rotation) {
        Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
        Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
        Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
        else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
    }

    private fun normalizeAngle(angle: Float): Float {
        var a = angle
        while (a > Math.PI) a -= (Math.PI * 2).toFloat()
        while (a < -Math.PI) a += (Math.PI * 2).toFloat()
        return a
    }
}
