package cz.kuba.dash407.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.R
import cz.kuba.dash407.car.CarRepo
import cz.kuba.dash407.car.CarState
import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.data.Odometer
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.data.Weather
import cz.kuba.dash407.ui.Czech
import cz.kuba.dash407.ui.DASH
import cz.kuba.dash407.ui.FitText
import cz.kuba.dash407.ui.Palette
import cz.kuba.dash407.ui.WidgetCard
import cz.kuba.dash407.ui.decimal
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * Nové widgety 3.0.4 podle Kubových obrázků (19. 12. 2026): Peugeot 407SW, Hodiny a počasí, Počítač.
 * Stejné výpočty velikostí jako v sandboxu (navrh-widgety/js/widgets.js), 1 dp = 1 px.
 */

/** Tmavý broušený kov jako na předlohách: šikmý přechod a jemné vodorovné tahy. */
internal val MetalBrush = Brush.linearGradient(
    0f to Color(0xFF4A5563), 0.45f to Color(0xFF2C343F), 0.75f to Color(0xFF1F262F), 1f to Color(0xFF2A323D),
    start = Offset(0f, 0f), end = Offset(180f, 1000f)
)

internal val MetalStreaks: DrawScope.() -> Unit = {
    // Pevná „náhoda“, aby se tahy při překreslení nehýbaly.
    var seed = 407
    var y = 0f
    while (y < size.height) {
        seed = (seed * 1103515245 + 12345) and 0x7fffffff
        val r = (seed % 1000) / 1000f
        val c = if (r < 0.5f) Color.White.copy(alpha = 0.015f + r * 0.05f) else Color.Black.copy(alpha = 0.03f + (r - 0.5f) * 0.12f)
        drawLine(c, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        y += 1.5f + (seed % 3)
    }
}

private val CarOk = Color(0xFF2BD94A)
private val CarBad = Color(0xFFFF2A2A)
private val MetalText = Color(0xFFF2F5F9)
private val MetalLabel = Color(0xFFC9D1DC)

/** Poměr šířky a výšky auta otočeného přední částí doprava (car_407sw.png má 439 × 973 px). */
private const val CAR_RATIO = 973f / 439f

/** Velikost písma zadaná v dp (jako px v sandboxu): nastavení velikosti písma ji nemění. */
@Composable
private fun dpSp(v: Float): TextUnit = (v / LocalDensity.current.fontScale).sp

/** Stav vozu: [text, barva] pro výstrahy, napětí, ruční brzdu a světla. */
private data class CarStatus(
    val warn: Pair<String, Color>,
    val volts: Pair<String, Color>,
    val brake: Pair<String, Color>,
    val lights: Pair<String, Color>
)

private fun carStatus(car: CarState, labels: Map<Int, String>, none: Color): CarStatus {
    if (!car.linked) return CarStatus("BEZ DAT Z AUTA" to none, DASH to none, DASH to none, DASH to none)
    val ws = car.warnings.map { labels[it] ?: "Výstraha kód 0x%02X".format(it) }.toMutableList()
    val d = car.doors
    if (d != null && d.anyOpen) {
        val open = listOfNotNull(
            "dveře řidiče".takeIf { d.frontLeft }, "dveře spolujezdce".takeIf { d.frontRight },
            "zadní levé dveře".takeIf { d.rearLeft }, "zadní pravé dveře".takeIf { d.rearRight },
            "kufr".takeIf { d.tailgate }, "kapota".takeIf { d.bonnet }
        )
        ws.add("Otevřeno: " + open.joinToString(", "))
    }
    val warn = when (ws.size) {
        0 -> "ŽÁDNÉ VÝSTRAHY" to CarOk
        1 -> ws[0].uppercase(Czech) to CarBad
        else -> "Výstrahy: ${ws.size} – ${ws[0]}".uppercase(Czech) to CarBad
    }
    val v = car.volts
    // Palubní síť: 12,0–15,0 V v pořádku; méně = slabá baterie, víc = přebíjení.
    val volts = if (v == null) DASH to none else (decimal(v) + "V") to (if (v < 12.0 || v > 15.0) CarBad else CarOk)
    val brake = when (car.handbrake) {
        true -> "ZATAŽENO" to CarBad
        false -> "POVOLENO" to CarOk
        null -> DASH to none
    }
    // Světla musí v Česku svítit celoročně, proto vypnutá = problém.
    val lights = when (car.headlights) {
        true -> "ZAPNUTO" to CarOk
        false -> "VYPNUTO" to CarBad
        null -> DASH to none
    }
    return CarStatus(warn, volts, brake, lights)
}

@Composable
private fun StatusItem(label: String, value: Pair<String, Color>, f: Float, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = MetalText, fontSize = f.sp, lineHeight = (f * 1.2f).sp, maxLines = 1, softWrap = false)
        Text(
            value.first, color = value.second, fontSize = (f * 0.9f).sp, lineHeight = (f * 1.08f).sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
    }
}

