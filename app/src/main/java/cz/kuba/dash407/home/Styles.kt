package cz.kuba.dash407.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.R
import cz.kuba.dash407.car.CarRepo
import cz.kuba.dash407.car.Doors
import cz.kuba.dash407.car.Obd
import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.data.SpeedLimit
import cz.kuba.dash407.data.Weather
import cz.kuba.dash407.data.WeatherState
import cz.kuba.dash407.ui.Czech
import cz.kuba.dash407.ui.decimal
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import java.time.format.TextStyle as JTextStyle

// =============================================================================================
// Pět stylů (A–E) pro hlavní widgety, převedených z galerie /designy/ v sandboxu.
// Každý styl je navržený v pevné velikosti (např. 340 × 300) a celý se zvětší nebo zmenší
// tak, aby se vešel do buňky widgetu. Rámeček (pozadí) vyplní buňku celou.
// =============================================================================================

/** Názvy vzhledů; 0 = původní vzhled Dashe, 1–5 = styly A–E. */
object WidgetLooks {
    val names = listOf("Původní", "A · Meridian", "B · Carbon Sport", "C · Minimal", "D · Chrom klasik", "E · Aurora sklo")
    const val COUNT = 6
    val supported = setOf(WidgetType.SPEED_GAUGE, WidgetType.WEATHER, WidgetType.DOORS, WidgetType.CLOCK, WidgetType.TRIP_COMPUTER)
    fun has(type: WidgetType): Boolean = type in supported
}

/** Vykreslí widget ve zvoleném stylu 1–5. */
@Composable
fun StyledWidget(type: WidgetType, look: Int, modifier: Modifier, preview: Boolean) {
    when (type) {
        WidgetType.SPEED_GAUGE -> SpeedStyled(look, modifier, preview)
        WidgetType.WEATHER -> WeatherStyled(look, modifier, preview)
        WidgetType.DOORS -> CarStyled(look, modifier, preview)
        WidgetType.CLOCK -> ClockStyled(look, modifier)
        WidgetType.TRIP_COMPUTER -> TripStyled(look, modifier, preview)
        else -> WidgetContent(type, null, modifier, preview)
    }
}

// ---------------------------------------------------------------------------------------------
// Barvy, písma a rámečky
// ---------------------------------------------------------------------------------------------

private val Cond: FontFamily by lazy { FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL)) }
private val Mono: FontFamily = FontFamily.Monospace

private val White = Color(0xFFF4F7FA)
private val MutedA = Color(0xFF9AA6B4)
private val DimA = Color(0xFF7D8A98)
private val OkTeal = Color(0xFF2FE39A)
private val CarbonRed = Color(0xFFFF2A2A)
private val CarbonRedText = Color(0xFFFF4B4B)
private val CarbonMuted = Color(0xFF8D8F96)
private val MinBlue = Color(0xFF5AD1FF)
private val MinMuted = Color(0xFF7B8794)
private val MinDim = Color(0xFF5D6773)
private val Amber = Color(0xFFFFB340)
private val LcdBg = Color(0xFF120B02)
private val LcdLine = Color(0xFF3A2A10)
private val Needle = Color(0xFFFF7A00)
private val AuroraTeal = Color(0xFF36F1CD)
private val AuroraViolet = Color(0xFF7C5CFF)
private val AuroraPink = Color(0xFFFF4FA3)
private val StatusBad = Color(0xFFFF3B30)
private val StatusWarn = Color(0xFFFFB020)
private val StatusOff = Color(0xFF5D6773)

private val chromeStops = arrayOf(0f to Color(0xFFF4F6F8), 0.45f to Color(0xFF7F868E), 0.55f to Color(0xFFC5CBD1), 1f to Color(0xFF5B6168))

/** Rámeček stylu a obsah navržený v [refW] × [refH] dp, zmenšený nebo zvětšený do buňky. */
@Composable
private fun Skin(
    look: Int,
    modifier: Modifier,
    refW: Float,
    refH: Float,
    onClick: (() -> Unit)? = null,
    fill: Brush? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(if (look == 4) 18.dp else 20.dp)
    // 4.0: bez rámečků, místo nich stín (lehký 3D efekt); rám zůstává jen chromu (D) a karbonu (B).
    val bare = cz.kuba.dash407.ui.LocalBare.current
    var m = modifier.fillMaxSize().then(if (bare) Modifier else Modifier.shadow(12.dp, shape, ambientColor = Color.Black, spotColor = Color.Black))
    if (!bare) m = when (look) {
        1 -> m.clip(shape)
            .background(fill ?: Brush.verticalGradient(listOf(Color(0xC7222A34), Color(0xD112171E))))
        2 -> m.clip(shape)
            .background(fill ?: Brush.linearGradient(listOf(Color(0xFF17181B), Color(0xFF0C0D0F))))
            .drawBehind { carbonWeave() }
            .border(1.dp, Color(0xFF2A2B2F), shape)
        3 -> m.clip(shape).background(fill ?: Brush.verticalGradient(listOf(Color(0xFF0C0D0F), Color(0xFF0C0D0F))))
        4 -> m.clip(shape)
            .background(fill ?: Brush.radialGradient(listOf(Color(0xFF24272B), Color(0xFF121416))))
            .border(4.dp, Brush.verticalGradient(*chromeStops), shape)
        else -> m.clip(shape)
            .background(fill ?: Brush.linearGradient(listOf(Color(0x24FFFFFF), Color(0x0AFFFFFF))))
            .drawBehind { if (fill == null) auroraGlow() }
    }
    if (onClick != null) m = m.clickable { onClick() }
    Box(m) {
        if (look == 2 && !bare) Box(Modifier.fillMaxHeight().width(4.dp).background(Brush.verticalGradient(listOf(CarbonRed, Color(0xFF8A0000)))))
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val s = minOf(maxWidth.value / refW, maxHeight.value / refH).coerceAtLeast(0.2f)
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 1f)) {
                Box(
                    Modifier.requiredSize(refW.dp, refH.dp).graphicsLayer { scaleX = s; scaleY = s },
                    content = content
                )
            }
        }
    }
}

/** Jemná karbonová textura (dvě sady šikmých čar). */
private fun DrawScope.carbonWeave() {
    val step = 6.dp.toPx()
    val c = Color.White.copy(alpha = 0.03f)
    val w = 2.dp.toPx()
    var x = -size.height
    while (x < size.width) {
        drawLine(c, Offset(x, size.height), Offset(x + size.height, 0f), w)
        drawLine(c, Offset(x, 0f), Offset(x + size.height, size.height), w)
        x += step
    }
}

/** Dvě barevné záře pod sklem (fialová vlevo nahoře, tyrkysová vpravo dole). */
private fun DrawScope.auroraGlow() {
    val r = size.maxDimension * 0.75f
    drawRect(Brush.radialGradient(listOf(Color(0x553A2A78), Color.Transparent), Offset(size.width * 0.15f, size.height * 0.1f), r))
    drawRect(Brush.radialGradient(listOf(Color(0x440B6B74), Color.Transparent), Offset(size.width * 0.9f, size.height * 0.9f), r))
}

// ---------------------------------------------------------------------------------------------
// Pomocníci pro kreslení v souřadnicích návrhu (1 jednotka = 1 dp)
// ---------------------------------------------------------------------------------------------

private fun pt(cx: Float, cy: Float, r: Float, deg: Float): Offset {
    val a = Math.toRadians(deg.toDouble())
    return Offset(cx + r * cos(a).toFloat(), cy + r * sin(a).toFloat())
}

private fun DrawScope.arc(brush: Brush, cx: Float, cy: Float, r: Float, start: Float, sweep: Float, width: Float, cap: StrokeCap = StrokeCap.Round, alpha: Float = 1f) {
    if (sweep <= 0f) return
    drawArc(brush, start, sweep, false, Offset(cx - r, cy - r), Size(2 * r, 2 * r), alpha = alpha, style = Stroke(width, cap = cap))
}

private fun DrawScope.arc(color: Color, cx: Float, cy: Float, r: Float, start: Float, sweep: Float, width: Float, cap: StrokeCap = StrokeCap.Round) {
    if (sweep <= 0f) return
    drawArc(color, start, sweep, false, Offset(cx - r, cy - r), Size(2 * r, 2 * r), style = Stroke(width, cap = cap))
}

