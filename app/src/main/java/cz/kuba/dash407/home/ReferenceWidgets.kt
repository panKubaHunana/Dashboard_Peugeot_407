package cz.kuba.dash407.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.car.CarRepo
import cz.kuba.dash407.car.Doors
import cz.kuba.dash407.car.WarningLabels
import cz.kuba.dash407.data.*
import cz.kuba.dash407.ui.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// Native reference widgets; no simulated values and no changes to vehicle commands.
private val RefMuted = Color(0xFFA8B5C4)
private val RefText = Color(0xFFF1F4F7)
private val RefAccent = Color(0xFF2BD4D4)
private val RefGood = Color(0xFF46D64C)

@Composable
private fun RefLabel(label: String, size: Float, color: Color = RefMuted, bold: Boolean = false) {
    Text(label, color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun RefWeatherRow(w: WeatherState, compact: Boolean, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val fs = (maxWidth.value / 30f).coerceIn(8f, 15f)
        val iconSize = if (compact) minOf(maxWidth / 12, maxHeight * 0.18f).coerceAtLeast(10.dp) else minOf(maxWidth / 10, maxHeight * 0.30f).coerceAtLeast(12.dp)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                Text(w.tempC?.roundToInt()?.let { "$it°" } ?: "–°", color = RefText, fontSize = (fs * if (compact) 2.0f else 3.2f).sp, maxLines = 1)
                Icon(weatherIcon(w.code, w.isDay), null, tint = weatherTint(w.code, w.isDay), modifier = Modifier.size(iconSize * if (compact) 1.4f else 1.6f))
                Text(if (w.code != null) Weather.describe(w.code) else "Bez dat", color = RefText, fontSize = (fs * 1.15f).sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
            if (w.days.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                w.days.take(5).forEach { day ->
                    val shape = RoundedCornerShape(8.dp)
                    Column(Modifier.weight(1f).then(if (compact) Modifier else Modifier.clip(shape)
                        .background(Color.White.copy(alpha = 0.035f)).border(1.dp, Color.White.copy(alpha = 0.10f), shape)).padding(vertical = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        RefLabel(day.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Czech).replaceFirstChar { it.uppercase() }, fs, RefText)
                        Icon(weatherIcon(day.code, true), null, tint = weatherTint(day.code, true), modifier = Modifier.size(iconSize))
                        val high = day.maxC?.roundToInt()?.let { "$it°" } ?: "–"
                        val low = day.minC?.roundToInt()?.let { "$it°" } ?: "–"
                        if (compact) RefLabel("$high  $low", fs * 0.84f, RefText, true)
                        else {
                            RefLabel(high, fs, RefText, true)
                            RefLabel(low, fs * 0.86f)
                        }
                    }
                }
            } else RefLabel(w.error ?: if (w.loading) "Načítání počasí" else "Předpověď nedostupná", fs)
            if (!compact && w.at > 0) {
                val at = Instant.ofEpochMilli(w.at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("H:mm", Czech))
                RefLabel(listOfNotNull(w.place, "Aktualizováno $at").joinToString(" · "), fs * 0.8f)
            }
        }
    }
}

@Composable
fun ReferenceClockWeather(modifier: Modifier) {
    DisposableEffect(Unit) { Weather.acquire(); onDispose { Weather.release() } }
    val now by rememberNow()
    val w by Weather.state.collectAsState()
    Row(modifier.fillMaxSize().padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(0.82f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(timeText(now, false), Modifier.fillMaxWidth().weight(1f), color = RefText, weight = FontWeight.Bold, maxSp = 100f)
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                RefLabel(dateText(now), (maxWidth.value / 13f).coerceIn(11f, 19f), RefText, true)
            }
        }
        RefWeatherRow(w, true, Modifier.weight(1.18f).fillMaxHeight())
    }
}

@Composable
fun ReferenceWeather(modifier: Modifier) {
    DisposableEffect(Unit) { Weather.acquire(); onDispose { Weather.release() } }
    val w by Weather.state.collectAsState()
    RefWeatherRow(w, false, modifier.fillMaxSize().padding(3.dp))
}