/** Peugeot 407SW: výstrahy nahoře, auto shora uprostřed, dole napětí, ruční brzda a světla. */
@Composable
fun Peugeot407Widget(modifier: Modifier) {
    val car by CarRepo.state.collectAsState()
    val labels by cz.kuba.dash407.car.WarningLabels.labels.collectAsState()
    val st = carStatus(car, labels, Palette.Muted)
    // 3.0.4: klepnutí na widget nic nedělá (Kubovo zadání).
    WidgetCard(null, modifier, padding = 12.dp, brush = MetalBrush, decor = MetalStreaks) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val cw = maxWidth.value
            val ch = maxHeight.value
            val f = minOf(cw / 14f, ch / 10.5f, cw / 3f / 7.4f).coerceIn(8f, 60f)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                StatusItem("VÝSTRAHY VOZIDLA", st.warn, f, Modifier.fillMaxWidth())
                BoxWithConstraints(
                    Modifier.fillMaxWidth().weight(1f).padding(vertical = (f * 0.4f).dp),
                    contentAlignment = Alignment.Center
                ) {
                    var cH = maxHeight.value
                    var cW = cH * CAR_RATIO
                    if (cW > maxWidth.value) { cW = maxWidth.value; cH = cW / CAR_RATIO }
                    Box(Modifier.size(cW.dp, cH.dp), contentAlignment = Alignment.Center) {
                        // Obrázek je na výšku (příď nahoře); otočením o 90° míří příď doprava jako na předloze.
                        Image(
                            painterResource(R.drawable.car_407sw), "Peugeot 407 SW shora",
                            Modifier.requiredSize(cH.dp, cW.dp).rotate(90f), contentScale = ContentScale.Fit
                        )
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    StatusItem("NAPĚTÍ", st.volts, f, Modifier.weight(1f))
                    StatusItem("RUČNÍ BRZDA", st.brake, f, Modifier.weight(1f))
                    StatusItem("SVĚTLA", st.lights, f, Modifier.weight(1f))
                }
            }
        }
    }
}

/** Stav počasí slovy podle kódu WMO (Open-Meteo). */
private fun weatherText(code: Int?): String = when {
    code == null -> DASH
    code == 0 -> "Jasno"
    code == 1 -> "Skoro jasno"
    code == 2 -> "Polojasno"
    code == 3 -> "Zataženo"
    code == 45 || code == 48 -> "Mlha"
    code in 51..57 -> "Mrholení"
    code == 66 || code == 67 -> "Mrznoucí déšť"
    code in 61..65 -> if (code == 65) "Silný déšť" else "Déšť"
    code in 71..77 -> "Sněžení"
    code in 80..82 -> "Přeháňky"
    code == 85 || code == 86 -> "Sněhové přeháňky"
    code >= 95 -> "Bouřka"
    else -> DASH
}

/** Tlumené barvy ikon jako na předloze: šedomodrý mrak, modrý déšť. */
private fun weatherTintSoft(code: Int?, day: Boolean): Color = when (code) {
    0, 1 -> if (day) Color(0xFFFFD60A) else Color(0xFFB0BEC5)
    2, 3, 45, 48, null -> Color(0xFFA9B6C8)
    95, 96, 99 -> Color(0xFFFFB300)
    71, 73, 75, 77, 85, 86 -> Color(0xFFE3ECF5)
    else -> Color(0xFF5DA8F0)
}