/** Oblouk se září: pod ním dvě širší průhledné vrstvy. */
private fun DrawScope.glowArc(brush: Brush, cx: Float, cy: Float, r: Float, start: Float, sweep: Float, width: Float) {
    arc(brush, cx, cy, r, start, sweep, width * 2.2f, alpha = 0.12f)
    arc(brush, cx, cy, r, start, sweep, width * 1.5f, alpha = 0.25f)
    arc(brush, cx, cy, r, start, sweep, width)
}

/** Text v Canvasu: [x] podle zarovnání (0 = vlevo, 0,5 = střed, 1 = vpravo), [base] = účaří; vše v dp. */
private fun DrawScope.txt(
    tm: TextMeasurer, s: String, x: Float, base: Float, size: Float, color: Color,
    align: Float = 0.5f, weight: FontWeight = FontWeight.Normal, family: FontFamily? = null,
    italic: Boolean = false, spacing: Float = 0f, brush: Brush? = null, glow: Color? = null
) {
    val style = TextStyle(
        color = color, fontSize = size.sp, fontWeight = weight, fontFamily = family,
        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal, letterSpacing = spacing.sp,
        shadow = glow?.let { Shadow(it, Offset.Zero, 10f) }
    )
    val r = tm.measure(s, style, softWrap = false, maxLines = 1)
    val tl = Offset(x * density - r.size.width * align, base * density - r.firstBaseline)
    if (brush != null) drawText(r, brush, tl) else drawText(r, topLeft = tl)
}

/** Text s pevnou velikostí v dp (uvnitř stylu je fontScale 1). */
@Composable
private fun T(
    text: String, size: Float, color: Color = White, weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier, family: FontFamily? = null, italic: Boolean = false,
    spacing: Float = 0f, brush: Brush? = null, glow: Color? = null, lineHeight: Float = 1.1f
) {
    androidx.compose.material3.Text(
        text, modifier,
        maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
        style = TextStyle(
            color = color, fontSize = size.sp, fontWeight = weight, fontFamily = family,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            letterSpacing = spacing.sp, lineHeight = (size * lineHeight).sp,
            shadow = glow?.let { Shadow(it, Offset.Zero, 12f) }
        ).let { if (brush != null) it.copy(brush = brush) else it }
    )
}

/** Malý nadpis velkými písmeny. */
@Composable
private fun Cap(text: String, color: Color = MutedA, spacing: Float = 2.2f, modifier: Modifier = Modifier) =
    T(text.uppercase(), 11f, color, FontWeight.SemiBold, modifier, spacing = spacing)

private fun deg(v: Double?): String = v?.roundToInt()?.let { "$it°".replace('-', '−') } ?: "–°"

private fun signed(v: Double?): String {
    val r = v?.roundToInt() ?: return "– °C"
    return (if (r > 0) "+$r" else r.toString().replace('-', '−')) + " °C"
}

private fun cap1(s: String): String = s.replaceFirstChar { it.titlecase(Czech) }

// ---------------------------------------------------------------------------------------------
// Ikony počasí (vlastní kresba, souřadnice 40 × 42)
// ---------------------------------------------------------------------------------------------

private enum class Wx { SUN, MOON, PC, CLOUD, RAIN, SNOW, STORM }

private fun wxKind(code: Int?, day: Boolean = true): Wx = when (code) {
    0, 1 -> if (day) Wx.SUN else Wx.MOON
    2 -> Wx.PC
    3, 45, 48, null -> Wx.CLOUD
    71, 73, 75, 77, 85, 86 -> Wx.SNOW
    95, 96, 99 -> Wx.STORM
    else -> Wx.RAIN
}

private val CloudSmall by lazy { PathParser().parsePathString("M12 33h17a7 7 0 0 0 0-14 9.5 9.5 0 0 0-18 2.2A6 6 0 0 0 12 33z").toPath() }
private val MoonPath by lazy { PathParser().parsePathString("M24 8a12 12 0 1 0 8 20 10 10 0 1 1-8-20z").toPath() }
private val BoltPath by lazy { PathParser().parsePathString("M21 32l-5 7h4l-2 5 7-8h-4l2-4z").toPath() }

private fun DrawScope.sun(c: Color) {
    drawCircle(c, 7.5f, Offset(20f, 20f))
    for (i in 0 until 8) {
        val a = i * 45f
        drawLine(c, pt(20f, 20f, 11f, a), pt(20f, 20f, 14.5f, a), 2.4f, StrokeCap.Round)
    }
}

/** Ikona počasí do čtverce [s] dp; [mono] = jedna barva pro celou ikonu. */
private fun DrawScope.wxIcon(kind: Wx, x: Float, y: Float, s: Float, mono: Color? = null) {
    val yellow = mono ?: Color(0xFFFFC531)
    val light = mono ?: Color(0xFFE8EEF5)
    val grey = mono ?: Color(0xFF9FB0C2)
    translate(x, y) {
        scale(s / 40f, Offset.Zero) {
            when (kind) {
                Wx.SUN -> sun(yellow)
                Wx.MOON -> drawPath(MoonPath, mono ?: Color(0xFFD9E2EC))
                Wx.PC -> {
                    translate(-5f, -6f) { scale(0.8f, Offset.Zero) { sun(yellow) } }
                    drawPath(CloudSmall, light)
                }
                Wx.CLOUD -> drawPath(CloudSmall, grey)
                Wx.RAIN -> {
                    drawPath(CloudSmall, grey)
                    for (rx in listOf(14f, 20f, 26f)) drawLine(mono ?: Color(0xFF4FA3FF), Offset(rx, 36f), Offset(rx - 2f, 40f), 2.2f, StrokeCap.Round)
                }
                Wx.SNOW -> {
                    drawPath(CloudSmall, grey)
                    for (rx in listOf(14f, 20f, 26f)) drawCircle(mono ?: Color.White, 1.7f, Offset(rx, 38f))
                }
                Wx.STORM -> {
                    drawPath(CloudSmall, grey)
                    drawPath(BoltPath, mono ?: Color(0xFFFFC531))
                }
            }
        }
    }
}

@Composable
private fun WxIcon(kind: Wx, size: Float, mono: Color? = null, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size.dp)) { scale(density, Offset.Zero) { wxIcon(kind, 0f, 0f, size, mono) } }
}

// =============================================================================================
// RYCHLOMĚR
// =============================================================================================

internal data class SpeedData(val speed: Int?, val limit: Int?, val rpm: Int?)

@Composable
internal fun rememberSpeedData(): SpeedData {
    DisposableEffect(Unit) {
        SpeedLimit.acquire()
        onDispose { SpeedLimit.release() }
    }
    val gps by Gps.speedKmh.collectAsState()
    val obd by Obd.live.collectAsState()
    val lim by SpeedLimit.state.collectAsState()
    return SpeedData(gps ?: obd.speedKmh, lim.kmh, obd.rpm)
}

private const val SPD_MAX = 220f

