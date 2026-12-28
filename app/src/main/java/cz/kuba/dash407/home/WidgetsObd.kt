package cz.kuba.dash407.home

import android.content.Context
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.car.CarRepo
import cz.kuba.dash407.car.Dtc
import cz.kuba.dash407.car.MonState
import cz.kuba.dash407.car.Obd
import cz.kuba.dash407.car.ObdHistory
import cz.kuba.dash407.car.ObdLive
import cz.kuba.dash407.car.WarningLabels
import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.ui.LocalLook
import cz.kuba.dash407.ui.decimal
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// =============================================================================================
// 3.0.4: živé hodnoty z OBD adaptéru (převzato z verze 5.0, home/Premium.kt)
// Karty respektují vzhled 3.0.4 – při kovovém pozadí jsou průhledné (bare).
// =============================================================================================

private val PText = Color(0xFFEEF2F6)
private val PCap = Color(0xFFB8C2CE)
private val PSub = Color(0xFF8D99A7)
private val PBlue = Color(0xFF6FA3E6)
private val PAmber = Color(0xFFF0904A)
private val POk = Color(0xFF34D06B)
private val PBad = Color(0xFFFF5A4E)
private val POff = Color(0xFF5D6773)

private val DoorNames = listOf("frontLeft" to "levé přední dveře", "frontRight" to "pravé přední dveře", "rearLeft" to "levé zadní dveře", "rearRight" to "pravé zadní dveře", "tailgate" to "víko kufru", "bonnet" to "kapota")

/** Karta OBD widgetu: při průhledném vzhledu (kov) bez pozadí, jinak barva karty ze vzhledu. */
@Composable
private fun Modifier.obdCard(): Modifier {
    val look = LocalLook.current
    if (look.card.alpha < 0.01f) return this.fillMaxSize()
    val s = RoundedCornerShape(look.corner)
    return this.fillMaxSize().clip(s).background(look.card)
}

/** Jednotné škálování 3.0.4: obsah se zvětší podle velikosti widgetu (jako WidgetCard). */
@Composable
private fun ObdZoom(content: @Composable () -> Unit) {
    val base = androidx.compose.ui.platform.LocalDensity.current
    val zoom = cz.kuba.dash407.ui.LocalWidgetZoom.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density * zoom, base.fontScale),
        content = content
    )
}

@Composable
private fun PCaption(text: String, modifier: Modifier = Modifier, size: Float = 13f) =
    Text(text.uppercase(), color = PCap, fontSize = size.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = modifier)

// ---------------------------------------------------------------------------------------------
// Dlaždice OBD (obrázky 3713/3714): název, graf vpravo nahoře, velká hodnota a stav
// ---------------------------------------------------------------------------------------------

enum class Gauge { NONE, LINE, WAVE, RING, TICKS, BATTERY }

enum class ObdTile(val title: String, val unit: String, val gauge: Gauge, val hist: String?, val digits: Int) {
    BOOST("Plnicí tlak turba", "bar", Gauge.LINE, "map", 2),
    AMBIENT("Venkovní teplota", "°C", Gauge.NONE, null, 0),
    THROTTLE("Plyn", "%", Gauge.RING, null, 0),
    RPM("Otáčky", "ot/min", Gauge.WAVE, "rpm", 0),
    SPEED("Rychlost", "km/h", Gauge.LINE, "speed", 0),
    COOLANT("Chladivo", "°C", Gauge.TICKS, null, 0),
    BATTERY("Akumulátor", "V", Gauge.BATTERY, null, 1),
    INTAKE("Nasávaný vzduch", "°C", Gauge.LINE, "intake", 0),
    MAP("Tlak v sání", "kPa", Gauge.WAVE, "map", 0),
    LOAD("Zatížení motoru", "%", Gauge.RING, null, 0),
    MAF("Průtok vzduchu", "g/s", Gauge.WAVE, "maf", 1),
    RAIL("Tlak v railu", "bar", Gauge.WAVE, "rail", 0);

