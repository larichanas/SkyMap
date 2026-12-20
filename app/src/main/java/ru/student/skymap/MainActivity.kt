package ru.student.skymap

import android.Manifest
import android.hardware.Sensor.*
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

val night = Color(0xFF080F20)
val panel = Color(0xFF121F37)
val cyan = Color(0xFF83DDD7)
val muted = Color(0xFFA9B9D2)
val gold = Color(0xFFFFCF85)

fun Double.fmt(digits: Int = 1) = String.format(Locale.US, "%.${digits}f", this)

fun Double.compassText() = if (this >= 359.95) "0.0" else fmt()

class MainActivity : ComponentActivity() {
    private val readings by lazy { Readings(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SkyMap(readings) }
    }

    override fun onResume() {
        super.onResume()
        readings.start(window.decorView.display?.rotation ?: 0)
    }

    override fun onPause() {
        readings.stop()
        super.onPause()
    }
}

@Composable
fun SkyMap(data: Readings) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var selectedStar by remember { mutableStateOf<Star?>(null) }
    var selectedGroup by remember { mutableStateOf<Constellation?>(null) }
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { data.startGps() }
    val request = {
        permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    val pages = listOf("Карта", "Справочник", "Датчики")
    BackHandler(page != 0) { page = 0 }
    MaterialTheme(colorScheme = darkColorScheme(primary = cyan, surface = panel,
        background = night, onBackground = Color.White, onPrimary = night)) {
        Scaffold(bottomBar = {
            Row(Modifier.fillMaxWidth().background(panel).navigationBarsPadding().padding(6.dp)) {
                pages.forEachIndexed { index, title ->
                    val current = page == index
                    TextButton(onClick = { page = index }, modifier = Modifier.weight(1f)
                        .background(if (current) Color(0xFF203D50) else Color.Transparent,
                            RoundedCornerShape(14.dp)), contentPadding = PaddingValues(0.dp)) {
                        Text(title, color = if (current) cyan else muted, fontSize = 14.sp)
                    }
                }
            }
        }) { padding ->
            Column(Modifier.padding(padding).padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("✦", color = gold, fontSize = 28.sp)
                    Text("  SkyMap", fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    Spacer(Modifier.weight(1f))
                    Text(listOf("Ночное небо", "Справочник", "Датчики")[page], color = muted)
                }
                when (page) {
                    0 -> MapScreen(data, request) { selectedStar = it }
                    1 -> Guide({ selectedStar = it }, { selectedGroup = it })
                    2 -> Sensors(data, request)
                }
            }
        }
        selectedStar?.let { star ->
            val group = constellations[star.group]
            val hemisphere = if (star.dec > 0) "с. ш." else "ю. ш."
            val fact = "На широте ${kotlin.math.abs(star.dec).fmt()}° $hemisphere эта звезда проходит через зенит."
            Info(star.name, group.name, star.description +
                "\n\nРасстояние до Земли ≈ ${star.distance.fmt()} св. лет", fact) { selectedStar = null }
        }
        selectedGroup?.let { group ->
            val names = stars.filter { constellations[it.group] == group }.joinToString { it.name }
            Info(group.name, "Созвездие", group.description + "\n\nВ каталоге: $names", group.fact) {
                selectedGroup = null
            }
        }
    }
}

@Composable
fun Info(title: String, subtitle: String, description: String, fact: String, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, containerColor = panel, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(subtitle, color = cyan)
                Text(description, Modifier.padding(vertical = 14.dp))
                Text("Интересный факт", color = gold)
                Text(fact, Modifier.padding(top = 5.dp))
            }
        }, confirmButton = { TextButton(onClick = close) { Text("Закрыть") } })
}

@Composable
fun Guide(open: (Star) -> Unit, show: (Constellation) -> Unit) {
    LazyColumn {
        item { Text("11 созвездий  ·  30 звёзд", color = muted, modifier = Modifier.padding(bottom = 12.dp)) }
        constellations.forEachIndexed { index, group ->
            item {
                Row(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(14.dp))
                    .clickable { show(group) }.padding(16.dp)) {
                    Text(group.name, color = cyan, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("О созвездии ›", color = muted, fontSize = 13.sp)
                }
            }
            stars.filter { it.group == index }.forEach { star ->
                item {
                    Row(Modifier.fillMaxWidth().clickable { open(star) }.padding(16.dp)) {
                        Text("✦  ", color = gold)
                        Text(star.name, Modifier.weight(1f))
                        Text("${star.distance.fmt()} св. лет", color = muted)
                    }
                }
            }
        }
        item { Text("Данные: David Nash, HYG 4.1 · CC BY-SA 4.0", color = muted,
            fontSize = 12.sp, modifier = Modifier.padding(vertical = 14.dp)) }
    }
}

@Composable
fun Gps(data: Readings, request: () -> Unit) {
    val point = data.location
    Text(if (point == null) data.status else
        "GPS   ${point.latitude.fmt(4)}°   ${point.longitude.fmt(4)}°", color = cyan)
    if (!data.permitted) Button(onClick = request) { Text("Разрешить доступ к GPS") }
}

@Composable
fun Sensors(data: Readings, request: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SensorRow("Акселерометр", "м/с²", data.available(TYPE_ACCELEROMETER), data.acceleration)
        SensorRow("Гироскоп", "рад/с", data.available(TYPE_GYROSCOPE), data.gyro)
        SensorRow("Магнитометр", "мкТл", data.available(TYPE_MAGNETIC_FIELD), data.magnetic)
        Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(16.dp)).padding(16.dp)) {
            Text("Компас", color = gold)
            Text(data.bearing?.let { "Магнитный азимут  ${it.compassText()}°" } ?: "Нет направления")
            if (data.bearing != null) Text("Наклон  ${data.tilt.fmt()}°")
            Text(if (data.available(TYPE_ROTATION_VECTOR)) "Вектор вращения Android"
                else "Расчёт по ускорению и магнитному полю", color = muted, fontSize = 13.sp)
        }
        Text("Широта и долгота", color = gold)
        Gps(data, request)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun SensorRow(name: String, unit: String, available: Boolean, values: FloatArray?) {
    Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(16.dp)).padding(16.dp)) {
        Row {
            Text(name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Text(if (available) "Доступен" else "Недоступен", color = if (available) cyan else gold)
        }
        if (available) {
            Text(unit, color = muted, fontSize = 13.sp)
            Row(Modifier.padding(top = 5.dp)) {
                values?.forEachIndexed { index, value ->
                    Text("${"XYZ"[index]}  ${value.toDouble().fmt(2)}", Modifier.weight(1f), fontSize = 14.sp)
                }
            }
        }
    }
}