@Composable
fun ReferenceTrip(modifier: Modifier, preview: Boolean) {
    val speed by Gps.speedKmh.collectAsState()
    val car by CarRepo.state.collectAsState()
    val now by rememberNow()
    // Re-evaluate the real odometer periodically; estimated values get a prefix.
    val km = remember(now, car) { Odometer.km() }
    val exact = cz.kuba.dash407.car.CanOdometer.fresh() != null
    var tripTwo by remember { mutableStateOf(false) }
    val trip = if (tripTwo) car.trip2 else car.trip1
    val speedColor = rememberSpeedColor(speed)
    BoxWithConstraints(modifier.fillMaxSize().padding(3.dp)) {
        val fs = minOf(maxWidth.value / 26f, maxHeight.value / 16f).coerceIn(10f, 18f)
        val shape = RoundedCornerShape(9.dp)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(speed?.toString() ?: DASH, Modifier.fillMaxWidth().weight(1f), color = speedColor, weight = FontWeight.Bold, maxSp = 150f)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                for (i in 0..1) {
                    if (i == 1) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1.5f)) {
                        RefLabel("Tachometr", fs, RefText)
                        RefLabel(km?.let { (if (exact) "" else "≈ ") + String.format(Czech, "%,d", it).replace('\u00a0', ' ') } ?: DASH, fs * 1.75f, RefText, true)
                    }
                    val chosen = tripTwo == (i == 1)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Box(Modifier.clip(shape).then(if (chosen) Modifier.border(1.dp, RefAccent, shape) else Modifier)
                            .clickable(enabled = !preview) { tripTwo = i == 1 }.padding(horizontal = 10.dp, vertical = 7.dp)) {
                            RefLabel("Trip ${i + 1}", fs, if (chosen) RefAccent else RefMuted, true)
                        }
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                val values = listOf("Dojezd" to (car.rangeKm?.let { "$it km" } ?: DASH),
                    "Průměr" to (trip?.avgL100?.let { decimal(it) + " l/100" } ?: DASH),
                    "Rychlost" to (speed?.let { "$it km/h" } ?: DASH))
                for ((label, value) in values) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    RefLabel(label, fs); RefLabel(value, fs * 1.6f, RefText)
                }
            }
        }
    }
}

@Composable
fun ReferenceCar(modifier: Modifier) {
    val car by CarRepo.state.collectAsState()
    val labels by WarningLabels.labels.collectAsState()
    val warning = when {
        !car.linked -> "BEZ DAT Z AUTA"
        car.warnings.isEmpty() -> "ŽÁDNÉ VÝSTRAHY"
        car.warnings.size == 1 -> labels[car.warnings[0]] ?: "Kód 0x%02X".format(car.warnings[0])
        else -> "Výstrahy: ${car.warnings.size}"
    }
    BoxWithConstraints(modifier.fillMaxSize().padding(4.dp)) {
        val fs = minOf(maxWidth.value / 28f, maxHeight.value / 14f).coerceIn(9f, 15f)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            RefLabel("VÝSTRAHY VOZIDLA", fs, RefText, true)
            RefLabel(warning, fs, if (!car.linked) RefMuted else if (car.warnings.isEmpty()) RefGood else Palette.Bad, true)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val length = minOf(maxWidth * 0.95f, maxHeight / 0.68f)
                if (length > 0.dp) CarPicture(car.doors ?: Doors(), Modifier.requiredSize(length * 0.68f, length).rotate(90f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                val data = listOf(
                    Triple("NAPĚTÍ", car.volts?.let { decimal(it) + " V" } ?: DASH, car.volts?.let { if (it >= 12.2) RefGood else Palette.Amber } ?: RefMuted),
                    Triple("RUČNÍ BRZDA", when (car.handbrake) { true -> "ZATAŽENA"; false -> "UVOLNĚNA"; null -> DASH }, when (car.handbrake) { true -> Palette.Bad; false -> RefGood; null -> RefMuted }),
                    Triple("SVĚTLA", when (car.headlights) { true -> "ZAPNUTA"; false -> "VYPNUTA"; null -> DASH }, if (car.headlights == true) RefGood else RefMuted)
                )
                for ((label, value, color) in data) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    RefLabel(label, fs, RefText); RefLabel(value, fs, color, true)
                }
            }
        }
    }
}
