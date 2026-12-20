package ru.student.skymap

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.*
import android.hardware.Sensor.*
import android.location.*
import android.os.Bundle
import android.os.Looper
import android.view.Surface
import androidx.compose.runtime.*
import kotlin.math.*

class Readings(private val context: Context) : SensorEventListener, LocationListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val gps = context.getSystemService(LocationManager::class.java)
    private val types = listOf(TYPE_ACCELEROMETER, TYPE_GYROSCOPE, TYPE_MAGNETIC_FIELD, TYPE_ROTATION_VECTOR)
    private val active = mutableStateListOf<Int>()
    var acceleration by mutableStateOf<FloatArray?>(null)
    var gyro by mutableStateOf<FloatArray?>(null)
    var magnetic by mutableStateOf<FloatArray?>(null)
    var bearing by mutableStateOf<Double?>(null)
    var tilt by mutableStateOf(0.0)
    var location by mutableStateOf<Location?>(null)
    var status by mutableStateOf("")
    var permitted by mutableStateOf(false)
    private var rotation = Surface.ROTATION_0
    private val matrix = FloatArray(9)
    private val screen = FloatArray(9)

    fun available(type: Int) = type in active

    fun start(displayRotation: Int) {
        rotation = displayRotation
        types.forEach { type ->
            val sensor = sensors.getDefaultSensor(type)
            if (sensor != null && sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI))
                active.add(type)
        }
        startGps()
    }

    fun stop() {
        sensors.unregisterListener(this)
        active.clear()
        bearing = null
        acceleration = null
        magnetic = null
        gyro = null
        gps.removeUpdates(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            TYPE_ACCELEROMETER -> acceleration = event.values.copyOf(3)
            TYPE_GYROSCOPE -> gyro = event.values.copyOf(3)
            TYPE_MAGNETIC_FIELD -> magnetic = event.values.copyOf(3)
        }
        // Android объединяет показания гироскопа, акселерометра и магнитометра.
        if (available(TYPE_ROTATION_VECTOR)) {
            if (event.sensor.type != TYPE_ROTATION_VECTOR) return
            SensorManager.getRotationMatrixFromVector(matrix, event.values)
        } else {
            // Резервный компас без гироскопа.
            if (!SensorManager.getRotationMatrix(matrix, null, acceleration ?: return, magnetic ?: return)) {
                bearing = null
                return
            }
        }
        val x = SensorManager.AXIS_X
        val y = SensorManager.AXIS_Y
        val nx = SensorManager.AXIS_MINUS_X
        val ny = SensorManager.AXIS_MINUS_Y
        when (rotation) {
            Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(matrix, y, nx, screen)
            Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(matrix, nx, ny, screen)
            Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(matrix, ny, x, screen)
            else -> matrix.copyInto(screen)
        }
        // Если телефон стоит вертикально, направление задаёт его задняя сторона.
        val vertical = abs(screen[7]) > 0.94f
        val angle = if (vertical) atan2(-screen[2], -screen[5]) else atan2(screen[1], screen[4])
        bearing = degrees(Math.toDegrees(angle.toDouble()))
        tilt = Math.toDegrees(asin(screen[7].toDouble().coerceIn(-1.0, 1.0)))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    @SuppressLint("MissingPermission")
    fun startGps() {
        permitted = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        location = null
        gps.removeUpdates(this)
        if (!permitted) {
            status = "Для карты нужен доступ к точному местоположению."
            return
        }
        if (LocationManager.GPS_PROVIDER !in gps.allProviders) {
            status = "На устройстве нет GPS."
            return
        }
        try {
            status = if (gps.isProviderEnabled(LocationManager.GPS_PROVIDER))
                "Ожидание координат GPS…" else "Включите геолокацию в настройках Android."
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
        } catch (_: SecurityException) {
            permitted = false
            status = "Нет доступа к GPS."
        }
    }

    override fun onLocationChanged(value: Location) {
        location = value
        status = "Координаты получены"
    }
    override fun onProviderDisabled(provider: String) {
        location = null
        status = "Включите геолокацию в настройках Android."
    }
    override fun onProviderEnabled(provider: String) { status = "Ожидание координат GPS…" }
    @Deprecated("Для Android до версии 10")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
}
