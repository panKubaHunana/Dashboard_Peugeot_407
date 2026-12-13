package cz.kuba.dash407.home

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.R
import cz.kuba.dash407.car.CarRepo
import cz.kuba.dash407.car.Dtc
import cz.kuba.dash407.car.MonState
import cz.kuba.dash407.car.Obd
import cz.kuba.dash407.car.ObdHistory
import cz.kuba.dash407.car.ObdLive
import cz.kuba.dash407.car.WarningLabels
import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.data.Opts
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.nav.MapyWindow
import cz.kuba.dash407.ui.LocalLook
import cz.kuba.dash407.ui.decimal
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// =============================================================================================
// 4.0 – připomínky 13. 12. 2026: prémiové widgety bez rámečků (stín, lesk, lehký 3D efekt)
// =============================================================================================

private val PText = Color(0xFFEEF2F6)
private val PCap = Color(0xFFB8C2CE)
private val PSub = Color(0xFF8D99A7)
private val PBlue = Color(0xFF6FA3E6)
private val PAmber = Color(0xFFF0904A)
private val POk = Color(0xFF34D06B)
private val PBad = Color(0xFFFF5A4E)
private val POff = Color(0xFF5D6773)
private val DotBlue = Color(0xFF4C8DFF)

/** Prémiová karta: tmavý přechod, stín pod kartou a jemný lesk vlevo nahoře, bez rámečku. */
@Composable
fun Modifier.premium(shape: Shape? = null, top: Color = Color(0xE6202731), bottom: Color = Color(0xED0E1218)): Modifier {
    val s = shape ?: RoundedCornerShape(LocalLook.current.corner)
    if (cz.kuba.dash407.ui.LocalBare.current) return this.fillMaxSize()
    return this.fillMaxSize()
        .shadow(14.dp, s, ambientColor = Color.Black, spotColor = Color.Black)
        .clip(s)
        .background(Brush.verticalGradient(listOf(top, bottom)))
        .drawWithContent {
            drawContent()
            drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent), start = Offset.Zero, end = Offset(size.width * 0.45f, size.height * 0.45f)))
            drawLine(Color.White.copy(alpha = 0.10f), Offset(size.width * 0.06f, 0.8f), Offset(size.width * 0.94f, 0.8f), 1.2f)
        }
}

@Composable
private fun PCaption(text: String, modifier: Modifier = Modifier, size: Float = 13f) =
    Text(text.uppercase(), color = PCap, fontSize = size.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = modifier)

// ---------------------------------------------------------------------------------------------
// Rychloměr (obrázek 3712): velké číslo se září, podtržení v barvě typu silnice, značka limitu
// ---------------------------------------------------------------------------------------------