@Composable
private fun SpeedStyled(look: Int, modifier: Modifier, preview: Boolean) {
    val d = rememberSpeedData()
    val zone = rememberSpeedColor(d.speed, White)
    val anim by animateFloatAsState((d.speed ?: 0).toFloat().coerceIn(0f, SPD_MAX), tween(450), label = "spd")
    val tm = rememberTextMeasurerFixed()
    val open = if (preview) null else ({ UiBus.open(Panel.CAR) })
    val speedText = d.speed?.toString() ?: "–"
    when (look) {
        1 -> Skin(1, modifier, 340f, 300f, open) {
            Canvas(Modifier.fillMaxSize()) {
                val a0 = 150f
                val sw = 240f
                fun ang(v: Float) = a0 + sw * v.coerceAtMost(SPD_MAX) / SPD_MAX
                scale(density, Offset.Zero) {
                    arc(Color.White.copy(alpha = 0.08f), 170f, 165f, 140f, a0, sw, 12f)
                    val g = Brush.horizontalGradient(0f to OkTeal, 0.7f to Color(0xFFFFD25A), 1f to Color(0xFFFF6A3D), startX = 30f, endX = 310f)
                    glowArc(g, 170f, 165f, 140f, a0, ang(anim) - a0, 10f)
                    var v = 0
                    while (v <= SPD_MAX) {
                        val big = v % 40 == 0
                        drawLine(
                            Color(0xFFAFBACA).copy(alpha = if (big) 0.9f else 0.5f),
                            pt(170f, 165f, 128f, ang(v.toFloat())), pt(170f, 165f, if (big) 112f else 120f, ang(v.toFloat())),
                            if (big) 3f else 1.5f
                        )
                        v += 10
                    }
                    if (d.limit != null) {
                        drawCircle(Color.White, 22f, Offset(170f, 250f))
                        drawCircle(Color(0xFFE5383B), 22f, Offset(170f, 250f), style = Stroke(6f))
                    }
                }
                var v = 0
                while (v <= SPD_MAX) {
                    val p = pt(170f, 165f, 96f, ang(v.toFloat()))
                    txt(tm, "$v", p.x, p.y + 5f, 14f, Color(0xFFAFBACA))
                    v += 40
                }
                txt(tm, speedText, 170f, 182f, 78f, zone, weight = FontWeight.ExtraLight)
                txt(tm, "km/h", 170f, 208f, 15f, MutedA)
                if (d.limit != null) txt(tm, "${d.limit}", 170f, 257f, 18f, Color(0xFF111111), weight = FontWeight.Bold)
            }
        }
        2 -> Skin(2, modifier, 340f, 300f, open) {
            Canvas(Modifier.fillMaxSize()) {
                val n = 44
                scale(density, Offset.Zero) {
                    for (i in 0 until n) {
                        val s0 = 150f + 240f * i / n + 0.9f
                        val sweep = 240f / n - 1.8f
                        val on = (i + 0.5f) / n * SPD_MAX <= anim && anim > 0f
                        val f = i.toFloat() / n
                        val c = if (!on) Color(0xFF2A2B2F) else if (f > 0.75f) CarbonRed else if (f > 0.55f) Color(0xFFFF7A1A) else Color(0xFFFF3D3D)
                        if (on) arc(c.copy(alpha = 0.25f), 170f, 170f, 132f, s0 - 0.6f, sweep + 1.2f, 26f, StrokeCap.Butt)
                        arc(c, 170f, 170f, 132f, s0, sweep, 20f, StrokeCap.Butt)
                    }
                    drawRoundRect(Color(0xFF26272B), Offset(80f, 236f), Size(180f, 8f), CornerRadius(4f))
                    val rp = ((d.rpm ?: 0) / 6000f).coerceIn(0f, 1f)
                    if (rp > 0f) drawRoundRect(CarbonRed, Offset(80f, 236f), Size(180f * rp, 8f), CornerRadius(4f))
                    if (d.limit != null) {
                        drawRoundRect(Color.White, Offset(286f, 30f), Size(40f, 40f), CornerRadius(8f))
                        drawRoundRect(Color(0xFFD40000), Offset(289f, 33f), Size(34f, 34f), CornerRadius(6f), style = Stroke(4f))
                    }
                }
                txt(tm, speedText, 168f, 178f, 92f, if (zone == White) Color.White else zone, weight = FontWeight.Bold, family = Cond, italic = true)
                txt(tm, "KM/H", 170f, 204f, 14f, CarbonRedText, weight = FontWeight.Bold, family = Cond, spacing = 3f)
                txt(tm, "OTÁČKY", 80f, 266f, 13f, CarbonMuted, align = 0f, family = Cond, spacing = 1.5f)
                txt(tm, (d.rpm?.toString() ?: "–") + " ot/min", 260f, 266f, 15f, Color.White, align = 1f, weight = FontWeight.Bold, family = Cond)
                if (d.limit != null) txt(tm, "${d.limit}", 306f, 57f, 16f, Color(0xFF111111), weight = FontWeight.Bold, family = Cond)
            }
        }
        3 -> Skin(3, modifier, 340f, 300f, open) {
            Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 26.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth()) {
                    Cap("Rychlost")
                    Spacer(Modifier.weight(1f))
                    Cap(d.limit?.let { "limit $it" } ?: "", MinBlue)
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    T(speedText, 150f, if (zone == White) Color.White else zone, FontWeight.ExtraLight, spacing = -4f, lineHeight = 0.95f)
                    Spacer(Modifier.width(10.dp))
                    T("km/h", 18f, MinMuted, modifier = Modifier.padding(bottom = 22.dp))
                }
                Column {
                    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                        val y = size.height / 2f
                        val h = 4.dp.toPx()
                        drawRoundRect(Color(0xFF1C1F23), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
                        drawRoundRect(MinBlue, Offset(0f, y - h / 2), Size(size.width * anim / SPD_MAX, h), CornerRadius(h / 2))
                        d.limit?.let {
                            val x = size.width * (it / SPD_MAX).coerceIn(0f, 1f)
                            drawRect(Color.White, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth()) {
                        T("0", 12f, MinDim)
                        Spacer(Modifier.weight(1f))
                        T((d.rpm?.toString() ?: "–") + " ot/min", 12f, MinDim)
                        Spacer(Modifier.weight(1f))
                        T("220", 12f, MinDim)
                    }
                }
            }
        }
        4 -> Skin(4, modifier, 340f, 300f, open) {
            Canvas(Modifier.fillMaxSize()) {
                fun ang(v: Float) = 150f + 240f * v.coerceAtMost(SPD_MAX) / SPD_MAX
                scale(density, Offset.Zero) {
                    drawCircle(Brush.verticalGradient(*chromeStops, startY = 22f, endY = 298f), 138f, Offset(170f, 160f))
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF1D2126), Color(0xFF06080A)), Offset(170f, 134f), 140f), 130f, Offset(170f, 160f))
                    var v = 0
                    while (v <= SPD_MAX) {
                        val big = v % 20 == 0
                        val mid = v % 10 == 0
                        drawLine(
                            Color(0xFFF2F2F2), pt(170f, 160f, 122f, ang(v.toFloat())),
                            pt(170f, 160f, if (big) 102f else if (mid) 110f else 115f, ang(v.toFloat())),
                            if (big) 3.2f else if (mid) 1.8f else 1f
                        )
                        v += 5
                    }
                    arc(Color(0xFFD62F1E), 170f, 160f, 126f, ang(130f), ang(SPD_MAX) - ang(130f), 4f, StrokeCap.Butt)
                    drawRoundRect(LcdBg, Offset(135f, 200f), Size(70f, 30f), CornerRadius(5f))
                    drawRoundRect(LcdLine, Offset(135f, 200f), Size(70f, 30f), CornerRadius(5f), style = Stroke(1f))
                }
                var v = 0
                while (v <= SPD_MAX) {
                    val p = pt(170f, 160f, 86f, ang(v.toFloat()))
                    txt(tm, "$v", p.x, p.y + 6f, 17f, Color(0xFFF4F4F4), family = Cond)
                    v += 20
                }
                txt(tm, "km/h", 170f, 122f, 12f, Color(0xFF9AA0A6), spacing = 2f)
                txt(tm, speedText, 170f, 222f, 20f, Amber, family = Mono, glow = Amber.copy(alpha = 0.6f))
                scale(density, Offset.Zero) {
                    val a = ang(anim)
                    drawLine(Needle.copy(alpha = 0.3f), pt(170f, 160f, -18f, a), pt(170f, 160f, 118f, a), 10f, StrokeCap.Round)
                    drawLine(Needle, pt(170f, 160f, -18f, a), pt(170f, 160f, 118f, a), 5f, StrokeCap.Round)
                    drawCircle(Brush.verticalGradient(*chromeStops, startY = 145f, endY = 175f), 15f, Offset(170f, 160f))
                    drawCircle(Color(0xFF14171A), 9f, Offset(170f, 160f))
                }
            }
        }
        else -> Skin(5, modifier, 340f, 300f, open) {
            Canvas(Modifier.fillMaxSize()) {
                scale(density, Offset.Zero) {
                    arc(Color.White.copy(alpha = 0.12f), 170f, 152f, 118f, 135f, 270f, 16f)
                    val g = Brush.linearGradient(0f to AuroraTeal, 0.5f to AuroraViolet, 1f to AuroraPink, start = Offset(52f, 270f), end = Offset(288f, 34f))
                    glowArc(g, 170f, 152f, 118f, 135f, 270f * anim / SPD_MAX, 14f)
                }
                txt(
                    tm, speedText, 170f, 172f, 80f, Color.White, weight = FontWeight.Light,
                    brush = if (zone == White) Brush.verticalGradient(listOf(Color.White, Color(0xFFC9C2FF)), startY = 90f * density, endY = 175f * density) else Brush.verticalGradient(listOf(zone, zone))
                )
                txt(tm, "KM/H", 170f, 198f, 14f, Color.White.copy(alpha = 0.7f), spacing = 2f)
                val pill = listOfNotNull(d.limit?.let { "limit $it" }, d.rpm?.let { "$it ot" }).joinToString(" · ").ifEmpty { "Rychlost z GPS" }
                val w = tm.measure(pill, TextStyle(fontSize = 14.sp)).size.width / density + 28f
                scale(density, Offset.Zero) {
                    drawRoundRect(Color.White.copy(alpha = 0.14f), Offset(170f - w / 2, 240f), Size(w, 34f), CornerRadius(17f))
                    drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(170f - w / 2, 240f), Size(w, 34f), CornerRadius(17f), style = Stroke(1f))
                }
                txt(tm, pill, 170f, 262f, 14f, Color.White)
            }
        }
    }
}