    fun value(o: ObdLive, gps: Int?, volts: Double?): Double? = when (this) {
        BOOST -> o.mapKpa?.let { ((it - (o.baroKpa ?: 100)) / 100.0).coerceAtLeast(0.0) }
        AMBIENT -> o.ambientC?.toDouble()
        THROTTLE -> o.throttlePct?.toDouble()
        RPM -> o.rpm?.toDouble()
        SPEED -> (gps ?: o.speedKmh)?.toDouble()
        COOLANT -> o.coolantC?.toDouble()
        BATTERY -> volts ?: o.volts
        INTAKE -> o.intakeC?.toDouble()
        MAP -> o.mapKpa?.toDouble()
        LOAD -> o.loadPct?.toDouble()
        MAF -> o.mafGs
        RAIL -> o.railBar?.toDouble()
    }

    fun state(v: Double): String = when (this) {
        BOOST -> if (v < 0.05) "Bez přetlaku" else if (v > 1.3) "Vysoký přetlak" else "Přeplňování"
        AMBIENT -> if (v <= 3) "Pozor, může klouzat" else "Venku"
        THROTTLE -> if (v < 3) "Plyn uvolněný" else if (v > 80) "Plný plyn" else "Sešlápnutý"
        RPM -> if (v < 1000) "Volnoběh" else if (v > 4000) "Vysoké otáčky" else "Jízda"
        SPEED -> if (v < 1) "Vůz stojí" else "Jízda"
        COOLANT -> if (v < 60) "Studený motor" else if (v >= 108) "Přehřátí!" else "Provozní teplota"
        BATTERY -> if (v < 12.2) "Slabé dobíjení" else if (v > 14.8) "Přebíjení" else if (v >= 13.2) "Dobíjí" else "V pořádku"
        INTAKE -> "Teplota v sání"
        MAP -> "Absolutní tlak"
        LOAD -> "Vypočtená zátěž"
        MAF -> if (v < 8) "Volnoběh" else "Jízda"
        RAIL -> "Common rail"
    }

    fun warn(v: Double?): Boolean = v != null && when (this) {
        BATTERY -> v < 12.2 || v > 14.8
        COOLANT -> v >= 108
        RPM -> v > 4500
        else -> false
    }
}

