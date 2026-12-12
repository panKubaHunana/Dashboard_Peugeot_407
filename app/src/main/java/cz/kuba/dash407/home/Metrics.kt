package cz.kuba.dash407.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.car.CarRepo
import cz.kuba.dash407.car.CarState
import cz.kuba.dash407.car.ObdLive
import cz.kuba.dash407.car.Obd
import cz.kuba.dash407.ui.decimal

/**
 * Jedna hodnota z OBD adaptéru nebo CAN boxu jako samostatný widget (4.0).
 * [max] je konec stupnice obloukového ukazatele, [warn] hranice, od které je hodnota jantarová.
 */
enum class Metric(
    val label: String,
    val unit: String,
    val min: Float,
    val max: Float,
    val warn: Float?,
    val color: Color,
    val fromObd: Boolean
) {
    RPM("Otáčky", "ot/min", 0f, 6000f, 4500f, Color(0xFFFF4F6E), true),
    COOLANT("Teplota motoru", "°C", 40f, 130f, 105f, Color(0xFFFF9F43), true),
    INTAKE("Teplota sání", "°C", -20f, 80f, 60f, Color(0xFF4FA3FF), true),
    LOAD("Zatížení motoru", "%", 0f, 100f, 90f, Color(0xFFA86BFF), true),
    THROTTLE("Plyn", "%", 0f, 100f, null, Color(0xFF21D1B0), true),
    BOOST("Tlak v sání", "kPa", 0f, 250f, null, Color(0xFF3D8BFF), true),
    INSTANT("Okamžitá spotřeba", "l/100", 0f, 20f, 12f, Color(0xFF2FE39A), false),
    RANGE("Dojezd", "km", 0f, 900f, null, Color(0xFFFFC531), false);

    /** Hodnota jako číslo pro oblouk, nebo null. */
    fun value(o: ObdLive, c: CarState): Float? = when (this) {
        RPM -> o.rpm?.toFloat()
        COOLANT -> o.coolantC?.toFloat()
        INTAKE -> o.intakeC?.toFloat()
        LOAD -> o.loadPct?.toFloat()
        THROTTLE -> o.throttlePct?.toFloat()
        BOOST -> o.mapKpa?.toFloat()
        INSTANT -> c.instantL100
        RANGE -> c.rangeKm?.toFloat()
    }

    fun text(v: Float?): String = when {
        v == null -> "–"
        this == INSTANT -> decimal(v)
        else -> v.toInt().toString()
    }

    /** Dojezd pod 80 km je naopak varování. */
    fun warning(v: Float?): Boolean = when {
        v == null -> false
        this == RANGE -> v < 80f
        warn != null -> v >= warn
        else -> false
    }
}

private val MCard = Brush.verticalGradient(listOf(Color(0xC7222A34), Color(0xD112171E)))
private val MText = Color(0xFFF4F7FA)
private val MMuted = Color(0xFF9AA6B4)
private val MWarn = Color(0xFFFFB020)

/** Widget s jednou hodnotou: nahoře název, uprostřed oblouk s číslem, dole jednotka a zdroj. */
@Composable
fun MetricWidget(metric: Metric, modifier: Modifier, preview: Boolean) {
    val obd by Obd.live.collectAsState()
    val car by CarRepo.state.collectAsState()
    val v = metric.value(obd, car)
    val part = v?.let { ((it - metric.min) / (metric.max - metric.min)).coerceIn(0f, 1f) } ?: 0f
    val anim by animateFloatAsState(part, tween(400), label = "metric")
    val warn = metric.warning(v)
    val color = if (warn) MWarn else metric.color
    val source = when {
        metric.fromObd && !obd.connected -> "OBD odpojeno"
        !metric.fromObd && !car.linked -> "bez dat z auta"
        else -> null
    }
    val shape = RoundedCornerShape(20.dp)
    var m = modifier.fillMaxSize().clip(shape).background(MCard).border(1.dp, Color.White.copy(alpha = 0.09f), shape)
    if (!preview) m = m.clickable { UiBus.open(if (metric.fromObd) Panel.OBD else Panel.CAR) }
    Column(m.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            metric.label.uppercase(), color = MMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight)
            Canvas(Modifier.size(side)) {
                val sw = (size.minDimension * 0.08f).coerceAtLeast(5f)
                val d = size.minDimension - sw * 2.4f
                val tl = Offset((size.width - d) / 2f, (size.height - d) / 2f)
                drawArc(Color.White.copy(alpha = 0.08f), 135f, 270f, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
                if (anim > 0f) {
                    drawArc(color.copy(alpha = 0.2f), 135f, 270f * anim, false, tl, Size(d, d), style = Stroke(sw * 2.2f, cap = StrokeCap.Round))
                    drawArc(color, 135f, 270f * anim, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    metric.text(v), color = if (warn) MWarn else MText, maxLines = 1,
                    fontSize = (side.value * 0.26f).coerceIn(18f, 72f).sp, fontWeight = FontWeight.Light
                )
                Text(metric.unit, color = MMuted, fontSize = (side.value * 0.08f).coerceIn(11f, 18f).sp, maxLines = 1)
            }
        }
        if (source != null) Text(source, color = MMuted.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1)
    }
}

/** Všechny hodnoty z OBD najednou: šest dlaždic s barevným proužkem. */
@Composable
fun ObdAllWidget(modifier: Modifier, preview: Boolean) {
    val obd by Obd.live.collectAsState()
    val car by CarRepo.state.collectAsState()
    val list = listOf(Metric.RPM, Metric.COOLANT, Metric.INTAKE, Metric.LOAD, Metric.THROTTLE, Metric.BOOST)
    val shape = RoundedCornerShape(20.dp)
    var m = modifier.fillMaxSize().clip(shape).background(MCard).border(1.dp, Color.White.copy(alpha = 0.09f), shape)
    if (!preview) m = m.clickable { UiBus.open(Panel.OBD) }
    Column(m.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("MOTOR · OBD", color = Color(0xFFD7DEE6), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(9.dp).clip(RoundedCornerShape(50)).background(if (obd.connected) Color(0xFF2FE39A) else Color(0xFF5D6773)))
            Spacer(Modifier.width(6.dp))
            Text(if (obd.connected) "připojeno" else "odpojeno", color = MMuted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        for (row in 0 until 3) {
            Row(Modifier.fillMaxWidth().weight(1f).padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (col in 0 until 2) {
                    val metric = list[row * 2 + col]
                    val v = metric.value(obd, car)
                    val warn = metric.warning(v)
                    val part = v?.let { ((it - metric.min) / (metric.max - metric.min)).coerceIn(0f, 1f) } ?: 0f
                    Column(
                        Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.05f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(metric.label, color = MMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(metric.text(v), color = if (warn) MWarn else MText, fontSize = 24.sp, fontWeight = FontWeight.Light, maxLines = 1)
                            Spacer(Modifier.width(3.dp))
                            Text(metric.unit, color = MMuted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(bottom = 3.dp))
                        }
                        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.08f))) {
                            Box(Modifier.fillMaxWidth(part).height(3.dp).background(if (warn) MWarn else metric.color))
                        }
                    }
                }
            }
        }
    }
}