/** TextMeasurer s písmem v dp (fontScale 1) – volat uvnitř Skin. */
@Composable
private fun rememberTextMeasurerFixed(): TextMeasurer = rememberTextMeasurer()

// =============================================================================================
// POČASÍ
// =============================================================================================

@Composable
private fun rememberWeather(): WeatherState {
    DisposableEffect(Unit) {
        Weather.acquire()
        onDispose { Weather.release() }
    }
    val w by Weather.state.collectAsState()
    return w
}

private fun dayName(d: cz.kuba.dash407.data.DayForecast): String =
    cap1(d.date.dayOfWeek.getDisplayName(JTextStyle.SHORT, Czech).trimEnd('.'))

private fun updated(w: WeatherState): String =
    if (w.at <= 0L) "" else "aktualizováno " + java.text.SimpleDateFormat("H:mm", Czech).format(java.util.Date(w.at))

@Composable
private fun WeatherStyled(look: Int, modifier: Modifier, preview: Boolean) {
    val w = rememberWeather()
    val now = wxKind(w.code, w.isDay)
    val days = w.days.take(5)
    val desc = if (w.tempC == null && w.error != null) (w.error ?: "") else Weather.describe(w.code)
    val refresh = if (preview) null else ({ Weather.refresh() })
    val wind = w.windKmh?.let { "vítr ${it.roundToInt()} km/h" } ?: ""
    when (look) {
        1 -> Skin(1, modifier, 340f, 300f, refresh) {
            Column(Modifier.fillMaxSize().padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(deg(w.tempC), 72f, White, FontWeight.ExtraLight)
                    Spacer(Modifier.width(12.dp))
                    WxIcon(now, 70f)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        T(desc, 20f, White, FontWeight.Medium)
                        Spacer(Modifier.height(3.dp))
                        T(listOfNotNull(w.feelsC?.let { "pocitově ${deg(it)}" }, wind.ifEmpty { null }).joinToString(" · "), 13f, MutedA)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (d in days) {
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.05f))
                                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)).padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            T(dayName(d), 13f, Color(0xFFC8D2DE))
                            WxIcon(wxKind(d.code), 30f, modifier = Modifier.padding(vertical = 6.dp))
                            Row(verticalAlignment = Alignment.Bottom) {
                                T(deg(d.maxC), 16f, White, FontWeight.Medium)
                                Spacer(Modifier.width(3.dp))
                                T(deg(d.minC), 12f, DimA)
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                T(listOfNotNull(w.place, updated(w).ifEmpty { null }).joinToString(" · "), 12f, DimA)
            }
        }
        2 -> Skin(2, modifier, 340f, 300f, refresh) {
            Column(Modifier.fillMaxSize().padding(start = 26.dp, end = 22.dp, top = 22.dp, bottom = 18.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Column {
                        T("POČASÍ", 13f, CarbonRedText, FontWeight.Bold, family = Cond, spacing = 3f)
                        T(deg(w.tempC), 84f, Color.White, FontWeight.Bold, family = Cond, italic = true, lineHeight = 1f)
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        WxIcon(now, 60f)
                        T(desc.uppercase(), 16f, Color.White, family = Cond)
                        T(wind, 13f, CarbonMuted)
                    }
                }
                Spacer(Modifier.height(14.dp))
                val lo = days.mapNotNull { it.minC }.minOrNull() ?: 0.0
                val hi = (days.mapNotNull { it.maxC }.maxOrNull() ?: 1.0).coerceAtLeast(lo + 1.0)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (d in days) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            T(dayName(d).uppercase(), 13f, CarbonMuted, family = Cond)
                            Canvas(Modifier.padding(vertical = 6.dp).size(8.dp, 56.dp)) {
                                drawRoundRect(Color(0xFF222327), cornerRadius = CornerRadius(4.dp.toPx()))
                                val mn = d.minC
                                val mx = d.maxC
                                if (mn != null && mx != null) {
                                    val top = size.height * (1f - ((mx - lo) / (hi - lo)).toFloat())
                                    val bot = size.height * (1f - ((mn - lo) / (hi - lo)).toFloat())
                                    drawRoundRect(
                                        Brush.verticalGradient(listOf(Color(0xFFFF3D3D), Color(0xFFFF8A3D)), top, bot),
                                        Offset(0f, top), Size(size.width, (bot - top).coerceAtLeast(size.width)), CornerRadius(4.dp.toPx())
                                    )
                                }
                            }
                            T(deg(d.maxC), 16f, Color.White, FontWeight.Bold, family = Cond)
                            T(deg(d.minC), 12f, CarbonMuted, family = Cond)
                        }
                    }
                }
            }
        }
        3 -> Skin(3, modifier, 340f, 300f, refresh) {
            Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 26.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Cap(w.place ?: "Venku")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(deg(w.tempC), 110f, Color.White, FontWeight.ExtraLight, spacing = -3f, lineHeight = 1f)
                    Spacer(Modifier.width(18.dp))
                    Column {
                        T(desc, 17f, Color(0xFF9AA4AE))
                        T(w.feelsC?.let { "pocitově ${deg(it)}" } ?: "", 14f, MinDim)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (d in days) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            T(dayName(d), 12f, MinDim)
                            WxIcon(wxKind(d.code), 24f, Color(0xFF8FD8FF), Modifier.padding(vertical = 6.dp))
                            T(deg(d.maxC), 15f, Color(0xFFCFD6DD))
                        }
                    }
                }
            }
        }
        4 -> Skin(4, modifier, 340f, 300f, refresh) {
            val tm = rememberTextMeasurerFixed()
            val t = w.tempC
            val anim by animateFloatAsState(((t ?: -20.0).toFloat()).coerceIn(-20f, 40f), tween(600), label = "tmp")
            Canvas(Modifier.fillMaxSize()) {
                fun ta(v: Float) = 150f + 240f * (v + 20f) / 60f
                scale(density, Offset.Zero) {
                    drawCircle(Brush.verticalGradient(*chromeStops, startY = 40f, endY = 260f), 110f, Offset(120f, 150f))
                    drawCircle(Color(0xFF0B0D0F), 103f, Offset(120f, 150f))
                    var v = -20
                    while (v <= 40) {
                        val big = v % 10 == 0
                        drawLine(Color(0xFFEEEEEE), pt(120f, 150f, 96f, ta(v.toFloat())), pt(120f, 150f, if (big) 84f else 90f, ta(v.toFloat())), if (big) 2.4f else 1f)
                        v += 5
                    }
                    arc(Color(0xFF3F8CFF), 120f, 150f, 99f, ta(-20f), ta(0f) - ta(-20f), 4f, StrokeCap.Butt)
                    if (t != null) {
                        drawLine(Needle.copy(alpha = 0.3f), Offset(120f, 150f), pt(120f, 150f, 82f, ta(anim)), 9f, StrokeCap.Round)
                        drawLine(Needle, Offset(120f, 150f), pt(120f, 150f, 82f, ta(anim)), 4f, StrokeCap.Round)
                    }
                    drawCircle(Brush.verticalGradient(*chromeStops, startY = 141f, endY = 159f), 9f, Offset(120f, 150f))
                    days.take(4).forEachIndexed { i, d -> wxIcon(wxKind(d.code), 272f, 36f + i * 58f, 28f) }
                }
                var v = -20
                while (v <= 40) {
                    val p = pt(120f, 150f, 72f, ta(v.toFloat()))
                    txt(tm, "$v".replace('-', '−'), p.x, p.y + 5f, 12f, Color(0xFFDDDDDD), family = Cond)
                    v += 10
                }
                txt(tm, signed(t), 120f, 205f, 22f, Amber, family = Mono, glow = Amber.copy(alpha = 0.5f))
                days.take(4).forEachIndexed { i, d ->
                    val y = 40f + i * 58f
                    txt(tm, dayName(d), 250f, y + 14f, 13f, Color(0xFFC9CED4), align = 0f, family = Cond)
                    txt(tm, deg(d.maxC), 328f, y + 16f, 15f, Color.White, align = 1f, family = Cond)
                    txt(tm, deg(d.minC), 328f, y + 32f, 12f, Color(0xFF8B9198), align = 1f)
                }
            }
        }
        else -> Skin(5, modifier, 340f, 300f, refresh, fill = Brush.linearGradient(listOf(Color(0xFF3D9BFF), Color(0xFF2B6FE0), Color(0xFF1D4FB0)))) {
            Canvas(Modifier.offset(x = 180.dp, y = (-14).dp).size(170.dp, 138.dp)) {
                scale(density * 170f / 160f, Offset.Zero) {
                    if (now == Wx.MOON) {
                        translate(70f, 10f) { scale(2.2f, Offset.Zero) { drawPath(MoonPath, Color(0xFFE8EEF8)) } }
                    } else if (now != Wx.CLOUD && now != Wx.RAIN && now != Wx.SNOW && now != Wx.STORM) {
                        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE066), Color(0xFFFFA800)), Offset(96f, 34f), 34f), 30f, Offset(104f, 44f))
                    }
                    if (now != Wx.SUN && now != Wx.MOON) {
                        drawPath(BigCloud, Brush.verticalGradient(listOf(Color.White, Color(0xFFCFE2FF)), 40f, 104f), alpha = 0.93f)
                        if (now == Wx.RAIN || now == Wx.STORM) for (x in listOf(56f, 76f, 96f)) drawLine(Color(0xFFDDEBFF), Offset(x, 110f), Offset(x - 5f, 122f), 4f, StrokeCap.Round)
                        if (now == Wx.SNOW) for (x in listOf(56f, 76f, 96f)) drawCircle(Color.White, 3.5f, Offset(x, 116f))
                    }
                }
            }
            Column(Modifier.fillMaxSize().padding(22.dp)) {
                T(w.place ?: "Poloha vozu", 15f, Color.White.copy(alpha = 0.9f))
                T(deg(w.tempC), 86f, Color.White, FontWeight.ExtraLight, lineHeight = 1.05f)
                T(desc, 17f, Color.White)
                val today = days.firstOrNull()
                T(if (today != null) "max ${deg(today.maxC)} · min ${deg(today.minC)}" else wind, 13f, Color.White.copy(alpha = 0.8f))
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    for (d in days) {
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.18f))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp)).padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            T(dayName(d), 12f, Color.White)
                            WxIcon(wxKind(d.code), 24f, Color.White, Modifier.padding(vertical = 3.dp))
                            T(deg(d.maxC), 14f, Color.White, FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

private val BigCloud by lazy { PathParser().parsePathString("M36 104h70a24 24 0 0 0 0-48 34 34 0 0 0-64 6A21 21 0 0 0 36 104z").toPath() }

// =============================================================================================
// STAV VOZU
// =============================================================================================

/** Úroveň řádku stavu: v pořádku, pozor, problém, bez dat, neutrální. */
private enum class Lv { OK, WARN, BAD, NONE, INFO }

private data class CarRow(val label: String, val short: String, val value: String, val level: Lv)

private data class CarInfo(val rows: List<CarRow>, val summary: String, val allOk: Boolean, val doors: Doors?, val volts: Double?, val coolant: Int?, val warnings: Int)

private fun Lv.color(): Color = when (this) {
    Lv.OK -> OkTeal
    Lv.WARN -> StatusWarn
    Lv.BAD -> StatusBad
    Lv.NONE -> StatusOff
    Lv.INFO -> MinBlue
}

private fun openDoors(d: Doors): List<String> = buildList {
    if (d.frontLeft) add("levé přední dveře")
    if (d.frontRight) add("pravé přední dveře")
    if (d.rearLeft) add("levé zadní dveře")
    if (d.rearRight) add("pravé zadní dveře")
    if (d.tailgate) add("pátá dveře")
    if (d.bonnet) add("kapota")
}

@Composable
private fun rememberCarInfo(): CarInfo {
    val car by CarRepo.state.collectAsState()
    val obd by Obd.live.collectAsState()
    val labels by cz.kuba.dash407.car.WarningLabels.labels.collectAsState()
    val doors = car.doors
    val open = doors?.let { openDoors(it) } ?: emptyList()
    val volts = car.volts ?: obd.volts
    val coolant = obd.coolantC
    val rows = listOf(
        when {
            doors == null -> CarRow("Dveře", "DVEŘE", "–", Lv.NONE)
            open.isEmpty() -> CarRow("Dveře", "DVEŘE", "zavřené", Lv.OK)
            else -> CarRow("Dveře", "DVEŘE", if (open.size == 1) "otevřené" else "otevřené ${open.size}", Lv.BAD)
        },
        when (car.handbrake) {
            true -> CarRow("Ruční brzda", "BRZDA", "zatažená", Lv.WARN)
            false -> CarRow("Ruční brzda", "BRZDA", "uvolněná", Lv.OK)
            null -> CarRow("Ruční brzda", "BRZDA", "–", Lv.NONE)
        },
        when (car.headlights) {
            true -> CarRow("Světla", "SVĚTLA", "zapnutá", Lv.OK)
            false -> CarRow("Světla", "SVĚTLA", "vypnutá", Lv.INFO)
            null -> CarRow("Světla", "SVĚTLA", "–", Lv.NONE)
        },
        when {
            !car.linked -> CarRow("Výstrahy", "VÝSTRAHY", "–", Lv.NONE)
            car.warnings.isEmpty() -> CarRow("Výstrahy", "VÝSTRAHY", "žádné", Lv.OK)
            else -> CarRow("Výstrahy", "VÝSTRAHY", "${car.warnings.size}", Lv.BAD)
        },
        when {
            volts == null -> CarRow("Napětí", "NAPĚTÍ", "– V", Lv.NONE)
            volts < 11.8 -> CarRow("Napětí", "NAPĚTÍ", decimal(volts) + " V", Lv.BAD)
            volts < 12.2 -> CarRow("Napětí", "NAPĚTÍ", decimal(volts) + " V", Lv.WARN)
            else -> CarRow("Napětí", "NAPĚTÍ", decimal(volts) + " V", Lv.OK)
        },
        when {
            coolant == null -> CarRow("Motor", "MOTOR", "– °C", Lv.NONE)
            coolant >= 108 -> CarRow("Motor", "MOTOR", "$coolant °C", Lv.BAD)
            coolant < 60 -> CarRow("Motor", "MOTOR", "$coolant °C", Lv.INFO)
            else -> CarRow("Motor", "MOTOR", "$coolant °C", Lv.OK)
        }
    )
    val summary = when {
        open.size == 1 -> cap1(open[0]) + (if (open[0] == "kapota") " otevřená" else " otevřené")
        open.size > 1 -> "Otevřeno: ${open.size}×"
        car.warnings.size == 1 -> labels[car.warnings[0]] ?: "Auto hlásí výstrahu"
        car.warnings.size > 1 -> "Výstrahy: ${car.warnings.size}"
        volts != null && volts < 11.8 -> "Nízké napětí baterie"
        coolant != null && coolant >= 108 -> "Vysoká teplota motoru"
        !car.linked && !obd.connected -> "Bez dat z auta"
        else -> "Vše v pořádku"
    }
    val allOk = rows.none { it.level == Lv.BAD } && (car.linked || obd.connected)
    return CarInfo(rows, summary, allOk, doors, volts, coolant, car.warnings.size)
}

/** Obrázek auta shora s tečkami u dveří (tyrkysová = zavřeno, červená = otevřeno). */
@Composable
private fun CarImage(doors: Doors?, modifier: Modifier, dots: Boolean, gray: Boolean = false, bars: Boolean = false) {
    Box(modifier.aspectRatio(439f / 973f)) {
        Image(
            painterResource(R.drawable.car_407sw), "Peugeot 407 SW shora", Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
            colorFilter = if (gray) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.6f) }) else null
        )
        if (doors != null && (dots || bars)) {
            Canvas(Modifier.fillMaxSize()) {
                val spots = listOf(
                    Triple(0.5f, 0.12f, doors.bonnet), Triple(0.12f, 0.40f, doors.frontLeft), Triple(0.88f, 0.40f, doors.frontRight),
                    Triple(0.12f, 0.58f, doors.rearLeft), Triple(0.88f, 0.58f, doors.rearRight), Triple(0.5f, 0.95f, doors.tailgate)
                )
                for ((fx, fy, open) in spots) {
                    val c = Offset(size.width * fx, size.height * fy)
                    if (bars) {
                        if (!open) continue
                        val w = 6.dp.toPx()
                        val h = 46.dp.toPx()
                        val horiz = fy < 0.2f || fy > 0.9f
                        val sz = if (horiz) Size(h, w) else Size(w, h)
                        drawRoundRect(CarbonRed.copy(alpha = 0.35f), c - Offset(sz.width, sz.height), Size(sz.width * 2, sz.height * 2), CornerRadius(w))
                        drawRoundRect(CarbonRed, c - Offset(sz.width / 2, sz.height / 2), sz, CornerRadius(w / 2))
                    } else {
                        val col = if (open) StatusBad else Color(0xFF2FE3C6)
                        drawCircle(col.copy(alpha = 0.25f), 11.dp.toPx(), c)
                        drawCircle(col, 5.5.dp.toPx(), c)
                    }
                }
            }
        }
    }
}

