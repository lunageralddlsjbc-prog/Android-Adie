package com.adie.builder.camera.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

data class MotionTelemetry(
    val rollDegrees: Float = 0f,
    val isLevel: Boolean = true,
    val shakeMagnitude: Float = 0f,
    val isSteady: Boolean = true,
    val hasGyroscope: Boolean = false
)

class CameraMotionMonitor(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private val _telemetry = MutableStateFlow(MotionTelemetry(hasGyroscope = gyro != null))
    val telemetry: StateFlow<MotionTelemetry> = _telemetry.asStateFlow()

    fun start() {
        accel?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        gyro?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val roll = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
                val level = abs(roll) < 2.2f || abs(abs(roll) - 90f) < 2.2f
                _telemetry.value = _telemetry.value.copy(rollDegrees = roll, isLevel = level)
            }
            Sensor.TYPE_GYROSCOPE -> {
                val wx = event.values[0]
                val wy = event.values[1]
                val wz = event.values[2]
                val mag = sqrt(wx * wx + wy * wy + wz * wz)
                _telemetry.value = _telemetry.value.copy(
                    shakeMagnitude = mag,
                    isSteady = mag < 0.25f
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
