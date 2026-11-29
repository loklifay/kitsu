package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Detects the device being flipped face-down through the gravity sensor and emits it as [flipEvents]. */
@Singleton
class FlipDetectorService @Inject constructor(@param:ApplicationContext private val context: Context) :
    SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    // Reference count so independent consumers share the singleton without disabling each other.
    private var listenerCount = 0
    private var isFaceDown = false
    private var lastFlipTime = 0L

    private val _flipEvents = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

    /** Emits true when device is flipped face-down, false when flipped back up. */
    val flipEvents: SharedFlow<Boolean> = _flipEvents.asSharedFlow()

    @Synchronized
    fun startListening() {
        if (gravitySensor == null) return
        if (listenerCount == 0) {
            sensorManager.registerListener(this, gravitySensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
        listenerCount++
    }

    @Synchronized
    fun stopListening() {
        if (listenerCount == 0) return
        listenerCount--
        if (listenerCount == 0) {
            sensorManager.unregisterListener(this)
            isFaceDown = false
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return

        val z = event.values[2]
        val nowFaceDown = z < -FACE_DOWN_THRESHOLD

        if (nowFaceDown != isFaceDown) {
            val now = System.currentTimeMillis()
            if (now - lastFlipTime > FLIP_COOLDOWN_MS) {
                lastFlipTime = now
                isFaceDown = nowFaceDown
                _flipEvents.tryEmit(nowFaceDown)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val FACE_DOWN_THRESHOLD = 7.0f
        private const val FLIP_COOLDOWN_MS = 1500L
    }
}