private fun DrawScope.gauge(g: Gauge, v: Double?, hist: List<Float>, col: Color) {
    val w = size.width; val h = size.height
    when (g) {
        Gauge.NONE -> Unit
        Gauge.RING -> {
            val d = h * 0.8f; val sw = h * 0.09f
            val tl = Offset(w - d - sw / 2, (h - d) / 2)
            drawArc(Color.White.copy(alpha = 0.12f), 0f, 360f, false, tl, Size(d, d), style = Stroke(sw))
            val p = ((v ?: 0.0) / 100.0).coerceIn(0.0, 1.0).toFloat()
            drawArc(col, -90f, maxOf(2f, 360f * p), false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
        }
        Gauge.TICKS -> {
            val n = 17; val p = (((v ?: 40.0) - 40.0) / 80.0).coerceIn(0.0, 1.0)
            val cx = w - h; val cy = h * 0.9f
            for (i in 0 until n) {
                val a = PI * (1 + i / (n - 1.0))
                val o = Offset(cx + (cos(a) * h * 0.72).toFloat(), cy + (sin(a) * h * 0.72).toFloat())
                val e = Offset(cx + (cos(a) * h * 0.92).toFloat(), cy + (sin(a) * h * 0.92).toFloat())
                drawLine(if (i / (n - 1.0) <= p) col else Color.White.copy(alpha = 0.18f), o, e, 3.dp.toPx(), StrokeCap.Round)
            }
        }
        Gauge.BATTERY -> {
            val bw = h * 1.55f; val x0 = w - bw - 8.dp.toPx()
            drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(x0, 2f), Size(bw, h - 4f), CornerRadius(8.dp.toPx()), style = Stroke(2.dp.toPx()))
            drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(x0 + bw + 1f, h * 0.32f), Size(5.dp.toPx(), h * 0.36f), CornerRadius(2f))
            val p = (((v ?: 12.0) - 11.5) / 3.0).coerceIn(0.06, 1.0).toFloat()
            drawRoundRect(col, Offset(x0 + 6.dp.toPx(), 7.dp.toPx()), Size(maxOf(8.dp.toPx(), (bw - 12.dp.toPx()) * p), h - 14.dp.toPx()), CornerRadius(5.dp.toPx()))
        }
        Gauge.LINE, Gauge.WAVE -> {
            // Bez naměřených hodnot jen rovná čára, ne vymyšlená vlna.
            val src = if (hist.size >= 3) hist else emptyList()
            val mn = src.minOrNull() ?: 0f; val mx = src.maxOrNull() ?: 0f
            if (src.isEmpty() || mx - mn < 1e-6f) {
                drawLine(col, Offset(0f, h / 2), Offset(w, h / 2), 2.6.dp.toPx(), StrokeCap.Round)
                return
            }
            val path = Path()
            src.forEachIndexed { i, y ->
                val px = i / (src.size - 1f) * w
                val py = h * 0.15f + (1 - (y - mn) / (mx - mn)) * h * 0.7f
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(path, col, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private fun fmtTile(t: ObdTile, v: Double?): String = when {
    v == null -> "–"
    t.digits > 0 -> decimal(v, t.digits)
    else -> v.roundToInt().toString()
}

@Composable
fun ObdTileWidget(t: ObdTile, modifier: Modifier, preview: Boolean) {
    val o by Obd.live.collectAsState()
    val gps by Gps.speedKmh.collectAsState()
    val car by CarRepo.state.collectAsState()
    val hist by ObdHistory.data.collectAsState()
    val v = if (o.connected || t == ObdTile.BATTERY || t == ObdTile.SPEED) t.value(o, gps, car.volts) else null
    val warn = t.warn(v)
    val col = if (warn) PAmber else PBlue
    val sub = if (v == null) (if (o.connected) "bez dat" else "OBD odpojeno") else t.state(v)
    BoxWithConstraints(modifier.obdCard().then(if (preview) Modifier else Modifier.clickable { UiBus.open(Panel.OBD) })) {
        val w = maxWidth; val h = maxHeight
        val small = h < 130.dp
        val narrow = w < 260.dp // úzká dlaždice: graf pod nadpisem, aby ho nepřekryl
        val fs = minOf(h.value * (if (small) 0.36f else 0.32f), w.value * 0.2f).coerceIn(22f, 72f)
        val vh = (h.value * (if (small || narrow) 0.2f else 0.3f)).coerceIn(18f, 70f)
        PCaption(t.title, Modifier.padding(start = w * 0.08f, top = h * 0.1f))
        Canvas(
            Modifier.align(Alignment.TopEnd).padding(end = w * 0.06f, top = if (small) h * 0.4f else if (narrow) h * 0.24f else h * 0.1f)
                .size(w * (if (small) 0.4f else 0.46f), vh.dp)
        ) { gauge(t.gauge, v, t.hist?.let { hist[it] } ?: emptyList(), col) }
        Column(Modifier.align(Alignment.BottomStart).padding(start = w * 0.08f, bottom = h * 0.1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(fmtTile(t, v), color = if (warn) PAmber else PText, fontSize = fs.sp, fontWeight = FontWeight.Light, maxLines = 1)
                Spacer(Modifier.width(8.dp))
                Text(t.unit, color = Color(0xFF9AA6B4), fontSize = (fs * 0.42f).sp, modifier = Modifier.padding(bottom = (fs * 0.12f).dp))
            }
            if (!small) Text(sub, color = if (warn) PAmber else PSub, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Kontrola vozu, Chybové kódy, Monitory
// ---------------------------------------------------------------------------------------------

private enum class ChkLv { OK, WARN, BAD, NONE }

private fun ChkLv.color(): Color = when (this) { ChkLv.OK -> POk; ChkLv.WARN -> PAmber; ChkLv.BAD -> PBad; ChkLv.NONE -> POff }

@Composable
private fun PrimaryButton(text: String, enabled: Boolean, modifier: Modifier, dark: Boolean = false, fontSize: Float = 17f, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.shadow(8.dp, shape, ambientColor = Color.Black, spotColor = Color.Black).clip(shape)
            .background(if (dark) Brush.verticalGradient(listOf(Color(0xFF16243A), Color(0xFF0E1828))) else Brush.verticalGradient(listOf(Color(0xFF5B8FF0), Color(0xFF3C6FD6))))
            .then(if (dark) Modifier.border(1.5.dp, Color(0xFF2F5DA8), shape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (dark) Color(0xFFCFE0FF) else Color.White, fontSize = fontSize.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

private fun diag(context: Context) {
    if (!Obd.requestDiag("read")) toast(context, "OBD adaptér není připojený")
}

/** Malé kulaté tlačítko v záhlaví (obnovit, hledat). */
@Composable
private fun RoundIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, size: Dp, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(0xFF0E1828)).border(1.5.dp, Color(0xFF2F5DA8), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = Color(0xFFCFE0FF), modifier = Modifier.size(size * 0.58f)) }
}

private fun cl(v: Float, a: Float, b: Float) = v.coerceIn(a, b)

/*
 * 3.0.4 (Kuba 19. 12.): Kontrola vozu a Chybové kódy se rozvrhnou podle skutečné velikosti widgetu.
 * Písmo a řádky se počítají z výšky; při malé výšce je řádek jednořádkový („Motor · Chladivo 88 °C“)
 * a tlačítko „Zkontrolovat znovu“ je malé kulaté v záhlaví. Stejně v sandboxu (navrh-widgety/js/obd.js).
 */
@Composable
fun CarCheckWidget(modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val o by Obd.live.collectAsState()
    val car by CarRepo.state.collectAsState()
    val dtc by Dtc.state.collectAsState()
    val labels by WarningLabels.labels.collectAsState()
    val v = car.volts ?: o.volts
    val codes = dtc.codes ?: emptyList()
    val cool = o.coolantC?.let { "$it °C" } ?: "–"
    val rows = listOf(
        when {
            !o.connected -> Triple("Motor", "OBD odpojeno", ChkLv.NONE)
            codes.isNotEmpty() -> Triple("Motor", "Chladivo $cool · kódy: ${codes.joinToString()}", ChkLv.WARN)
            (o.coolantC ?: 0) >= 108 -> Triple("Motor", "Přehřátí: $cool", ChkLv.BAD)
            o.coolantC == null && o.rpm == null -> Triple("Motor", "bez dat z auta", ChkLv.NONE)
            else -> Triple("Motor", "Chladivo $cool · ${if (dtc.codes == null) "kódy nenačteny" else "bez závad"}", ChkLv.OK)
        },
        when {
            v == null -> Triple("Dobíjení", "bez dat", ChkLv.NONE)
            v < 12.2 -> Triple("Dobíjení", "${decimal(v)} V – slabé (běžně 13,5–14,6 V)", ChkLv.WARN)
            v > 14.8 -> Triple("Dobíjení", "${decimal(v)} V – přebíjení (běžně 13,5–14,6 V)", ChkLv.WARN)
            else -> Triple("Dobíjení", "Napětí ${decimal(v)} V", ChkLv.OK)
        },
        run {
            val d = car.doors
            if (!car.linked || d == null) Triple("Dveře a víka", "bez dat z auta", ChkLv.NONE)
            else {
                val open = DoorNames.filter { (k, _) -> when (k) { "frontLeft" -> d.frontLeft; "frontRight" -> d.frontRight; "rearLeft" -> d.rearLeft; "rearRight" -> d.rearRight; "tailgate" -> d.tailgate; else -> d.bonnet } }.map { it.second }
                if (open.isEmpty()) Triple("Dveře a víka", "Vše zavřeno", ChkLv.OK) else Triple("Dveře a víka", "Otevřeno: ${open.joinToString()}", ChkLv.WARN)
            }
        },
        when {
            !car.linked -> Triple("Výstrahy", "bez dat z auta", ChkLv.NONE)
            car.warnings.isEmpty() -> Triple("Výstrahy", "Žádné", ChkLv.OK)
            else -> Triple("Výstrahy", car.warnings.joinToString { labels[it] ?: "výstraha $it" }, ChkLv.BAD)
        }
    )
    val bad = rows.count { it.third == ChkLv.WARN || it.third == ChkLv.BAD }
    val known = rows.count { it.third != ChkLv.NONE }
    val busy = dtc.busy != null
    BoxWithConstraints(modifier.obdCard()) {
        val W = maxWidth.value; val H = maxHeight.value
        val pad = cl(minOf(W, H) * 0.06f, 8f, 20f); val capFs = cl(H * 0.05f, 11f, 13f); val headH = cl(H * 0.11f, 26f, 42f)
        val bigBtn = H >= 300f; val btnH = if (bigBtn) cl(H * 0.12f, 40f, 54f) else 0f
        val rh = (H - 2 * pad - headH - (if (bigBtn) btnH + 8f else 0f)) / 4f
        val two = rh >= 46f
        val tFs = if (two) cl(rh * 0.36f, 14f, 20f) else cl(rh * 0.5f, 11f, 17f)
        val dFs = if (two) cl(rh * 0.28f, 12f, 15f) else tFs * 0.9f
        val dot = cl(rh * 0.22f, 7f, 12f)
        Column(Modifier.fillMaxSize().padding(pad.dp)) {
            Row(Modifier.fillMaxWidth().height(headH.dp), verticalAlignment = Alignment.CenterVertically) {
                PCaption("Kontrola vozu", Modifier.weight(1f), capFs)
                val summary = when {
                    busy -> "Kontroluji…"
                    bad > 0 -> "Upozornění: $bad"
                    known == 0 -> "Není co hodnotit"
                    known < rows.size -> "Ověřeno $known ze ${rows.size}"
                    else -> "Vše v pořádku"
                }
                Text(summary, color = if (bad > 0) PAmber else if (known < rows.size) PSub else POk, fontSize = (capFs + 1).sp, maxLines = 1)
                if (!bigBtn) {
                    Spacer(Modifier.width(8.dp))
                    RoundIconButton(Icons.Filled.Refresh, "Zkontrolovat znovu", (headH * 0.95f).dp, !preview && !busy) { diag(context) }
                }
            }
            for ((title, text, lv) in rows) {
                val dc = if (lv == ChkLv.OK || lv == ChkLv.NONE) PSub else lv.color()
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
                Row(Modifier.fillMaxWidth().height((rh - 1f).coerceAtLeast(1f).dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(dot.dp).shadow(4.dp, CircleShape, ambientColor = lv.color(), spotColor = lv.color()).clip(CircleShape).background(lv.color()))
                    Spacer(Modifier.width(cl(rh * 0.25f, 8f, 14f).dp))
                    if (two) Column(Modifier.weight(1f)) {
                        Text(title, color = PText, fontSize = tFs.sp, lineHeight = (tFs * 1.2f).sp, maxLines = 1)
                        Text(text, color = dc, fontSize = dFs.sp, lineHeight = (dFs * 1.25f).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else Row(Modifier.weight(1f)) {
                        Text(title, color = PText, fontSize = tFs.sp, maxLines = 1)
                        Text(" · $text", color = dc, fontSize = dFs.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (bigBtn) PrimaryButton(if (busy) "Kontroluji…" else "Zkontrolovat znovu", !preview && !busy,
                Modifier.padding(top = 8.dp).fillMaxWidth().height(btnH.dp), fontSize = cl(btnH * 0.34f, 14f, 17f)) { diag(context) }
        }
    }
}

private fun kodu(n: Int) = when (n) { 1 -> "kód"; in 2..4 -> "kódy"; else -> "kódů" }

@Composable
fun DtcWidget(modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val o by Obd.live.collectAsState()
    val dtc by Dtc.state.collectAsState()
    var search by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val codes = dtc.codes
    val n = codes?.size
    val busy = dtc.busy != null
    BoxWithConstraints(modifier.obdCard()) {
        val W = maxWidth.value; val H = maxHeight.value
        val pad = cl(minOf(W, H) * 0.06f, 8f, 20f); val capFs = cl(H * 0.05f, 11f, 13f); val headH = cl(H * 0.13f, 28f, 42f)
        val btnH = cl(H * 0.15f, 30f, 48f); val numFs = cl(H * 0.14f, 22f, 40f); val lineFs = cl(H * 0.055f, 12f, 16f)
        val listH = H - 2 * pad - headH - numFs * 1.3f - btnH - 8f
        val lines = maxOf(0, (listH / (lineFs * 1.45f)).toInt())
        val msg = dtc.message ?: when { codes == null -> if (o.connected) "Klepni na Načíst" else "Připoj OBD adaptér"; n == 0 -> "Bez závad"; else -> null }
        Column(Modifier.fillMaxSize().padding(pad.dp)) {
            Row(Modifier.fillMaxWidth().height(headH.dp), verticalAlignment = Alignment.CenterVertically) {
                PCaption("Chybové kódy", Modifier.weight(1f), capFs)
                if (dtc.at > 0 && W >= 300f) { Text(timeOf(dtc.at), color = PSub, fontSize = (capFs + 1).sp, maxLines = 1); Spacer(Modifier.width(8.dp)) }
                RoundIconButton(Icons.Filled.Search, "Databáze kódů", (headH * 0.95f).dp, !preview) { search = true }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(n?.toString() ?: "–", color = when { n == null -> PSub; n == 0 -> POk; else -> PAmber }, fontSize = numFs.sp, lineHeight = (numFs * 1.1f).sp, fontWeight = FontWeight.Light, maxLines = 1)
                Spacer(Modifier.width(10.dp))
                Text(
                    when { dtc.busy == "read" -> "načítám…"; dtc.busy == "clear" -> "mažu…"; n == null -> "nenačteno"; else -> kodu(n) },
                    color = PSub, fontSize = (numFs * 0.45f).sp, maxLines = 1, modifier = Modifier.padding(bottom = (numFs * 0.12f).dp)
                )
            }
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                if (lines >= 1) {
                    if (msg != null) Text(msg, color = PSub, fontSize = lineFs.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    else for (c in codes.orEmpty().take(lines)) Row {
                        Text(c, color = PAmber, fontSize = lineFs.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Spacer(Modifier.width(8.dp))
                        Text(Dtc.text(c), color = PText, fontSize = lineFs.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(cl(W * 0.03f, 8f, 12f).dp)) {
                val bf = cl(btnH * 0.36f, 13f, 17f)
                PrimaryButton("Načíst", !preview && !busy, Modifier.weight(1f).height(btnH.dp), fontSize = bf) { diag(context) }
                PrimaryButton("Vymazat", !preview && !busy, Modifier.weight(1f).height(btnH.dp), dark = true, fontSize = bf) {
                    if (!o.connected) toast(context, "OBD adaptér není připojený") else confirm = true
                }
            }
        }
    }
    if (search) DtcSearchDialog { search = false }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Vymazat chybové kódy?") },
        text = { Text("Vymaže kódy a zhasne kontrolku motoru. Zároveň se vynulují monitory emisí – před STK je pak potřeba pár dní jezdit. Mazej jen při vypnutém motoru a zapnutém zapalování.") },
        confirmButton = { TextButton(onClick = { confirm = false; Obd.requestDiag("clear") }) { Text("Vymazat") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Zrušit") } }
    )
}

private fun timeOf(ms: Long): String = java.text.SimpleDateFormat("H:mm", java.util.Locale("cs")).format(java.util.Date(ms))

/** Databáze chybových kódů s hledáním (widget Chybové kódy a Nastavení › Diagnostika). */
@Composable
fun DtcSearchDialog(onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val hits = remember(q) { Dtc.search(q) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Databáze chybových kódů") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, label = { Text("Kód nebo slovo, např. P0401 nebo turbo") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    if (hits.isEmpty()) Text("Nic nenalezeno.", color = PSub)
                    for ((k, t) in hits) Row(Modifier.padding(vertical = 6.dp)) {
                        Text(k, color = PAmber, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(64.dp))
                        Text(t)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Obecné kódy podle normy SAE J2012. Kódy výrobce (P1xxx) popisuje jen diagnostika PSA.", fontSize = 12.sp, color = PSub)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Zavřít") } }
    )
}

@Composable
fun MonitorsWidget(modifier: Modifier, preview: Boolean) { ObdZoom { MonitorsWidgetBody(modifier, preview) } }

@Composable
private fun MonitorsWidgetBody(modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val o by Obd.live.collectAsState()
    val dtc by Dtc.state.collectAsState()
    val mons = dtc.monitors
    val codes = dtc.codes ?: emptyList()
    BoxWithConstraints(modifier.obdCard().then(if (preview) Modifier else Modifier.clickable { diag(context) })) {
        val showCode = codes.isNotEmpty() && maxHeight > 140.dp
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PCaption("Monitory", Modifier.weight(1f))
                val mil = dtc.mil
                if (mil != null) Text(if (mil) "Kontrolka motoru svítí" else "Kontrolka motoru nesvítí", color = if (mil) PAmber else POk, fontSize = 15.sp)
            }
            when {
                mons.isEmpty() -> Text(if (o.connected) "Klepni pro načtení monitorů" else "OBD odpojeno", color = PSub, fontSize = 15.sp)
                else -> for (row in mons.chunked(3)) Row(Modifier.fillMaxWidth()) {
                    for ((name, st) in row) Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        val c = when (st) { MonState.OK -> POk; MonState.WAIT -> PAmber; MonState.NONE -> POff }
                        Box(Modifier.size(9.dp).clip(CircleShape).background(c))
                        Spacer(Modifier.width(8.dp))
                        Text(name, color = if (st == MonState.NONE) PSub else Color(0xFFD5DCE4), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (showCode) {
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.05f)).padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Text(codes[0], color = PAmber, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Text(Dtc.text(codes[0]), color = PText, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