private val IcDoor by lazy { PathParser().parsePathString("M6 3h10l2 3v15H6zM14 12h1").toPath() }
private val IcBrake by lazy { PathParser().parsePathString("M12 3a9 9 0 1 0 .01 0zM12 7v6M12 16v.5").toPath() }
private val IcLight by lazy { PathParser().parsePathString("M9 6a6 6 0 0 0 0 12h2V6zM15 7l5-2M15 12h6M15 17l5 2").toPath() }
private val IcVolt by lazy { PathParser().parsePathString("M13 3l-7 11h5l-1 7 7-11h-5z").toPath() }
private val IcEngine by lazy { PathParser().parsePathString("M12 3v10M9 6h3M9 9h3M8 17a4 4 0 0 0 8 0 4 4 0 0 0-8 0z").toPath() }
private val IcWarn by lazy { PathParser().parsePathString("M12 4l9 16H3zM12 10v4M12 17v.5").toPath() }
private val IcBattery by lazy { PathParser().parsePathString("M4 8h16v11H4zM8 8V6M16 8V6M7 13h3M14 13h3M15.5 11.5v3").toPath() }

private fun iconFor(i: Int): Path = when (i) {
    0 -> IcDoor
    1 -> IcBrake
    2 -> IcLight
    3 -> IcWarn
    4 -> IcVolt
    else -> IcEngine
}

