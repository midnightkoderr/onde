package com.onde.steps

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

/** [azimuth] is the heading in radians, clockwise from north. */
data class StepReading(val azimuth: Float, val isStep: Boolean)

class StepSensor(context: Context) {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val steps = manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    private val rotation = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    val isAvailable: Boolean get() = steps != null && rotation != null

    /** Emits on every step and heading change. Steps need the ACTIVITY_RECOGNITION permission. */
    fun readings(): Flow<StepReading> = callbackFlow {
        val listener = object : SensorEventListener {
            private val matrix = FloatArray(9)
            private val angles = FloatArray(3)
            private var azimuth: Float? = null

            override fun onSensorChanged(event: SensorEvent) {
                val isStep = event.sensor.type == Sensor.TYPE_STEP_DETECTOR
                if (!isStep) {
                    SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    azimuth = SensorManager.getOrientation(matrix, angles)[0]
                }
                azimuth?.let { trySend(StepReading(it, isStep)) }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        manager.registerListener(listener, rotation, SensorManager.SENSOR_DELAY_UI)
        manager.registerListener(listener, steps, SensorManager.SENSOR_DELAY_FASTEST)
        awaitClose { manager.unregisterListener(listener) }
    }.buffer(Channel.UNLIMITED) // Dropping a reading could drop a step
}
