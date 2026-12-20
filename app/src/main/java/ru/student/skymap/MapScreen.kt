package ru.student.skymap

import android.graphics.Paint
import android.graphics.RectF
import android.hardware.GeomagneticField
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.*

@Composable
fun MapScreen(data: Readings, request: () -> Unit, select: (Star) -> Unit) {
    var time by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            time = System.currentTimeMillis()
            delay(10000)
        }
    }
    val point = data.location
    val date = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
    val visible = remember(point, time) {
        if (point == null) emptyList() else sky(point.latitude, point.longitude, time)
    }
    // Поправка магнитного склонения переводит показание компаса в истинный азимут.
    val correction = remember(point, time) {
        if (point == null) 0f else GeomagneticField(point.latitude.toFloat(),
            point.longitude.toFloat(), point.altitude.toFloat(), time).declination
    }
    val heading = data.bearing?.let { degrees(it + correction) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy   HH:mm")), color = muted)
            Text(heading?.let { "Азимут  ${it.compassText()}°" } ?: "Север сверху", color = gold)
        }
        if (point == null) {
            // До первого сигнала GPS показываем только компас, без звёзд.
            SkyDisk(emptyList(), heading ?: 0.0, select)
        }
        Gps(data, request)
        if (point != null) {
            SkyDisk(visible, heading ?: 0.0, select)
            Text("Над горизонтом  ·  ${visible.size} из ${stars.size}", fontSize = 19.sp)
            val groups = outlines.filter { path ->
                path.zipWithNext().any { (a, b) ->
                    visible.any { it.star == stars[a] } && visible.any { it.star == stars[b] }
                }
            }.map { constellations[stars[it.first()].group].name }.distinct()
            if (groups.isNotEmpty()) Text(groups.joinToString("  ·  "), color = cyan, fontSize = 14.sp)
        }
        Text(if (point == null) "Пока виден только компас. После получения координат здесь появятся звёзды над горизонтом."
            else "В центре — зенит, по краю — горизонт. Держите экран горизонтально. Нажмите на звезду для справки.",
            Modifier.fillMaxWidth().background(panel, RoundedCornerShape(14.dp)).padding(14.dp),
            color = muted, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SkyDisk(visible: List<Position>, heading: Double, select: (Star) -> Unit) {
    // Для нажатия используем точки последнего кадра.
    val points = remember { mutableMapOf<Star, Offset>() }
    Canvas(Modifier.widthIn(max = 510.dp).fillMaxWidth().aspectRatio(1f)
        .pointerInput(Unit) {
            detectTapGestures { tap ->
                val nearest = points.minByOrNull { (it.value - tap).getDistance() }
                if (nearest != null && (nearest.value - tap).getDistance() < 22.dp.toPx()) select(nearest.key)
            }
        }) {
        val radius = size.minDimension / 2 - 20.dp.toPx()
        // Взгляд вверх: если север сверху, восток находится слева.
        fun project(azimuth: Double, distance: Float): Offset {
            val a = Math.toRadians(azimuth - heading)
            return center - Offset(sin(a).toFloat(), cos(a).toFloat()) * distance
        }
        drawCircle(Brush.radialGradient(listOf(Color(0xFF1E385A), Color(0xFF0D1C36)),
            center, radius), radius)
        for (i in 1..3) drawCircle(Color(0xFF385371), radius * i / 3,
            style = Stroke(if (i == 3) 1.dp.toPx() else 0.5.dp.toPx()))
        for (i in 0 until 360 step 10) {
            val length = if (i % 30 == 0) 7.dp.toPx() else 3.dp.toPx()
            drawLine(muted, project(i.toDouble(), radius - length), project(i.toDouble(), radius), 1.dp.toPx())
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 15.dp.toPx()
        paint.color = cyan.toArgb()
        for ((i, title) in listOf("С","В","Ю","З").withIndex()) {
            val point = project(i * 90.0, radius + 11.dp.toPx())
            drawContext.canvas.nativeCanvas.drawText(title, point.x, point.y + 5.dp.toPx(), paint)
        }
        if (visible.isEmpty()) {
            paint.textSize = 17.dp.toPx()
            drawContext.canvas.nativeCanvas.drawText("Компас", center.x, center.y + 6.dp.toPx(), paint)
        }
        points.clear()
        visible.forEach {
            // Высота 90° даёт центр диска, высота 0° — внешний круг.
            points[it.star] = project(it.azimuth, radius * (1 - it.altitude.toFloat() / 90))
        }
        for (path in outlines) {
            for ((a, b) in path.zipWithNext()) {
                val start = points[stars[a]] ?: continue
                val end = points[stars[b]] ?: continue
                drawLine(Color(0xFF6DA7CA), start, end, 1.25.dp.toPx())
            }
        }
        for ((star, pos) in points) {
            val r = (4.2 - star.magnitude * 0.7).toFloat().dp.toPx()
            val color = if (star.magnitude < 1) gold else Color(0xFFE2F4FF)
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.5f), Color.Transparent),
                pos, r * 3), r * 3, pos)
            drawCircle(color, r, pos)
        }
        labels(points, paint, radius)
    }
}

// Подписываем сначала яркие звёзды. Если места мало, оставляем только точку.
private fun DrawScope.labels(points: Map<Star, Offset>, paint: Paint, radius: Float) {
    paint.textSize = 12.dp.toPx()
    paint.color = Color.White.toArgb()
    paint.setShadowLayer(4f, 0f, 1f, android.graphics.Color.BLACK)
    val occupied = mutableListOf<RectF>()
    val h = paint.textSize
    for (star in points.keys.sortedBy { it.magnitude }) {
        val p = points.getValue(star)
        val w = paint.measureText(star.name) / 2
        val candidates = listOf(Offset(0f, -h * 1.3f), Offset(0f, h * 1.3f),
            Offset(w + h, 0f), Offset(-w - h, 0f))
        for (shift in candidates) {
            val q = p + shift
            val box = RectF(q.x - w - 4, q.y - h * 0.7f, q.x + w + 4, q.y + h * 0.7f)
            if (hypot(abs(q.x - center.x) + w, abs(q.y - center.y) + h / 2) > radius) continue
            if (occupied.any { RectF.intersects(it, box) } || points.values.any { box.contains(it.x, it.y) }) continue
            drawContext.canvas.nativeCanvas.drawText(star.name, q.x, q.y + h / 3, paint)
            occupied.add(box)
            break
        }
    }
}