@Composable
private fun LineIcon(path: Path, color: Color, size: Float, glow: Boolean = false) {
    Canvas(Modifier.size(size.dp)) {
        scale(size * density / 24f, Offset.Zero) {
            if (glow) drawPath(path, color.copy(alpha = 0.3f), style = Stroke(5f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            drawPath(path, color, style = Stroke(2f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

@Composable
private fun Dot(color: Color, size: Float = 9f) {
    Box(Modifier.size((size * 2.2f).dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size((size * 2.2f).dp).clip(CircleShape).background(color.copy(alpha = 0.18f)))
        Box(Modifier.size(size.dp).clip(CircleShape).background(color))
    }
}

@Composable
private fun CarStyled(look: Int, modifier: Modifier, preview: Boolean) {
    val c = rememberCarInfo()
    val open = if (preview) null else ({ UiBus.open(Panel.CAR) })
    when (look) {
        1 -> Skin(1, modifier, 340f, 380f, open) {
            Row(Modifier.fillMaxSize().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                CarImage(c.doors, Modifier.width(118.dp), dots = true)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    T("MODEL 407", 11f, Color(0xFFD7DEE6), FontWeight.SemiBold, spacing = 4f)
                    Spacer(Modifier.height(3.dp))
                    T("Peugeot 407 SW · " + c.summary.replaceFirstChar { it.lowercase() }, 12f, if (c.allOk) DimA else StatusBad)
                    Spacer(Modifier.height(10.dp))
                    for (r in c.rows) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.07f)))
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Dot(r.level.color())
                            Spacer(Modifier.width(6.dp))
                            T(r.label, 13.5f, Color(0xFFE6ECF2))
                            Spacer(Modifier.weight(1f))
                            T(r.value, 13.5f, if (r.level == Lv.BAD) StatusBad else White, FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        2 -> Skin(2, modifier, 340f, 380f, open) {
            Row(Modifier.fillMaxSize().padding(start = 22.dp, end = 18.dp, top = 18.dp, bottom = 18.dp)) {
                Box(Modifier.width(112.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    CarImage(c.doors, Modifier.fillMaxWidth(), dots = false, gray = true, bars = true)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    T("STAV VOZU", 13f, CarbonRedText, FontWeight.Bold, family = Cond, spacing = 3f)
                    androidx.compose.material3.Text(
                        c.summary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Cond, lineHeight = 20.sp),
                        modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
                    )
                    val chips = c.rows
                    for (row in 0 until 3) {
                        Row(Modifier.fillMaxWidth().weight(1f).padding(bottom = if (row < 2) 8.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (col in 0 until 2) {
                                val i = row * 2 + col
                                val r = chips[i]
                                val bad = r.level == Lv.BAD
                                Column(
                                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(Color(0xFF141518))
                                        .border(1.dp, if (bad) CarbonRed else Color(0xFF26272B), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    LineIcon(iconFor(i), if (bad) Color(0xFFFF3D3D) else Color(0xFF9A9CA3), 20f)
                                    Spacer(Modifier.height(4.dp))
                                    T(r.short, 11f, CarbonMuted, family = Cond, spacing = 1.5f)
                                    T(r.value.uppercase(), 17f, if (bad) CarbonRedText else Color.White, FontWeight.Bold, family = Cond)
                                }
                            }
                        }
                    }
                }
            }
        }
        3 -> Skin(3, modifier, 340f, 380f, open) {
            Row(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 26.dp)) {
                Canvas(Modifier.width(70.dp).fillMaxHeight()) {
                    val s = size.width / 100f
                    translate(0f, (size.height - 220f * s) / 2f) {
                        scale(s, Offset.Zero) {
                            drawPath(MiniCar, Color(0xFF3A4048), style = Stroke(2f))
                            val d = c.doors
                            val anyOpen = d?.anyOpen == true
                            drawCircle(if (anyOpen) StatusBad else MinBlue, 4f, Offset(50f, 110f))
                        }
                    }
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Cap("Vůz")
                    androidx.compose.material3.Text(
                        c.summary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = if (c.allOk || c.summary == "Bez dat z auta") Color.White else StatusBad, fontSize = 26.sp, fontWeight = FontWeight.Light, lineHeight = 30.sp),
                        modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
                    )
                    for (r in c.rows) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            T(r.label, 15f, MinMuted)
                            Spacer(Modifier.weight(1f))
                            T(r.value, 15f, if (r.level == Lv.BAD) StatusBad else Color(0xFFE8EDF2))
                        }
                    }
                }
            }
        }
        4 -> Skin(4, modifier, 340f, 380f, open) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                // Kontrolky jako na přístrojovce: svítí jen to, co platí.
                val lamps = listOf(
                    Triple(IcEngine, Color(0xFF2FD36B), c.coolant != null && c.coolant in 60..107),
                    Triple(IcBrake, StatusBad, c.rows[1].level == Lv.WARN),
                    Triple(IcLight, Color(0xFF2FD36B), c.rows[2].level == Lv.OK),
                    Triple(IcBattery, StatusWarn, c.volts != null && c.volts < 12.2),
                    Triple(IcDoor, StatusBad, c.doors?.anyOpen == true),
                    Triple(IcWarn, StatusWarn, c.warnings > 0)
                )
                for (row in 0 until 2) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (col in 0 until 3) {
                            val (p, color, on) = lamps[row * 3 + col]
                            Box(
                                Modifier.weight(1f).height(74.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF07090A))
                                    .border(1.dp, Color(0xFF1A1D20), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) { LineIcon(p, if (on) color else Color(0xFF2A2D31), 34f, glow = on) }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Column(
                    Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp)).background(LcdBg)
                        .border(1.dp, LcdLine, RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {
                    for (r in listOf(c.rows[0], c.rows[4], c.rows[5], c.rows[3])) {
                        val v = r.value.uppercase().replace("ZAVŘENÉ", "ZAVŘ.").replace("OTEVŘENÉ", "OTEVŘ.").replace(',', '.')
                        val dots = ".".repeat((21 - r.short.length - v.length).coerceAtLeast(2))
                        T("${r.short} $dots $v", 16f, if (r.level == Lv.BAD) Color(0xFFFF6A3D) else Amber, family = Mono, glow = Amber.copy(alpha = 0.35f))
                    }
                }
            }
        }
        else -> Skin(5, modifier, 340f, 380f, open) {
            Row(Modifier.fillMaxSize().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(120.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(Brush.radialGradient(listOf(AuroraViolet.copy(alpha = 0.5f), Color.Transparent), center, size.width * 0.6f), size.width * 0.6f, center)
                    }
                    CarImage(c.doors, Modifier.fillMaxWidth(), dots = c.doors?.anyOpen == true)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    T("Peugeot 407 SW", 13f, Color.White.copy(alpha = 0.75f))
                    androidx.compose.material3.Text(
                        if (c.allOk && c.summary == "Vše v pořádku") "Připraveno k jízdě" else c.summary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Light, lineHeight = 28.sp),
                        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
                    )
                    val v = c.volts
                    val k = c.coolant
                    val rings = listOf(
                        Ring(if (v == null) 0f else ((v - 11.0) / 4.0).toFloat(), if (c.rows[4].level == Lv.OK) AuroraTeal else c.rows[4].level.color(), "Napětí", v?.let { decimal(it) } ?: "–"),
                        Ring(if (k == null) 0f else k / 120f, if (c.rows[5].level == Lv.BAD) StatusBad else AuroraViolet, "Motor", k?.let { "$it°" } ?: "–"),
                        Ring(if (c.doors == null) 0f else 1f, if (c.doors?.anyOpen == true) AuroraPink else AuroraTeal, "Dveře", when {
                            c.doors == null -> "–"
                            c.doors.anyOpen -> "OTEV."
                            else -> "OK"
                        }),
                        Ring(if (c.rows[3].level == Lv.NONE) 0f else 1f, if (c.warnings > 0) StatusBad else AuroraPink, "Výstrahy", if (c.rows[3].level == Lv.NONE) "–" else "${c.warnings}")
                    )
                    for (row in 0 until 2) {
                        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                            for (col in 0 until 2) RingView(rings[row * 2 + col], Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

private val MiniCar by lazy {
    PathParser().parsePathString("M30 12q20-10 40 0l8 30v130l-6 30q-22 8-44 0l-6-30V42zM30 70h40M28 150h44M33 50q17-8 34 0").toPath()
}

private data class Ring(val part: Float, val color: Color, val label: String, val text: String)

@Composable
private fun RingView(r: Ring, modifier: Modifier) {
    val tm = rememberTextMeasurerFixed()
    val anim by animateFloatAsState(r.part.coerceIn(0f, 1f), tween(700), label = "ring")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(70.dp)) {
            scale(density * 70f / 64f, Offset.Zero) {
                drawCircle(Color.White.copy(alpha = 0.15f), 26f, Offset(32f, 32f), style = Stroke(6f))
                arc(r.color.copy(alpha = 0.3f), 32f, 32f, 26f, -90f, 360f * anim, 10f)
                arc(r.color, 32f, 32f, 26f, -90f, 360f * anim, 6f)
            }
            txt(tm, r.text, 35f, 40f, 14f, Color.White)
        }
        T(r.label, 12f, Color.White.copy(alpha = 0.75f), modifier = Modifier.padding(top = 2.dp))
    }
}

// =============================================================================================
// HODINY
// =============================================================================================

@Composable
private fun ClockStyled(look: Int, modifier: Modifier) {
    val now by rememberNow()
    val w = rememberWeather()
    val time = now.format(DateTimeFormatter.ofPattern("H:mm"))
    val date = cap1(dateText(now))
    when (look) {
        1 -> Skin(1, modifier, 340f, 170f) {
            Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(time, 76f, White, FontWeight.ExtraLight, lineHeight = 1f)
                    Spacer(Modifier.height(4.dp))
                    T(date, 16f, Color(0xFFC8D2DE))
                }
                Box(Modifier.width(1.dp).height(100.dp).background(Color.White.copy(alpha = 0.1f)))
                Spacer(Modifier.width(18.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    WxIcon(wxKind(w.code, w.isDay), 56f)
                    T(deg(w.tempC), 22f, White, FontWeight.Light)
                }
            }
        }
        2 -> Skin(2, modifier, 340f, 170f) {
            Column(Modifier.fillMaxSize().padding(start = 28.dp, end = 24.dp, top = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.Center) {
                T(now.format(DateTimeFormatter.ofPattern("EEEE d. M.", Czech)).uppercase(Czech), 13f, CarbonRedText, FontWeight.Bold, family = Cond, spacing = 3f)
                Row(verticalAlignment = Alignment.Bottom) {
                    T(time, 88f, Color.White, FontWeight.Bold, family = Cond, italic = true, lineHeight = 1f)
                    T(":" + now.format(DateTimeFormatter.ofPattern("ss")), 34f, Color(0xFFFF3D3D), FontWeight.Bold, family = Cond, italic = true, modifier = Modifier.padding(bottom = 10.dp))
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF222327))) {
                    Box(Modifier.fillMaxWidth(now.second / 59f).fillMaxHeight().background(CarbonRed))
                }
            }
        }
        3 -> Skin(3, modifier, 340f, 170f) {
            Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 22.dp), verticalArrangement = Arrangement.Center) {
                T(time, 96f, Color.White, FontWeight.ExtraLight, spacing = -3f, lineHeight = 1f)
                Spacer(Modifier.height(6.dp))
                T(dateText(now) + (w.tempC?.let { " · " + deg(it) } ?: ""), 15f, MinDim)
            }
        }
        4 -> Skin(4, modifier, 340f, 170f) {
            Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                AnalogClock(now, Modifier.size(160.dp))
                Spacer(Modifier.width(18.dp))
                Column {
                    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(LcdBg).border(1.dp, LcdLine, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
                        T(time, 30f, Amber, family = Mono, glow = Amber.copy(alpha = 0.5f))
                    }
                    Spacer(Modifier.height(10.dp))
                    T(cap1(now.format(DateTimeFormatter.ofPattern("EEE d. M.", Czech))) + (w.tempC?.let { " · " + signed(it) } ?: ""), 14f, Color(0xFFC9CED4))
                }
            }
        }
        else -> Skin(5, modifier, 340f, 170f) {
            Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.Center) {
                T(time, 84f, Color.White, FontWeight.Light, lineHeight = 1f, brush = Brush.horizontalGradient(0f to Color.White, 0.6f to Color(0xFFB9A8FF), 1f to Color(0xFF7FF3DD)))
                Spacer(Modifier.height(6.dp))
                T(date + (w.tempC?.let { " · " + deg(it) + " " + Weather.describe(w.code).lowercase(Czech) } ?: ""), 16f, Color.White.copy(alpha = 0.8f))
            }
        }
    }
}

@Composable
private fun AnalogClock(now: LocalDateTime, modifier: Modifier) {
    Canvas(modifier) {
        scale(size.width / 160f, Offset.Zero) {
            drawCircle(Brush.verticalGradient(*chromeStops, startY = 6f, endY = 154f), 74f, Offset(80f, 80f))
            drawCircle(Color(0xFF0B0D0F), 68f, Offset(80f, 80f))
            for (i in 0 until 60) {
                val big = i % 5 == 0
                drawLine(Color(0xFFEEEEEE), pt(80f, 80f, 64f, i * 6f), pt(80f, 80f, if (big) 54f else 60f, i * 6f), if (big) 2.6f else 0.8f)
            }
            val ha = ((now.hour % 12) + now.minute / 60f) * 30f - 90f
            val ma = (now.minute + now.second / 60f) * 6f - 90f
            val sa = now.second * 6f - 90f
            drawLine(Color.White, Offset(80f, 80f), pt(80f, 80f, 34f, ha), 5f, StrokeCap.Round)
            drawLine(Color.White, Offset(80f, 80f), pt(80f, 80f, 52f, ma), 3f, StrokeCap.Round)
            drawLine(Needle, pt(80f, 80f, -10f, sa), pt(80f, 80f, 58f, sa), 1.5f, StrokeCap.Round)
            drawCircle(Needle, 5f, Offset(80f, 80f))
        }
    }
}

// =============================================================================================
// PALUBNÍ POČÍTAČ (Trip 1 / Trip 2 z CAN boxu, klepnutím se přepne)
// =============================================================================================

@Composable
private fun TripStyled(look: Int, modifier: Modifier, preview: Boolean) {
    val car by CarRepo.state.collectAsState()
    var page by remember { mutableIntStateOf(1) }
    val tp = if (page == 1) car.trip1 else car.trip2
    val dist = tp?.distanceKm?.toString() ?: "–"
    val avgL = tp?.avgL100?.let { decimal(it) } ?: "–"
    val avgK = tp?.avgKmh?.toString() ?: "–"
    val inst = car.instantL100?.let { decimal(it) } ?: "–"
    val range = car.rangeKm?.toString() ?: "–"
    val toggle = if (preview) null else ({ page = if (page == 1) 2 else 1 })
    val vals = listOf(Triple("Vzdálenost", dist, "km"), Triple("Průměr", avgL, "l/100"), Triple("Rychlost", avgK, "km/h"))
    when (look) {
        1 -> Skin(1, modifier, 340f, 240f, toggle) {
            Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cap("Palubní počítač", Color(0xFFD7DEE6))
                    Spacer(Modifier.weight(1f))
                    TripChip("Trip 1", page == 1, OkTeal)
                    Spacer(Modifier.width(6.dp))
                    TripChip("Trip 2", page == 2, Color(0xFF7AA6FF))
                }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth()) {
                    for ((label, v, unit) in vals) {
                        Column(Modifier.weight(1f)) {
                            T(label, 13f, MutedA)
                            Row(verticalAlignment = Alignment.Bottom) {
                                T(v, 38f, White, FontWeight.Light)
                                Spacer(Modifier.width(3.dp))
                                T(unit, 13f, DimA, modifier = Modifier.padding(bottom = 6.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    T("Okamžitě ", 14f, Color(0xFFC8D2DE)); T("$inst l", 14f, Color.White, FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    T("Dojezd ", 14f, Color(0xFFC8D2DE)); T("$range km", 14f, Color.White, FontWeight.Bold)
                }
            }
        }
        2 -> Skin(2, modifier, 340f, 240f, toggle) {
            Column(Modifier.fillMaxSize().padding(start = 26.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    T("TRIP $page", 13f, CarbonRedText, FontWeight.Bold, family = Cond, spacing = 3f)
                    Spacer(Modifier.weight(1f))
                    T("DOJEZD ", 13f, CarbonMuted, family = Cond)
                    T("$range KM", 16f, Color.White, FontWeight.Bold, family = Cond)
                }
                Spacer(Modifier.height(16.dp))
                val parts = listOf(
                    ((tp?.distanceKm ?: 0) / 1000f), ((tp?.avgL100 ?: 0f) / 12f), ((tp?.avgKmh ?: 0) / 130f)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    vals.forEachIndexed { i, (label, v, unit) ->
                        Column(Modifier.weight(1f)) {
                            T(v, 46f, Color.White, FontWeight.Bold, family = Cond, italic = true, lineHeight = 1f)
                            T(unit.uppercase(), 13f, CarbonMuted, family = Cond, spacing = 1f, modifier = Modifier.padding(top = 4.dp))
                            Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF222327))) {
                                Box(Modifier.fillMaxWidth(parts[i].coerceIn(0f, 1f)).fillMaxHeight().background(CarbonRed))
                            }
                            T(label.uppercase(), 12f, Color(0xFF6D6F76), family = Cond, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Row { T("OKAMŽITĚ ", 13f, CarbonMuted, family = Cond); T("$inst L/100", 15f, Color.White, FontWeight.Bold, family = Cond) }
            }
        }
        3 -> Skin(3, modifier, 340f, 240f, toggle) {
            Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 22.dp)) {
                Row {
                    Cap("Trip 1", if (page == 1) MutedA else Color(0xFF3A4048))
                    Spacer(Modifier.width(10.dp))
                    Cap("Trip 2", if (page == 2) MutedA else Color(0xFF3A4048))
                }
                Spacer(Modifier.height(4.dp))
                for ((label, v, unit) in vals + Triple("Dojezd", range, "km")) {
                    Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        T(label, 15f, MinMuted)
                        Spacer(Modifier.weight(1f))
                        T(v, 24f, Color.White, FontWeight.Light)
                        Spacer(Modifier.width(4.dp))
                        T(unit, 13f, MinDim)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF15171A)))
                }
            }
        }
        4 -> Skin(4, modifier, 340f, 240f, toggle) {
            Column(
                Modifier.fillMaxSize().padding(18.dp).clip(RoundedCornerShape(10.dp)).background(LcdBg)
                    .border(1.dp, LcdLine, RoundedCornerShape(10.dp)).padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Row {
                    T((if (page == 1) "▮ " else "") + "TRIP 1", 13f, Amber.copy(alpha = if (page == 1) 0.9f else 0.45f), family = Mono)
                    Spacer(Modifier.weight(1f))
                    T((if (page == 2) "▮ " else "") + "TRIP 2", 13f, Amber.copy(alpha = if (page == 2) 0.9f else 0.45f), family = Mono)
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth()) {
                    for ((_, v, unit) in vals) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            T(v.replace(',', '.'), 34f, Amber, family = Mono, glow = Amber.copy(alpha = 0.6f))
                            T(unit, 12f, Amber.copy(alpha = 0.75f), family = Mono)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Canvas(Modifier.fillMaxWidth().height(1.dp)) {
                    drawLine(Color(0xFF5A3E12), Offset.Zero, Offset(size.width, 0f), size.height.coerceAtLeast(1f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                }
                Spacer(Modifier.height(10.dp))
                Row {
                    T("OKAMŽ. ${inst.replace(',', '.')} L", 14f, Amber, family = Mono)
                    Spacer(Modifier.weight(1f))
                    T("DOJEZD $range KM", 14f, Amber, family = Mono)
                }
            }
        }
        else -> Skin(5, modifier, 340f, 240f, toggle) {
            val tm = rememberTextMeasurerFixed()
            val part by animateFloatAsState(((tp?.avgL100 ?: 0f) / 10f).coerceIn(0f, 1f), tween(700), label = "avg")
            Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(130.dp)) {
                    scale(density * 130f / 120f, Offset.Zero) {
                        drawCircle(Color.White.copy(alpha = 0.14f), 48f, Offset(60f, 60f), style = Stroke(10f))
                        val g = Brush.horizontalGradient(listOf(AuroraTeal, AuroraViolet), 12f, 108f)
                        arc(g, 60f, 60f, 48f, -90f, 360f * part, 16f, alpha = 0.25f)
                        arc(g, 60f, 60f, 48f, -90f, 360f * part, 10f)
                    }
                    txt(tm, avgL, 65f, 73f, 28f, Color.White, weight = FontWeight.Light)
                    txt(tm, "l/100 km", 65f, 92f, 11f, Color.White.copy(alpha = 0.7f))
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Row(Modifier.padding(bottom = 12.dp)) {
                        AuroraChip("Trip 1", page == 1)
                        Spacer(Modifier.width(6.dp))
                        AuroraChip("Trip 2", page == 2)
                    }
                    for ((label, v, unit) in listOf(vals[0], vals[2], Triple("Dojezd", range, "km"), Triple("Okamžitě", inst, "l/100"))) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
                            T(label, 14f, Color.White.copy(alpha = 0.75f))
                            Spacer(Modifier.weight(1f))
                            T(v, 15f, Color.White, FontWeight.Medium)
                            Spacer(Modifier.width(3.dp))
                            T(unit, 12f, Color.White.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TripChip(text: String, on: Boolean, color: Color) {
    val shape = RoundedCornerShape(10.dp)
    var m = Modifier.clip(shape)
    if (on) m = m.border(1.5.dp, color, shape).background(color.copy(alpha = 0.08f))
    Box(m.padding(horizontal = 12.dp, vertical = 5.dp)) {
        T(text, 13f, if (on) color else color.copy(alpha = 0.7f), FontWeight.SemiBold, glow = if (on) color.copy(alpha = 0.5f) else null)
    }
}

@Composable
private fun AuroraChip(text: String, on: Boolean) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White.copy(alpha = 0.22f) else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) { T(text, 13f, Color.White.copy(alpha = if (on) 1f else 0.6f)) }
}
