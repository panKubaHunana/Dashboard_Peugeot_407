package cz.kuba.dash407.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.car.CarRepo
import cz.kuba.dash407.ui.Reading
import cz.kuba.dash407.home.rememberNow
import cz.kuba.dash407.data.FuelLog
import cz.kuba.dash407.data.GForce
import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.data.Perf
import cz.kuba.dash407.data.PerfState
import cz.kuba.dash407.data.SpeedLimit
import cz.kuba.dash407.data.SpeedZone
import cz.kuba.dash407.data.Trip
import cz.kuba.dash407.ui.Czech
import cz.kuba.dash407.ui.DASH
import cz.kuba.dash407.ui.FitText
import cz.kuba.dash407.ui.LocalLook
import cz.kuba.dash407.ui.Palette
import cz.kuba.dash407.ui.StatRow
import cz.kuba.dash407.ui.WidgetCard
import cz.kuba.dash407.ui.decimal
import cz.kuba.dash407.ui.formatDuration
import cz.kuba.dash407.ui.formatKm
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/** Rychlost pro ukazatele; [obd] = GPS právě rychlost nemá a údaj je z OBD. */
data class ShownSpeed(val kmh: Int?, val obd: Boolean) {
    val unit: String get() = if (obd) "km/h · OBD" else "km/h"
}

/** Rychlost z GPS, a když GPS mlčí (tunel, garáž), z OBD. Překreslí se jen při změně čísla. */
@Composable
fun rememberSpeed(): ShownSpeed {
    val gps by Gps.speedKmh.collectAsState()
    val obd by remember {
        cz.kuba.dash407.car.Obd.live.map { if (it.connected) it.speedKmh else null }.distinctUntilChanged()
    }.collectAsState(null)
    return if (gps != null) ShownSpeed(gps, false) else ShownSpeed(obd, obd != null)
}

/**
 * Barva aktuální rychlosti podle povolené rychlosti, bez ní podle typu silnice (v obci / mimo obec / dálnice).
 * Widget si po dobu zobrazení zapne zjišťování typu silnice z OSM.
 */
@Composable
fun rememberSpeedColor(speed: Int?, fallback: Color = Palette.Text): Color {
    DisposableEffect(Unit) {
        SpeedLimit.acquire()
        onDispose { SpeedLimit.release() }
    }
    val limit by SpeedLimit.state.collectAsState()
    return SpeedZone.color(speed, limit.kmh, limit.zone, fallback)
}

/**
 * Rychloměr: oblouk s rychlostí z GPS a pod ním údaje palubního počítače z auta
 * (okamžitá a průměrná spotřeba, ujeto a dojezd). U nízkého widgetu zůstane jen oblouk.
 */
@Composable
fun SpeedGaugeWidget(modifier: Modifier) {
    val shown = rememberSpeed()
    val speed = shown.kmh
    val car by CarRepo.state.collectAsState()
    val speedColor = rememberSpeedColor(speed)
    WidgetCard(null, modifier, padding = 12.dp, onClick = { UiBus.open(Panel.CAR) }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val showCar = maxHeight > 170.dp && maxWidth > 160.dp
            val valueSp = minOf(maxWidth.value / 9f, maxHeight.value / 9f, 30f).coerceAtLeast(15f)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                BoxWithConstraints(Modifier.fillMaxWidth().weight(if (showCar) 1.35f else 1f), contentAlignment = Alignment.Center) {
                    val side = minOf(maxWidth, maxHeight)
                    Canvas(Modifier.size(side)) {
                        val stroke = (size.minDimension * 0.075f).coerceAtLeast(6f)
                        val d = size.minDimension - stroke
                        val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
                        val arc = Size(d, d)
                        drawArc(Palette.Text.copy(alpha = 0.1f), 135f, 270f, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
                        val part = ((speed ?: 0).coerceIn(0, 200)) / 200f
                        if (part > 0f) {
                            drawArc(
                                speedColor,
                                135f, 270f * part, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round)
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            speed?.toString() ?: DASH, color = speedColor,
                            fontSize = (side.value * 0.24f).coerceIn(28f, 80f).sp, fontWeight = FontWeight.Bold, maxLines = 1
                        )
                        Text(shown.unit, color = Palette.Muted, fontSize = (side.value * 0.065f).coerceIn(12f, 18f).sp)
                    }
                }
                if (showCar) {
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth()) {
                        GaugeReading("okamž. spotřeba", car.instantL100?.let { decimal(it) + " l" } ?: "$DASH l", valueSp, Modifier.weight(1f))
                        GaugeReading("průměr. spotřeba", car.trip1?.avgL100?.let { decimal(it) + " l" } ?: "$DASH l", valueSp, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth()) {
                        GaugeReading("ujeto", car.trip1?.distanceKm?.let { "$it km" } ?: "$DASH km", valueSp, Modifier.weight(1f))
                        GaugeReading(
                            "dojezd", car.rangeKm?.let { "$it km" } ?: "$DASH km", valueSp, Modifier.weight(1f),
                            if ((car.rangeKm ?: 999) < 80) Palette.Amber else Palette.Text
                        )
                    }
                }
            }
        }
    }
}

