package com.marea.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * Proveedor de inclinación consciente del ciclo de vida: TYPE_GRAVITY
 * (fallback TYPE_ACCELEROMETER) con filtro exponencial alpha 0.08 y salida
 * normalizada en -1..1. Se registra en onStart y libera en onStop.
 */
class DeviceTiltProvider(context: Context) : SensorEventListener, DefaultLifecycleObserver {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val sensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    @Volatile
    private var tilt = Offset.Zero

    private var smoothX = 0f
    private var smoothY = 0f
    private var hasSample = false
    private var registered = false

    val tiltProvider: () -> Offset = { currentTilt() }

    override fun onStart(owner: LifecycleOwner) {
        register()
    }

    override fun onStop(owner: LifecycleOwner) {
        unregister()
    }

    fun currentTilt(): Offset = tilt

    private fun register() {
        val manager = sensorManager ?: return
        val target = sensor ?: return
        if (registered) return
        registered = runCatching {
            manager.registerListener(this, target, SensorManager.SENSOR_DELAY_GAME)
        }.getOrDefault(false)
    }

    private fun unregister() {
        if (!registered) return
        val manager = sensorManager ?: return
        runCatching { manager.unregisterListener(this) }
        registered = false
        hasSample = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.values.size < 3) return
        val rawX = (event.values[0] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
        val rawY = (event.values[1] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)

        synchronized(this) {
            if (!hasSample) {
                smoothX = rawX
                smoothY = rawY
                hasSample = true
            } else {
                smoothX = (smoothX + FILTER_ALPHA * (rawX - smoothX)).coerceIn(-1f, 1f)
                smoothY = (smoothY + FILTER_ALPHA * (rawY - smoothY)).coerceIn(-1f, 1f)
            }
            tilt = Offset(smoothX, smoothY)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val FILTER_ALPHA = 0.08f
    }
}