@Composable
fun SpeedPremium(modifier: Modifier, preview: Boolean) {
    val d = rememberSpeedData()
    val car by CarRepo.state.collectAsState()
    val zone = rememberSpeedColor(d.speed, Color(0xFFE8B931))
    val shape = RoundedCornerShape(LocalLook.current.corner)
    BoxWithConstraints(
        modifier.premium(shape, Color(0xEB343C48), Color(0xF21A1F27))
            .then(if (preview) Modifier else Modifier.clickable { UiBus.open(Panel.CAR) })
    ) {
        val w = maxWidth; val h = maxHeight
        val fs = minOf(h.value * (if (h >= 200.dp) 0.34f else 0.5f), w.value * 0.34f, 150f)
        if (!cz.kuba.dash407.ui.LocalBare.current) Canvas(Modifier.fillMaxSize()) {
            // jemná mřížka
            val step = size.width / 12f
            var x = step
            while (x < size.width) { drawLine(Color.White.copy(alpha = 0.035f), Offset(x, 0f), Offset(x, size.height), 1f); x += step }
            var y = step
            while (y < size.height) { drawLine(Color.White.copy(alpha = 0.035f), Offset(0f, y), Offset(size.width, y), 1f); y += step }
            // modré rohy
            val br = size.minDimension * 0.09f; val m = 16.dp.toPx(); val sw = 3.dp.toPx()
            val c = Color(0xFF6D9EEB)
            val tl = Path().apply { moveTo(m, m + br); lineTo(m, m); lineTo(m + br, m) }
            val brp = Path().apply { moveTo(size.width - m, size.height - m - br); lineTo(size.width - m, size.height - m); lineTo(size.width - m - br, size.height - m) }
            drawPath(tl, c, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(brp, c, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val txt = d.speed?.toString() ?: "–"
        val bars = h >= 200.dp
        Column(Modifier.align(Alignment.CenterStart).offset(y = if (bars) -(h * 0.2f) else 0.dp).padding(start = w * 0.07f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    txt, color = Color.White, fontSize = fs.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    style = TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.White.copy(alpha = 0.45f), Offset.Zero, fs * 0.25f))
                )
            }
            Box(
                Modifier.width((fs * 0.55f * txt.length).dp).height(maxOf(3f, fs * 0.04f).dp)
                    .shadow(6.dp, RoundedCornerShape(3.dp), ambientColor = zone, spotColor = zone)
                    .clip(RoundedCornerShape(3.dp)).background(zone)
            )
        }
        val lim = d.limit
        if (lim != null) {
            val sign = (minOf(w.value, h.value) * 0.24f).coerceIn(40f, 86f)
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = h * 0.08f, end = w * 0.07f).size(sign.dp)
                    .shadow(8.dp, CircleShape).clip(CircleShape).background(Color.White)
                    .border((sign * 0.11f).dp, Color(0xFFD3382F), CircleShape),
                contentAlignment = Alignment.Center
            ) { Text(lim.toString(), color = Color(0xFF111111), fontSize = (sign * 0.4f).sp, fontWeight = FontWeight.Bold) }
        }
        if (bars) {
            // 4.3: údaje Palubního počítače – Trip 1 a Trip 2 vedle sebe, okamžitá spotřeba dole.
            val fs2 = (h.value * 0.055f).coerceIn(11f, 17f)
            val t1 = car.trip1
            val t2 = car.trip2
            val standing = (d.speed ?: 0) == 0
            val inst = car.instantL100?.let { decimal(it) + " l/100" } ?: "–"
            val cap = Color(0xFFC9D1DA)
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = w * 0.08f, end = w * 0.08f, bottom = h * 0.07f),
                verticalArrangement = Arrangement.spacedBy(h * 0.022f)
            ) {
                @Composable
                fun Line(label: String, a: String, b: String, bold: Boolean = false) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Text(label, color = cap, fontSize = fs2.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (fs2 * 0.06f).sp, modifier = Modifier.weight(1.2f), maxLines = 1)
                        Text(a, color = if (bold) Color(0xFF3FD0C9) else Color.White, fontSize = (fs2 * 1.15f).sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(b, color = if (bold) Color(0xFF7AA6FF) else Color.White, fontSize = (fs2 * 1.15f).sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f), maxLines = 1)
                    }
                }
                Line("", "TRIP 1", "TRIP 2", bold = true)
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
                Line("VZDÁLENOST", t1?.distanceKm?.let { "$it km" } ?: "–", t2?.distanceKm?.let { "$it km" } ?: "–")
                Line("PRŮMĚR", t1?.avgL100?.let { decimal(it) + " l/100" } ?: "–", t2?.avgL100?.let { decimal(it) + " l/100" } ?: "–")
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text("OKAMŽITÁ", color = cap, fontSize = fs2.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (fs2 * 0.06f).sp, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(if (standing) "stojí" else inst, color = Color.White, fontSize = (fs2 * 1.15f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SpeedBar(label: String, value: String, frac: Float, colors: List<Color>, fs: Float, bh: Dp) {
    val barH = maxOf(bh, 4.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(barH)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(label, color = Color(0xFFC9D1DA), fontSize = fs.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (fs * 0.06f).sp, modifier = Modifier.weight(1f), maxLines = 1)
            Text(value, color = Color.White, fontSize = (fs * 1.15f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().height(barH).clip(RoundedCornerShape(barH)).background(Color.White.copy(alpha = 0.12f))) {
            Box(
                Modifier.fillMaxWidth(maxOf(frac, 0.03f)).fillMaxHeight()
                    .clip(RoundedCornerShape(barH)).background(Brush.horizontalGradient(colors))
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Stav vozu (obrázek 3711): auto shora s modrými body dveří, ruční brzda a světla
// ---------------------------------------------------------------------------------------------

private val DoorNames = listOf("frontLeft" to "levé přední dveře", "frontRight" to "pravé přední dveře", "rearLeft" to "levé zadní dveře", "rearRight" to "pravé zadní dveře", "tailgate" to "víko kufru", "bonnet" to "kapota")

@Composable
fun CarPremium(modifier: Modifier, preview: Boolean) {
    // Připomínky 13. 12.: jen model vozu, u každých dveří jemná záře – zelená zavřeno, červená otevřeno.
    val car by CarRepo.state.collectAsState()
    val d = if (car.linked) car.doors else null
    BoxWithConstraints(modifier.premium().then(if (preview) Modifier else Modifier.clickable { UiBus.open(Panel.CAR) })) {
        val h = maxHeight
        val ih = h * 0.9f
        val iw = ih * (439f / 973f)
        val spots = listOf(
            Triple(d?.frontLeft, 0.03f, 0.39f), Triple(d?.frontRight, 0.97f, 0.39f),
            Triple(d?.rearLeft, 0.03f, 0.61f), Triple(d?.rearRight, 0.97f, 0.61f), Triple(d?.tailgate, 0.5f, 0.91f)
        )
        @Composable
        fun Glow(blend: Boolean) = Canvas(
            Modifier.fillMaxSize().then(if (blend) Modifier.graphicsLayer { alpha = 0.6f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen } else Modifier)
        ) {
            val cw = iw.toPx(); val chh = ih.toPx()
            val left = (size.width - cw) / 2f; val top = (size.height - chh) / 2f
            val g = (cw * 0.42f).coerceIn(30.dp.toPx(), 90.dp.toPx())
            for ((open, fx, fy) in spots) {
                val (col, a) = when (open) { null -> Color(0xFF8C96A5) to 0.25f; true -> Color(0xFFFF463C) to 0.85f; false -> Color(0xFF34D06B) to 0.55f }
                val o = Offset(left + cw * fx, top + chh * fy)
                val r = if (fy > 0.8f) g * 0.6f else g * 0.62f
                drawCircle(
                    Brush.radialGradient(listOf(col.copy(alpha = a), col.copy(alpha = a * 0.35f), col.copy(alpha = 0f)), center = o, radius = r),
                    radius = r, center = o, blendMode = if (blend) androidx.compose.ui.graphics.BlendMode.Screen else androidx.compose.ui.graphics.BlendMode.SrcOver
                )
            }
        }
        Glow(false)
        Image(
            painterResource(R.drawable.car_407sw), "Peugeot 407 SW shora",
            Modifier.align(Alignment.Center).size(iw, ih), contentScale = ContentScale.FillBounds
        )
        Glow(true)
    }
}

// ---------------------------------------------------------------------------------------------
// Rychlá navigace (obrázek 3708): Domů | Práce, volitelně další dva cíle; Mapy.com v plovoucím okně
// ---------------------------------------------------------------------------------------------

private data class NavTarget(val name: String, val icon: String, val address: String)

@Composable
private fun rememberNavTargets(): List<NavTarget> {
    val home by Prefs.homeAddress.collectAsState()
    val work by Prefs.workAddress.collectAsState()
    val n1 by Opts.nav1Name.flow.collectAsState()
    val n2 by Opts.nav2Name.flow.collectAsState()
    val t3 by Opts.nav3.flow.collectAsState()
    val t4 by Opts.nav4.flow.collectAsState()
    fun parse(s: String, defName: String, defIcon: String): NavTarget {
        val p = s.split('|')
        return NavTarget(p.getOrNull(0)?.ifBlank { defName } ?: defName, p.getOrNull(1) ?: defIcon, p.getOrNull(2) ?: "")
    }
    return listOf(NavTarget(n1, "home", home), NavTarget(n2, "work", work), parse(t3, "Cíl 3", "fuel"), parse(t4, "Cíl 4", "park"))
}

private fun DrawScope.navIcon(kind: String, s: Float) {
    scale(s / 24f, s / 24f, pivot = Offset.Zero) {
        val sw = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            "home" -> drawPath(Path().apply { moveTo(4f, 11f); lineTo(12f, 4f); lineTo(20f, 11f); lineTo(20f, 20f); lineTo(15f, 20f); lineTo(15f, 14f); lineTo(9f, 14f); lineTo(9f, 20f); lineTo(4f, 20f); close() }, Color(0xFF4CC46B), style = sw)
            "work" -> {
                drawRoundRect(Color(0xFF5AA8E6), Offset(3f, 7f), Size(18f, 13f), CornerRadius(2f), style = sw)
                drawPath(Path().apply { moveTo(9f, 7f); lineTo(9f, 5f); lineTo(15f, 5f); lineTo(15f, 7f) }, Color(0xFF5AA8E6), style = sw)
            }
            "fuel" -> {
                val c = Color(0xFFE0B23C)
                drawPath(Path().apply { moveTo(5f, 20f); lineTo(5f, 5f); lineTo(14f, 5f); lineTo(14f, 20f); moveTo(4f, 20f); lineTo(15f, 20f); moveTo(5f, 10f); lineTo(14f, 10f); moveTo(14f, 9f); lineTo(16f, 9f); lineTo(18f, 11f); lineTo(18f, 17f); moveTo(18f, 11f); lineTo(21f, 9f) }, c, style = sw)
            }
            "park" -> {
                val c = Color(0xFF9B7BEA)
                drawRoundRect(c, Offset(4f, 4f), Size(16f, 16f), CornerRadius(3f), style = sw)
                drawPath(Path().apply { moveTo(10f, 16f); lineTo(10f, 8f); lineTo(13f, 8f); cubicTo(16.3f, 8f, 16.3f, 13f, 13f, 13f); lineTo(10f, 13f) }, c, style = sw)
            }
            else -> drawPath(Path().apply { moveTo(12f, 4f); lineTo(14.4f, 9f); lineTo(20f, 9.6f); lineTo(15.8f, 13.4f); lineTo(17f, 19f); lineTo(12f, 16.3f); lineTo(7f, 19f); lineTo(8.2f, 13.4f); lineTo(4f, 9.6f); lineTo(9.6f, 9f); close() }, Color(0xFFE86A8A), style = sw)
        }
    }
}

@Composable
fun QuickNavWidget(four: Boolean, modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val targets = rememberNavTargets()
    var edit by remember { mutableStateOf<Int?>(null) }
    val list = targets.take(if (four) 4 else 2)
    val shape = RoundedCornerShape(18.dp)
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in list.withIndex().map { it.index to it.value }.chunked(2)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((i, t) in row) {
                    Row(
                        Modifier.weight(1f).fillMaxHeight()
                            .premium(shape, Color(0xEB28303A), Color(0xF0161B22))
                            .combinedClickable(enabled = !preview, onClick = {
                                if (t.address.isBlank()) { edit = i; toast(context, "Zadej adresu cíle ${t.name}") }
                                else MapyWindow.navigate(context, t.address)
                            }, onLongClick = { edit = i })
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Canvas(Modifier.size(30.dp)) { navIcon(t.icon, size.minDimension) }
                        Spacer(Modifier.width(14.dp))
                        Text(t.name, color = Color(0xFFE6EBF1), fontSize = if (four) 19.sp else 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    edit?.let { i -> NavTargetDialog(i, targets[i]) { edit = null } }
}

@Composable
private fun NavTargetDialog(i: Int, t: NavTarget, onClose: () -> Unit) {
    var name by remember { mutableStateOf(t.name) }
    var addr by remember { mutableStateOf(t.address) }
    var icon by remember { mutableStateOf(t.icon) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Cíl navigace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(20) }, singleLine = true, label = { Text("Název") })
                OutlinedTextField(addr, { addr = it }, singleLine = true, label = { Text("Adresa nebo hledání (např. čerpací stanice)") })
                if (i >= 2) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (k in listOf("fuel", "park", "star", "home", "work")) {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (icon == k) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
                                .clickable { icon = k },
                            contentAlignment = Alignment.Center
                        ) { Canvas(Modifier.size(26.dp)) { navIcon(k, size.minDimension) } }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = name.trim().ifBlank { t.name }
                when (i) {
                    0 -> { Opts.nav1Name.set(n); Prefs.setHomeAddress(addr.trim()) }
                    1 -> { Opts.nav2Name.set(n); Prefs.setWorkAddress(addr.trim()) }
                    2 -> Opts.nav3.set("$n|$icon|${addr.trim()}")
                    else -> Opts.nav4.set("$n|$icon|${addr.trim()}")
                }
                onClose()
            }) { Text("Uložit") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Zrušit") } }
    )
}

// ---------------------------------------------------------------------------------------------
// Dok: pět tlačítek v jednom pruhu (Telefon, YouTube Music, Navigace, Počasí, Hlasový asistent)
// ---------------------------------------------------------------------------------------------

private fun DrawScope.micIcon(side: Float, center: Offset) {
    translate(center.x - side / 2f, center.y - side / 2f) {
        scale(side / 100f, side / 100f, pivot = Offset.Zero) {
            drawCircle(Brush.linearGradient(listOf(Color(0xFF7B5CFF), Color(0xFF3D7BFF), Color(0xFF1EC8E0)), Offset.Zero, Offset(100f, 100f)), 50f, Offset(50f, 50f))
            drawRoundRect(Color.White, Offset(40f, 22f), Size(20f, 36f), CornerRadius(10f))
            val st = Stroke(5f, cap = StrokeCap.Round)
            drawArc(Color.White, 0f, 180f, false, Offset(30f, 28f), Size(40f, 40f), style = st)
            drawLine(Color.White, Offset(50f, 68f), Offset(50f, 78f), 5f, StrokeCap.Round)
            drawLine(Color.White, Offset(38f, 80f), Offset(62f, 80f), 5f, StrokeCap.Round)
        }
    }
}

/** Spustí hlasového asistenta rádia (Google); bez něj hlasové hledání. */
fun startVoiceAssistant(context: Context) {
    val intents = listOf(
        Intent(Intent.ACTION_VOICE_COMMAND),
        Intent("android.intent.action.ASSIST"),
        Intent(android.speech.RecognizerIntent.ACTION_WEB_SEARCH)
    )
    for (i in intents) {
        try {
            context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: Exception) { }
    }
    toast(context, "Hlasový asistent není v rádiu nainstalovaný")
}

@Composable
fun DockBarWidget(modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val navOn by MapyWindow.on
    BoxWithConstraints(modifier.fillMaxSize()) {
        val side = minOf(maxHeight * 0.86f, maxWidth / 6f * 0.74f)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            for (k in 0 until 6) {
                val shape: Shape = CircleShape
                val open = when (k) {
                    0 -> UiBus.float == FloatWin.PHONE
                    1 -> UiBus.float == FloatWin.MUSIC
                    2 -> navOn
                    3 -> UiBus.float == FloatWin.WEATHER
                    5 -> UiBus.float == FloatWin.REPORT
                    else -> false
                }
                Box(
                    Modifier.size(side)
                        .shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(shape)
                        .combinedClickable(enabled = !preview, onClick = {
                            when (k) {
                                0 -> UiBus.float = if (open) null else FloatWin.PHONE
                                1 -> UiBus.float = if (open) null else FloatWin.MUSIC
                                2 -> { UiBus.float = null; MapyWindow.on.value = true; MapyWindow.open(context, MapyWindow.defaultBounds(context)) }
                                3 -> UiBus.float = if (open) null else FloatWin.WEATHER
                                5 -> UiBus.float = if (open) null else FloatWin.REPORT
                                else -> { UiBus.float = null; openGemini(context) }
                            }
                        }, onLongClick = {
                            if (k == 2 && navOn) { MapyWindow.on.value = false; MapyWindow.hide(context); toast(context, "Navigace v okně vypnutá") }
                        })
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val s = size.minDimension
                        glossyDockButton(k, s, center)
                        if (open) drawCircle(Color.White.copy(alpha = 0.9f), s / 2f - 1.5.dp.toPx(), style = Stroke(3.dp.toPx()))
                    }
                }
            }
        }
    }
}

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
            val src = if (hist.size >= 3) hist else if (g == Gauge.WAVE) List(24) { sin(it * 1.3).toFloat() } else emptyList()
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
    BoxWithConstraints(modifier.premium().then(if (preview) Modifier else Modifier.clickable { UiBus.open(Panel.OBD) })) {
        val w = maxWidth; val h = maxHeight
        val small = h < 130.dp
        val fs = minOf(h.value * (if (small) 0.36f else 0.32f), w.value * 0.2f).coerceIn(22f, 72f)
        val vh = (h.value * (if (small) 0.22f else 0.3f)).coerceIn(18f, 70f)
        PCaption(t.title, Modifier.padding(start = w * 0.08f, top = h * 0.1f))
        Canvas(
            Modifier.align(Alignment.TopEnd).padding(end = w * 0.06f, top = if (small) h * 0.4f else h * 0.1f)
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
// Spotřeba | Dojezd (proužek)
// ---------------------------------------------------------------------------------------------

@Composable
fun EconWidget(modifier: Modifier, preview: Boolean) {
    val car by CarRepo.state.collectAsState()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val h = maxHeight; val w = maxWidth
        val fs = minOf(h.value * 0.42f, w.value * 0.1f).coerceIn(14f, 40f)
        Row(
            Modifier.premium(RoundedCornerShape(minOf(LocalLook.current.corner, h / 2)))
                .then(if (preview) Modifier else Modifier.clickable { UiBus.open(Panel.CAR) }),
            verticalAlignment = Alignment.CenterVertically
        ) {
            @Composable
            fun RowScope.Half(label: String, value: String, unit: String, warn: Boolean) {
                Column(Modifier.weight(1f).padding(horizontal = w * 0.04f)) {
                    PCaption(label, size = (fs * 0.42f).coerceIn(9f, 13f))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(value, color = if (warn) PAmber else PText, fontSize = fs.sp, fontWeight = FontWeight.Light, maxLines = 1)
                        Spacer(Modifier.width(4.dp))
                        Text(unit, color = Color(0xFF9AA6B4), fontSize = (fs * 0.45f).sp, maxLines = 1, modifier = Modifier.padding(bottom = (fs * 0.12f).dp))
                    }
                }
            }
            val inst = car.instantL100
            val range = car.rangeKm
            Half("Spotřeba", inst?.let { decimal(it) } ?: "–", "l/100", inst != null && inst > 12f)
            Box(Modifier.width(1.dp).fillMaxHeight(0.6f).background(Color.White.copy(alpha = 0.12f)))
            Half("Dojezd", range?.toString() ?: "–", "km", range != null && range < 80)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Kontrola vozu, Chybové kódy, Monitory
// ---------------------------------------------------------------------------------------------

private enum class ChkLv { OK, WARN, BAD, NONE }

private fun ChkLv.color(): Color = when (this) { ChkLv.OK -> POk; ChkLv.WARN -> PAmber; ChkLv.BAD -> PBad; ChkLv.NONE -> POff }

@Composable
private fun PrimaryButton(text: String, enabled: Boolean, modifier: Modifier, dark: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.shadow(8.dp, shape, ambientColor = Color.Black, spotColor = Color.Black).clip(shape)
            .background(if (dark) Brush.verticalGradient(listOf(Color(0xFF16243A), Color(0xFF0E1828))) else Brush.verticalGradient(listOf(Color(0xFF5B8FF0), Color(0xFF3C6FD6))))
            .then(if (dark) Modifier.border(1.5.dp, Color(0xFF2F5DA8), shape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (dark) Color(0xFFCFE0FF) else Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium) }
}

private fun diag(context: Context) {
    if (!Obd.requestDiag("read")) toast(context, "OBD adaptér není připojený")
}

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
            codes.isNotEmpty() -> Triple("Motor", "Chladivo $cool · kódy závad: ${codes.joinToString()}", ChkLv.WARN)
            (o.coolantC ?: 0) >= 108 -> Triple("Motor", "Přehřátí: $cool", ChkLv.BAD)
            else -> Triple("Motor", "Chladivo $cool · ${if (dtc.codes == null) "kódy nenačteny" else "bez závad"}", ChkLv.OK)
        },
        when {
            v == null -> Triple("Dobíjení", "bez dat", ChkLv.NONE)
            v < 12.2 -> Triple("Dobíjení", "Napětí ${decimal(v)} V${o.rpm?.let { " při $it ot/min" } ?: ""} (běžně 13,5–14,6 V)", ChkLv.WARN)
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
    Column(modifier.premium().padding(horizontal = 20.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PCaption("Kontrola vozu", Modifier.weight(1f))
            Text(if (bad > 0) "Upozornění: $bad" else "Vše v pořádku", color = PSub, fontSize = 14.sp)
        }
        Spacer(Modifier.height(8.dp))
        for ((title, text, lv) in rows) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.07f)))
            Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).shadow(6.dp, CircleShape, ambientColor = lv.color(), spotColor = lv.color()).clip(CircleShape).background(lv.color()))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(title, color = PText, fontSize = 20.sp, maxLines = 1)
                    Text(text, color = if (lv == ChkLv.OK || lv == ChkLv.NONE) PSub else lv.color(), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        PrimaryButton(if (dtc.busy != null) "Kontroluji…" else "Zkontrolovat znovu", !preview && dtc.busy == null, Modifier.fillMaxWidth().height(54.dp).padding(top = 0.dp)) { diag(context) }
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
    BoxWithConstraints(modifier.premium()) {
        val tall = maxHeight > 260.dp
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PCaption("Chybové kódy", Modifier.weight(1f))
                if (dtc.at > 0) Text("načteno ${timeOf(dtc.at)}", color = PSub, fontSize = 14.sp)
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF0E1828)).border(1.5.dp, Color(0xFF2F5DA8), CircleShape)
                        .clickable(enabled = !preview) { search = true },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Search, "Databáze kódů", tint = Color(0xFFCFE0FF), modifier = Modifier.size(24.dp)) }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                val n = codes?.size
                Text(n?.toString() ?: "–", color = when { n == null -> PSub; n == 0 -> POk; else -> PAmber }, fontSize = 40.sp, fontWeight = FontWeight.Light)
                Spacer(Modifier.width(10.dp))
                Text(
                    when { dtc.busy == "read" -> "načítám…"; dtc.busy == "clear" -> "mažu…"; n == null -> "nenačteno"; else -> kodu(n) },
                    color = PSub, fontSize = 18.sp, modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when {
                    dtc.message != null -> Text(dtc.message ?: "", color = PSub, fontSize = 15.sp, maxLines = 2)
                    codes == null -> Text(if (o.connected) "Klepni na Načíst" else "Připoj OBD adaptér", color = PSub, fontSize = 15.sp)
                    else -> for (c in codes.take(if (tall) 3 else 2)) Row {
                        Text(c, color = PAmber, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(8.dp))
                        Text(Dtc.text(c), color = PText, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton("Načíst", !preview && dtc.busy == null, Modifier.weight(1f).height(48.dp)) { diag(context) }
                PrimaryButton("Vymazat", !preview && dtc.busy == null, Modifier.weight(1f).height(48.dp), dark = true) {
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
fun MonitorsWidget(modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val o by Obd.live.collectAsState()
    val dtc by Dtc.state.collectAsState()
    val mons = dtc.monitors
    val codes = dtc.codes ?: emptyList()
    BoxWithConstraints(modifier.premium().then(if (preview) Modifier else Modifier.clickable { diag(context) })) {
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


/** 4.3: poslední tlačítko doku – Google Gemini v plovoucím okně; bez Gemini (nebo bez oken) hlasový asistent. */
fun openGemini(context: Context) {
    val bounds = MapyWindow.defaultBounds(context)
    val tries = listOf("com.google.android.apps.bard", "com.google.android.googlequicksearchbox")
    for (pkg in tries) {
        if (context.packageManager.getLaunchIntentForPackage(pkg) != null && MapyWindow.openPackage(context, pkg, bounds)) return
    }
    startVoiceAssistant(context)
}

private val GlossColors = listOf(
    listOf(Color(0xFF3FE04B), Color(0xFF16A82C), Color(0xFF063D0C)),
    listOf(Color(0xFFE5393F), Color(0xFFB5141B), Color(0xFF2A0508)),
    listOf(Color(0xFFF4C51C), Color(0xFFC59A10), Color(0xFF4A3604)),
    listOf(Color(0xFFDC4A2C), Color(0xFF9E1E12), Color(0xFF2A0A06)),
    listOf(Color(0xFF3B50F0), Color(0xFF1B2FC0), Color(0xFF080F3D)),
    listOf(Color(0xFFB07BFF), Color(0xFF7A3FD6), Color(0xFF260F4A))
)

/** Lesklé kulaté tlačítko doku: kovový rám, barevný přechod, lesk nahoře a bílá ikona (telefon, hudba, mapa, počasí, Gemini). */
private fun DrawScope.glossyDockButton(k: Int, s: Float, c: Offset) {
    val r = s / 2f
    val cols = GlossColors[k]
    drawCircle(Brush.linearGradient(listOf(Color(0xFFE2E2E2), Color(0xFF6E6E6E), Color(0xFFC4C4C4)), Offset.Zero, Offset(s, s)), r, c)
    drawCircle(Color(0xFF3C3C3C), r * 0.93f, c)
    val ri = r * 0.89f
    drawCircle(Brush.verticalGradient(listOf(cols[0], cols[1], cols[2]), c.y - ri, c.y + ri), ri, c)
    val white = Color.White
    val u = ri
    when (k) {
        0 -> { // mobil
            drawRoundRect(white, Offset(c.x - 0.34f * u, c.y - 0.62f * u), Size(0.68f * u, 1.24f * u), androidx.compose.ui.geometry.CornerRadius(0.1f * u), style = Stroke(0.07f * u))
            drawRoundRect(white, Offset(c.x - 0.11f * u, c.y + 0.44f * u), Size(0.22f * u, 0.055f * u), androidx.compose.ui.geometry.CornerRadius(0.03f * u))
        }
        1 -> { // přehrávač
            drawCircle(white, 0.68f * u, c)
            drawCircle(cols[1], 0.52f * u, c, style = Stroke(0.05f * u))
            val t = Path().apply { moveTo(c.x - 0.14f * u, c.y - 0.24f * u); lineTo(c.x + 0.27f * u, c.y); lineTo(c.x - 0.14f * u, c.y + 0.24f * u); close() }
            drawPath(t, cols[1])
        }
        2 -> { // značka polohy
            val hc = Offset(c.x, c.y - 0.2f * u)
            drawCircle(white, 0.4f * u, hc)
            drawPath(Path().apply { moveTo(c.x - 0.36f * u, hc.y + 0.18f * u); lineTo(c.x + 0.36f * u, hc.y + 0.18f * u); lineTo(c.x, c.y + 0.42f * u); close() }, white)
            drawCircle(cols[1], 0.26f * u, hc, style = Stroke(0.05f * u))
            drawCircle(cols[1], 0.12f * u, hc, style = Stroke(0.05f * u))
            drawPath(Path().apply { moveTo(c.x - 0.5f * u, c.y + 0.66f * u); lineTo(c.x + 0.5f * u, c.y + 0.66f * u); lineTo(c.x + 0.3f * u, c.y + 0.44f * u); lineTo(c.x - 0.3f * u, c.y + 0.44f * u); close() }, white)
        }
        3 -> { // slunce, mrak a déšť
            val sc = Offset(c.x - 0.25f * u, c.y - 0.25f * u)
            drawCircle(white, 0.16f * u, sc)
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val dx = Math.cos(a).toFloat(); val dy = Math.sin(a).toFloat()
                drawLine(white, Offset(sc.x + dx * 0.24f * u, sc.y + dy * 0.24f * u), Offset(sc.x + dx * 0.34f * u, sc.y + dy * 0.34f * u), 0.045f * u, StrokeCap.Round)
            }
            drawCircle(white, 0.2f * u, Offset(c.x - 0.08f * u, c.y + 0.02f * u))
            drawCircle(white, 0.27f * u, Offset(c.x + 0.14f * u, c.y - 0.08f * u))
            drawCircle(white, 0.18f * u, Offset(c.x + 0.33f * u, c.y + 0.06f * u))
            drawRoundRect(white, Offset(c.x - 0.1f * u, c.y + 0.02f * u), Size(0.43f * u, 0.22f * u), androidx.compose.ui.geometry.CornerRadius(0.08f * u))
            for (dx in listOf(-0.08f, 0.1f, 0.28f)) drawLine(white, Offset(c.x + dx * u, c.y + 0.34f * u), Offset(c.x + (dx - 0.04f) * u, c.y + 0.5f * u), 0.05f * u, StrokeCap.Round)
        }
        5 -> { // Nahlásit problém – bublina s vykřičníkem
            drawRoundRect(white, Offset(c.x - 0.5f * u, c.y - 0.46f * u), Size(1.0f * u, 0.78f * u), androidx.compose.ui.geometry.CornerRadius(0.16f * u))
            drawPath(Path().apply { moveTo(c.x - 0.24f * u, c.y + 0.3f * u); lineTo(c.x - 0.36f * u, c.y + 0.58f * u); lineTo(c.x + 0.04f * u, c.y + 0.3f * u); close() }, white)
            drawLine(cols[1], Offset(c.x, c.y - 0.3f * u), Offset(c.x, c.y + 0.04f * u), 0.09f * u, StrokeCap.Round)
            drawCircle(cols[1], 0.055f * u, Offset(c.x, c.y + 0.19f * u))
        }
        else -> { // Gemini – čtyřcípá jiskra
            val g = 0.07f * u
            val p = Path().apply {
                moveTo(c.x, c.y - 0.66f * u)
                quadraticBezierTo(c.x + g, c.y - g, c.x + 0.66f * u, c.y)
                quadraticBezierTo(c.x + g, c.y + g, c.x, c.y + 0.66f * u)
                quadraticBezierTo(c.x - g, c.y + g, c.x - 0.66f * u, c.y)
                quadraticBezierTo(c.x - g, c.y - g, c.x, c.y - 0.66f * u)
                close()
            }
            drawPath(p, white)
        }
    }
    // lesk
    drawOval(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.5f), Color.White.copy(alpha = 0.02f)), c.y - ri * 0.96f, c.y - ri * 0.1f),
        Offset(c.x - ri * 0.74f, c.y - ri * 0.96f), Size(ri * 1.48f, ri * 0.86f)
    )
}