/** Popisek nahoře, hodnota pod ním, obojí na střed (spodní část rychloměru). */
@Composable
private fun GaugeReading(label: String, value: String, valueSp: Float, modifier: Modifier, color: Color = Palette.Text) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Palette.Muted, fontSize = (valueSp * 0.55f).coerceIn(12f, 17f).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = color, fontSize = valueSp.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/**
 * Denní kniha jízd: sedm řádků „popisek … hodnota“ přes celou výšku widgetu.
 * Ujeto, průměr, maximum a začátek patří k právě probíhající (nebo poslední) jízdě a vynulují se,
 * když začne nová jízda. Čas v pohybu a počet jízd jsou za dnešek. Klepnutí otevře Knihu jízd,
 * podržení jízdu ukončí (když motor běží, hned začne nová).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TripComputerWidget(modifier: Modifier, preview: Boolean) {
    val car by CarRepo.state.collectAsState()
    val t by Trip.state.collectAsState()
    val refuels by FuelLog.entries.collectAsState()
    val stats = FuelLog.stats(refuels)
    var confirm by remember { mutableStateOf(false) }
    val start = DateTimeFormatter.ofPattern("H:mm", Czech).format(Instant.ofEpochMilli(t.startedAt).atZone(ZoneId.systemDefault()))
    val movingMin = t.dayMovingMs / 60_000
    val avgL100 = car.trip2?.avgL100?.toDouble() ?: stats.averageL100
    val rows = listOf(
        "Ujeto km" to (if (t.distanceM < 10_000) decimal(t.distanceM / 1000.0) else String.format(Czech, "%.0f", t.distanceM / 1000.0)),
        "V pohybu" to String.format(Czech, "%02d:%02d", movingMin / 60, movingMin % 60),
        "Průměr km/h" to t.averageKmh.roundToInt().toString(),
        "Maximum km/h" to t.topKmh.roundToInt().toString(),
        "Začátek" to start,
        "Počet jízd" to t.drives.toString(),
        "Průměr l/100km" to (avgL100?.let { decimal(it) } ?: DASH)
    )
    WidgetCard(null, modifier, padding = 14.dp) {
        BoxWithConstraints(
            Modifier.fillMaxSize().combinedClickable(
                enabled = !preview, onClick = { UiBus.open(Panel.LOGBOOK) }, onLongClick = { confirm = true }
            )
        ) {
            val fs = minOf(maxHeight.value / rows.size * 0.5f, maxWidth.value / 14f, 22f).coerceAtLeast(12f)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                for ((label, value) in rows) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = TripLabel, fontSize = fs.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(value, color = Palette.Text, fontSize = fs.sp, maxLines = 1)
                    }
                }
            }
        }
    }
    // 3.0.4: při přechodu do úprav (podržení 2 s) se potvrzení zavře.
    androidx.compose.runtime.LaunchedEffect(preview) { if (preview) confirm = false }
    if (confirm && !preview) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Ukončit jízdu?") },
            text = { Text("Jízda se zapíše do Knihy jízd a hned začne nová: ujeto, průměr, maximum a začátek se vynulují. Jinak jízda končí sama vypnutím motoru.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { Trip.endDriveNow(); confirm = false }) { Text("Ukončit") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text("Zrušit") } }
        )
    }
}

/** Popisky řádků jízdy: světlejší než běžný šedý text. */
private val TripLabel: Color
    @Composable get() = if (Palette.lightState.value) Palette.Muted else Color(0xFFB4BECB)

