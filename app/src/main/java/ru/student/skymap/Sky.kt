package ru.student.skymap

import kotlin.math.*

data class Position(val star: Star, val azimuth: Double, val altitude: Double)

fun degrees(angle: Double) = (angle % 360 + 360) % 360

fun sky(latitude: Double, longitude: Double, time: Long): List<Position> {
    // Дни от 1 января 2000 г., 12:00 UTC. Долгота положительна к востоку.
    val days = (time - 946728000000L) / 86400000.0
    val sidereal = degrees(280.46061837 + 360.98564736629 * days + longitude)
    val lat = Math.toRadians(latitude)
    return stars.map { star ->
        // В одном часе прямого восхождения 15 градусов.
        val hour = Math.toRadians(sidereal - 15 * star.ra)
        val dec = Math.toRadians(star.dec)
        // Проекции единичного направления на восток, север и вертикаль.
        val east = -cos(dec) * sin(hour)
        val north = sin(dec) * cos(lat) - cos(dec) * sin(lat) * cos(hour)
        val up = sin(dec) * sin(lat) + cos(dec) * cos(lat) * cos(hour)
        Position(star, degrees(Math.toDegrees(atan2(east, north))),
            Math.toDegrees(asin(up.coerceIn(-1.0, 1.0))))
    }.filter { it.altitude >= 0 }
}