/** Skleněná dlaždice (teplota, dny předpovědi). */
@Composable
private fun GlassTile(x: Float, y: Float, w: Float, h: Float, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape((minOf(w, h) * 0.12f).dp)
    Box(
        Modifier.offset(x.dp, y.dp).size(w.dp, h.dp).clip(shape)
            .background(Color.White.copy(alpha = 0.13f), shape)
            .border(1.5.dp, Color.White.copy(alpha = 0.22f), shape),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Hodiny a počasí: velký čas a datum, vedle (nebo pod) teplota, stav a předpověď na 5 dní. */
@Composable
fun ClockWeatherWidget(modifier: Modifier) {
    DisposableEffect(Unit) {
        Weather.acquire()
        onDispose { Weather.release() }
    }
    val w by Weather.state.collectAsState()
    val now by rememberNow()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // 3.0.4: klepnutí = aktualizovat počasí.
    WidgetCard(null, modifier, padding = 12.dp, onClick = {
        Weather.refresh()
        android.widget.Toast.makeText(ctx, "Aktualizuji počasí…", android.widget.Toast.LENGTH_SHORT).show()
    }, brush = MetalBrush, decor = MetalStreaks) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val cw = maxWidth.value
            val ch = maxHeight.value
            val wide = cw >= ch * 1.45f
            val clockW = if (wide) cw * 0.46f else cw
            val clockH = if (wide) ch else ch * 0.42f
            val dateSp = minOf(clockW / 13f, clockH / 6f).coerceIn(11f, 60f)
            val tt = timeText(now, false)
            val tPx = minOf((clockH - dateSp * 1.6f) * 0.95f, clockW / (tt.length * 0.56f)).coerceAtLeast(12f)
            // Čas co největší, datum hned pod ním; blok svisle uprostřed.
            Column(
                Modifier.size(clockW.dp, clockH.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                Text(tt, color = MetalText, fontSize = dpSp(tPx), lineHeight = dpSp(tPx * 1.02f), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                Text(dateText(now), color = MetalText, fontSize = dpSp(dateSp), lineHeight = dpSp(dateSp * 1.4f), fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
            }
            val rx = if (wide) clockW + cw * 0.03f else 0f
            val ry = if (wide) 0f else clockH + ch * 0.03f
            val rw = cw - rx
            val rh = ch - ry
            val temp = w.tempC
            if (temp == null) {
                Box(Modifier.offset(rx.dp, ry.dp).size(rw.dp, rh.dp), contentAlignment = Alignment.Center) {
                    Text(w.error ?: "Načítám počasí…", color = Palette.Muted, fontSize = dpSp((rw / 18f).coerceIn(12f, 30f)), textAlign = TextAlign.Center)
                }
                return@BoxWithConstraints
            }
            val days = w.days.take(5)
            val count = minOf(days.size, floor(rw / 50f).toInt()).coerceAtLeast(0)
            val gap = rw * 0.025f
            val topH = if (count > 0) rh * 0.46f else rh
            val foreH = rh - topH - gap
            val tSide = minOf(topH, rw * 0.36f)
            GlassTile(rx, ry, tSide, tSide) {
                FitText(
                    "${temp.roundToInt()}°", Modifier.fillMaxSize(), color = MetalText, maxSp = 999f,
                    weight = FontWeight.Light, widthPerChar = 0.55f, heightPart = 0.7f
                )
            }
            val icSz = minOf(tSide * 0.6f, (rw - tSide) * 0.35f)
            val condSp = minOf(tSide / 5f, (rw - tSide - icSz) / 7f).coerceIn(11f, 60f)
            Row(
                Modifier.offset((rx + tSide).dp, ry.dp).size((rw - tSide).dp, tSide.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(weatherIcon(w.code, w.isDay), null, tint = weatherTintSoft(w.code, w.isDay), modifier = Modifier.size(icSz.dp))
                Text(
                    weatherText(w.code), color = MetalText, fontSize = dpSp(condSp), lineHeight = dpSp(condSp * 1.1f),
                    fontWeight = FontWeight.Bold, maxLines = 2, modifier = Modifier.widthIn(max = (rw - tSide - icSz - 8f).coerceAtLeast(10f).dp)
                )
            }
            if (count > 0) {
                val tw = (rw - gap * (count - 1)) / count
                val fs = minOf(tw / 3.6f, foreH / 7f).coerceIn(9f, 60f)
                days.take(count).forEachIndexed { i, d ->
                    GlassTile(rx + i * (tw + gap), ry + topH + gap, tw, foreH) {
                        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                            Text(
                                d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Czech).replaceFirstChar { it.uppercase() },
                                color = MetalLabel, fontSize = dpSp(fs), fontWeight = FontWeight.Medium, maxLines = 1
                            )
                            Icon(weatherIcon(d.code, true), null, tint = weatherTintSoft(d.code, true), modifier = Modifier.size((fs * 1.9f).dp))
                            val maxSize = dpSp(fs * 1.15f)
                            val minSize = dpSp(fs * 0.9f)
                            Text(
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = MetalText, fontSize = maxSize, fontWeight = FontWeight.Bold)) {
                                        append(d.maxC?.let { "${it.roundToInt()}°" } ?: DASH)
                                    }
                                    append(" ")
                                    withStyle(SpanStyle(color = Color(0xFFAEB7C4), fontSize = minSize)) {
                                        append(d.minC?.let { "${it.roundToInt()}°" } ?: DASH)
                                    }
                                },
                                maxLines = 1, softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val KEY_COMPUTER_TRIP = "computer_trip"

/** Počítač: velká rychlost, tachometr, přepínač Trip 1 / Trip 2 a dole tři hodnoty podle zvoleného Tripu (6.8). */
@Composable
fun ComputerWidget(modifier: Modifier, preview: Boolean) {
    val car by CarRepo.state.collectAsState()
    val speed by Gps.speedKmh.collectAsState()
    val speedColor = rememberSpeedColor(speed)
    val now by rememberNow()
    var trip by remember { mutableIntStateOf(try { Prefs.shared().getInt(KEY_COMPUTER_TRIP, 1) } catch (e: Exception) { 1 }) }
    // Tachometr: z CAN boxu, jinak odhad (Odometer); obnoví se s hodinami.
    val odo = now.let { Odometer.km() }
    val t = if (trip == 2) car.trip2 else car.trip1
    // 3.0.4: klepnutí = okno pro zadání aktuálního stavu tachometru (stejné jako v Knize jízd).
    var askOdo by remember { mutableStateOf(false) }
    if (askOdo) cz.kuba.dash407.ui.OdometerDialog { askOdo = false }
    WidgetCard(null, modifier, padding = 12.dp, onClick = if (preview) null else ({ askOdo = true }), brush = MetalBrush, decor = MetalStreaks) {
        // 6.0.2: řádky bez pevné výšky a s výškou řádku podle písma – v rádiu (jiné měřítko písma
        // a výška řádku z motivu) se hodnoty dole ořezávaly. Velká rychlost bere jen zbylé místo.
        BoxWithConstraints(Modifier.fillMaxSize()) {
          androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.copy(
                lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified,
                letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified,
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)
            )
          ) {
            val cw = maxWidth.value
            val ch = maxHeight.value
            val lab = minOf(cw / 22f, ch / 18f).coerceIn(9f, 40f)
            // 6.0.2: hodnota dole se musí vejít do třetiny šířky, jinak přetékala do sousedního sloupce.
            // 6.8: nejdelší hodnoty jsou „11,8 l/100km“ a „12 485 km“, obě i s jednotkou.
            val v = minOf(lab * 2.1f, (cw / 3f - lab * 3.6f) / 1.95f, (cw / 3f - lab * 1.9f) / 3.1f).coerceAtLeast(lab)
            val teal = Color(0xFF2EC4C9)
            val blue = Color(0xFF8DB3E2)
            Column(Modifier.fillMaxSize()) {
                FitText(
                    speed?.toString() ?: DASH, Modifier.fillMaxWidth().weight(1f),
                    color = if (speed == null) Palette.Muted else speedColor,
                    maxSp = 999f, weight = FontWeight.Bold, widthPerChar = 0.6f, heightPart = 0.98f
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // Trip 1 / Trip 2 v řádku s číslem tachometru jako na předloze.
                    for (n in listOf(1, 0, 2)) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (n == 0) {
                                Text(
                                    odo?.let { String.format(Czech, "%,d", it) } ?: DASH, color = MetalText,
                                    fontSize = dpSp(v), fontWeight = FontWeight.Light, maxLines = 1, softWrap = false
                                )
                            } else {
                                val on = n == trip
                                val shape = RoundedCornerShape((lab * 0.6f).dp)
                                var m = Modifier.clip(shape)
                                if (on) {
                                    if (n == 2) m = m.background(Color(0xBF142240))
                                    m = m.border(1.5.dp, if (n == 1) teal else Color(0xFF3F8FD0), shape)
                                }
                                m = m.clickable(enabled = !preview) {
                                    trip = n
                                    try { Prefs.shared().edit().putInt(KEY_COMPUTER_TRIP, n).apply() } catch (e: Exception) { }
                                }
                                Text(
                                    "Trip $n", color = if (n == 1) teal else if (on) Color(0xFF8CC6FF) else blue,
                                    fontSize = dpSp(lab * 1.05f), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                                    modifier = m.padding(horizontal = (lab * 0.9f).dp, vertical = (lab * 0.35f).dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height((lab * 0.8f).dp))
                Row(Modifier.fillMaxWidth()) {
                    fun l100(x: Float?) = x?.let { decimal(it.toDouble()) } ?: DASH
                    val average = Triple("Průměrná\nspotřeba", l100(t?.avgL100), "l/100km")
                    val items = if (trip == 2) listOf(
                        average,
                        Triple("Vzdálenost\nTrip 2", t?.distanceKm?.let { String.format(Czech, "%,d", it) } ?: DASH, "km"),
                        Triple("Průměrná\nrychlost", t?.avgKmh?.toString() ?: DASH, "km/h")
                    ) else listOf(
                        Triple("Aktuální\nspotřeba", l100(car.instantL100), "l/100km"),
                        Triple("Dojezd", car.rangeKm?.toString() ?: DASH, "km"),
                        average
                    )
                    for ((label, value, unit) in items) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.height((lab * 2.4f).dp), contentAlignment = Alignment.Center) {
                                Text(
                                    label, color = MetalText, fontSize = dpSp(lab), lineHeight = dpSp(lab * 1.2f), maxLines = 2, softWrap = false,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                            Spacer(Modifier.height((lab * 0.4f).dp))
                            val big = dpSp(v)
                            val small = dpSp(lab * 0.9f)
                            Text(
                                buildAnnotatedString {
                                    withStyle(SpanStyle(fontSize = big, fontWeight = FontWeight.Light)) { append(value) }
                                    withStyle(SpanStyle(fontSize = small)) { append(" $unit") }
                                },
                                color = MetalText, maxLines = 1, softWrap = false
                            )
                        }
                    }
                }
            }
          }
        }
    }
}

private fun jizdWord(n: Int): String = when (n) {
    1 -> "jízda"
    2, 3, 4 -> "jízdy"
    else -> "jízd"
}

/** Kniha vozu (3.0.4): obsah plochy podle Kubova obrázku – tachometr, dnešní jízdy, poslední tankování, příští servis a tři tlačítka. */
@Composable
fun CarBookWidget(modifier: Modifier, preview: Boolean) {
    val drives by cz.kuba.dash407.data.DriveLog.entries.collectAsState()
    val fuel by cz.kuba.dash407.data.FuelLog.entries.collectAsState()
    val service by cz.kuba.dash407.data.ServiceBook.entries.collectAsState()
    val intervals by cz.kuba.dash407.data.ServiceBook.intervals.collectAsState()
    val now by rememberNow()
    val km = now.let { cz.kuba.dash407.data.ServiceBook.currentKm(fuel) }
    val dayStart = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    val today = drives.filter { it.start >= dayStart }
    val todayText = "${today.size} ${jizdWord(today.size)} · ${decimal(today.sumOf { it.distanceM } / 1000.0)} km"
    val last = fuel.maxByOrNull { it.at }
    val fuelText = last?.let {
        val d = java.time.Instant.ofEpochMilli(it.at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        "${d.dayOfMonth}. ${d.monthValue}. · ${decimal(it.litres)} l"
    } ?: DASH
    // service a intervals jen spouštějí přepočet po změně v knížce.
    val due = remember(service, intervals, km) { cz.kuba.dash407.data.ServiceBook.mostUrgent(km) }
    val serviceText = due?.let { d ->
        val m = d.remainingKm?.let { if (it >= 0) "zbývá ${cz.kuba.dash407.ui.kmText(it)}" else "o ${cz.kuba.dash407.ui.kmText(-it)} přes" }
            ?: d.remainingDays?.let { if (it >= 0) "za $it dní" else "o ${-it} dní přes" }
        d.kind.label + (m?.let { " · $it" } ?: "")
    } ?: DASH
    WidgetCard(null, modifier, padding = 14.dp, brush = MetalBrush, decor = MetalStreaks) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val cw = maxWidth.value
            val ch = maxHeight.value
            // Rozložení podle předlohy (obsah plochy ~ 740 × 640, šířka obsahu ~ 480); u = měřítko k ní.
            val u = minOf(cw / 480f, ch / 520f).coerceAtLeast(0.3f)
            val muted = Color(0xFFAEB7C4)
            @Composable
            fun Label(t: String, sz: Float, col: Color = muted) = Text(
                t.uppercase(Czech), color = col, fontSize = dpSp(sz), letterSpacing = dpSp(sz * 0.12f), maxLines = 1, softWrap = false
            )
            Column(Modifier.align(Alignment.TopStart)) {
                Text("KNIHA VOZU", color = MetalText, fontSize = dpSp(34 * u), lineHeight = dpSp(37 * u), fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text("Peugeot 407 SW · kniha jízd, tankování, servis", color = MetalLabel, fontSize = dpSp(14 * u), maxLines = 1)
            }
            Column(Modifier.fillMaxWidth().offset(y = (ch * 0.17f).dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Label("Stav tachometru", 12 * u)
                Spacer(Modifier.height((12 * u).dp))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = MetalText, fontSize = dpSp(30 * u), fontWeight = FontWeight.Bold)) {
                            append(km?.let { String.format(Czech, "%,d", it) } ?: "—")
                        }
                        withStyle(SpanStyle(color = muted, fontSize = dpSp(18 * u))) { append("  km") }
                    },
                    maxLines = 1, softWrap = false
                )
            }
            val rows = listOf(
                Triple(Color(0xFF4EA3F5), "Dnes", todayText),
                Triple(Color(0xFFF5A623), "Poslední tankování", fuelText),
                Triple(Color(0xFFB48CF5), "Příští servis", serviceText)
            )
            rows.forEachIndexed { i, (dot, label, value) ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = (cw * 0.07f).dp).offset(y = (ch * (0.37f + 0.12f * i)).dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size((12 * u).dp).clip(androidx.compose.foundation.shape.CircleShape).background(dot))
                    Spacer(Modifier.size((16 * u).dp))
                    Box(Modifier.weight(1f)) { Label(label, 13 * u, MetalLabel) }
                    Text(value, color = MetalText, fontSize = dpSp(17 * u), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
            val d = 92 * u
            val buttons = listOf(
                Triple(Color(0xFF4EA3F5), Icons.Filled.MenuBook, Panel.LOGBOOK),
                Triple(Color(0xFFF5A623), Icons.Filled.LocalGasStation, Panel.FUEL),
                Triple(Color(0xFFB48CF5), Icons.Filled.Build, Panel.SERVICE)
            )
            buttons.forEachIndexed { i, (col, ic, panel) ->
                val cx = cw / 2f + (i - 1) * 130 * u
                Box(
                    Modifier.offset((cx - d / 2f).dp, (ch - d - 6 * u).dp).size(d.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFF2A3340), Color(0xFF141A22))))
                        .border((2 * u).dp, col, androidx.compose.foundation.shape.CircleShape)
                        .clickable(enabled = !preview) { UiBus.open(panel) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(ic, null, tint = col, modifier = Modifier.size((40 * u).dp))
                }
            }
        }
    }
}