@Composable
private fun SmallReading(value: String, label: String, modifier: Modifier, color: androidx.compose.ui.graphics.Color = Palette.Text) {
    Column(modifier) {
        Text(value, color = color, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, color = Palette.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun GForceWidget(modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val look = LocalLook.current
    DisposableEffect(Unit) {
        GForce.acquire(context)
        onDispose { GForce.release() }
    }
    val g by GForce.state.collectAsState()
    WidgetCard("Přetížení", modifier, action = {
        Text(
            "Vynulovat", color = look.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !preview) { GForce.calibrate() }.padding(horizontal = 4.dp)
        )
    }) {
        if (!g.available) {
            Text("Rádio nemá senzor zrychlení", color = Palette.Muted, fontSize = 15.sp)
            return@WidgetCard
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
                val r = minOf(size.width, size.height) / 2f
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(Palette.Text.copy(alpha = 0.1f), r, c, style = Stroke(2f))
                drawCircle(Palette.Text.copy(alpha = 0.08f), r * 0.5f, c, style = Stroke(2f))
                drawLine(Palette.Text.copy(alpha = 0.08f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 2f)
                drawLine(Palette.Text.copy(alpha = 0.08f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 2f)
                // Celý poloměr = 1 g.
                val p = Offset(c.x + g.lateral.coerceIn(-1f, 1f) * r, c.y - g.longitudinal.coerceIn(-1f, 1f) * r)
                drawCircle(look.accent.copy(alpha = 0.3f), r * 0.16f, p)
                drawCircle(look.accent, r * 0.09f, p)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                StatRow("Bočně", String.format(Czech, "%+.2f g", g.lateral))
                StatRow("Podélně", String.format(Czech, "%+.2f g", g.longitudinal))
                StatRow("Max. zatáčka", String.format(Czech, "%.2f g", maxOf(g.peakLeft, g.peakRight)))
                StatRow("Max. brzdění", String.format(Czech, "%.2f g", g.peakBrake))
            }
        }
    }
}

@Composable
fun PerfWidget(modifier: Modifier, preview: Boolean) {
    val look = LocalLook.current
    val p by Perf.state.collectAsState()
    WidgetCard("Časomíra", modifier, action = {
        Icon(
            Icons.Filled.Refresh, "Znovu", tint = Palette.Muted,
            modifier = Modifier.size(24.dp).clip(CircleShape).clickable(enabled = !preview) { Perf.reset() }
        )
    }) {
        Column(Modifier.fillMaxSize()) {
            val (text, color) = when (p.phase) {
                PerfState.Phase.WAITING -> "Zastav a připrav se" to Palette.Muted
                PerfState.Phase.READY -> "Připraveno: vyraz, až budeš chtít" to Palette.Good
                PerfState.Phase.RUNNING -> "Měřím…" to look.accent
                PerfState.Phase.DONE -> "Hotovo – klepni na ↻ pro nové měření" to Palette.Text
            }
            Text(text, color = color, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().weight(1f)) {
                PerfValue("0–50", p.t50, Modifier.weight(1f))
                PerfValue("0–100", p.t100, Modifier.weight(1f))
                PerfValue("400 m", p.t400, Modifier.weight(1f))
            }
            Text("Měří se z GPS (1× za sekundu), výsledek je orientační.", color = Palette.Muted, fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
private fun PerfValue(label: String, seconds: Double?, modifier: Modifier) {
    Column(modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Palette.Muted, fontSize = 14.sp)
        FitText(seconds?.let { decimal(it) + " s" } ?: DASH, Modifier.fillMaxWidth().weight(1f), weight = FontWeight.Bold, maxSp = 44f)
    }
}

private fun cardinal(deg: Float): String {
    val names = listOf("S", "SV", "V", "JV", "J", "JZ", "Z", "SZ")
    return names[(((deg % 360f) + 360f) % 360f / 45f + 0.5f).toInt() % 8]
}

@Composable
fun CompassWidget(modifier: Modifier) {
    val look = LocalLook.current
    val fix by Gps.fix.collectAsState()
    val shown = rememberSpeed()
    val speed = shown.kmh
    val bearing = fix?.bearing ?: 0f
    WidgetCard("Kompas", modifier) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().rotate(-bearing)) {
                    val r = minOf(size.width, size.height) / 2f - 2f
                    val c = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(Palette.Text.copy(alpha = 0.12f), r, c, style = Stroke(3f))
                    for (i in 0 until 12) {
                        val a = Math.toRadians(i * 30.0)
                        val inner = if (i % 3 == 0) 0.78f else 0.88f
                        drawLine(
                            Palette.Text.copy(alpha = if (i % 3 == 0) 0.6f else 0.25f),
                            Offset(c.x + (r * inner * Math.sin(a)).toFloat(), c.y - (r * inner * Math.cos(a)).toFloat()),
                            Offset(c.x + (r * Math.sin(a)).toFloat(), c.y - (r * Math.cos(a)).toFloat()),
                            3f
                        )
                    }
                    val north = Path().apply {
                        moveTo(c.x, c.y - r * 0.7f)
                        lineTo(c.x - r * 0.14f, c.y)
                        lineTo(c.x + r * 0.14f, c.y)
                        close()
                    }
                    drawPath(north, Palette.Bad)
                    val south = Path().apply {
                        moveTo(c.x, c.y + r * 0.7f)
                        lineTo(c.x - r * 0.14f, c.y)
                        lineTo(c.x + r * 0.14f, c.y)
                        close()
                    }
                    drawPath(south, Palette.Text.copy(alpha = 0.7f))
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (fix?.bearing != null) "${bearing.roundToInt()}° ${cardinal(bearing)}" else DASH,
                    color = look.accent, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
                Text(fix?.altitude?.let { "${it.roundToInt()} m n. m." } ?: "výška –", color = Palette.Text, fontSize = 15.sp, maxLines = 1)
                Text(
                    speed?.let { "$it ${shown.unit}" } ?: "– km/h",
                    color = rememberSpeedColor(speed, Palette.Muted), fontSize = 15.sp, maxLines = 1
                )
                Text(fix?.accuracy?.let { "±${it.roundToInt()} m" } ?: "", color = Palette.Muted, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun SmallValue(label: String, value: String, modifier: Modifier = Modifier, color: Color = Palette.Text) {
    Column(modifier) {
        Text(label, color = Palette.Muted, fontSize = 13.sp, maxLines = 1)
        Text(value, color = color, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun SpeedLimitWidget(modifier: Modifier, preview: Boolean) {
    DisposableEffect(Unit) {
        SpeedLimit.acquire()
        onDispose { SpeedLimit.release() }
    }
    val limit by SpeedLimit.state.collectAsState()
    val speed = rememberSpeed().kmh
    // Bez značky v mapě jen obvyklý limit podle typu silnice, s vlnovkou jako odhad.
    val sign = limit.kmh?.toString() ?: limit.zone?.let { "~${it.orangeFrom}" } ?: "--"
    val over = limit.kmh != null && (speed ?: 0) > (limit.kmh ?: 0) + 3
    WidgetCard(null, modifier, padding = 8.dp) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight)
                Box(
                    Modifier.size(side).clip(CircleShape).background(Palette.Bad),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.fillMaxSize().padding(side * 0.11f).clip(CircleShape)
                            .background(if (over) Color(0xFFFFE0E0) else Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        FitText(sign, Modifier.fillMaxSize().padding(side * 0.08f), color = Color.Black, weight = FontWeight.Bold, widthPerChar = 0.62f)
                    }
                }
            }
            Text(
                limit.road ?: if (limit.known) "" else if (limit.zone != null) "Odhad podle silnice" else "Neznámé omezení",
                color = Palette.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
