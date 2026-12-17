package cz.kuba.dash407.home

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.car.CarRepo
import cz.kuba.dash407.car.Obd
import cz.kuba.dash407.data.AppearanceStore
import cz.kuba.dash407.data.AppsRepo
import cz.kuba.dash407.data.Brightness
import cz.kuba.dash407.data.FuelLog
import cz.kuba.dash407.data.NowPlaying
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.data.QuickDial
import cz.kuba.dash407.data.ServiceBook
import cz.kuba.dash407.data.Weather
import cz.kuba.dash407.nav.MapyWindow
import cz.kuba.dash407.ui.Czech
import cz.kuba.dash407.ui.Palette
import cz.kuba.dash407.ui.decimal
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Barvy doku (podle Kubových obrázků) a plovoucích oken (podle Meridianu)
// ---------------------------------------------------------------------------------------------

private val PhoneGreen = Color(0xFF3DDC84)
private val MusicRed = Color(0xFFFF3B4E)
private val NavBlue = Color(0xFF4FA3FF)
private val WeatherGold = Color(0xFFFFC531)
private val QuickGrey = Color(0xFFC9D2DD)
private val GlassTop = Color(0xF21C232C)
private val GlassBottom = Color(0xF50D1116)
private val GlassText = Color(0xFFF2F5F9)
private val GlassMuted = Color(0xFF93A1B0)

/** Čtyři ikony doku jako samostatné widgety. */
enum class DockKind { PHONE, MUSIC, NAV, WEATHER }

private fun DockKind.color(): Color = when (this) {
    DockKind.PHONE -> PhoneGreen
    DockKind.MUSIC -> MusicRed
    DockKind.NAV -> NavBlue
    DockKind.WEATHER -> WeatherGold
}

// Cesty ikon v souřadnicích 100 × 100 (vlastní kresba ve stylu Kubových obrázků).
private val HandsetPath by lazy {
    PathParser().parsePathString(
        "M33 24c3-2 6-1 8 2l5 8c1 2 1 5-1 7l-3 3c3 7 8 12 15 15l3-3c2-2 5-2 7-1l8 5c3 2 4 5 2 8l-3 4c-3 4-8 5-13 3-16-6-28-18-34-34-2-5-1-10 3-13z"
    ).toPath()
}
private val PinBlue by lazy { PathParser().parsePathString("M50 84C44 72 28 58 28 42a22 22 0 0 1 44 0C72 58 56 72 50 84z").toPath() }
private val PinGreen by lazy { PathParser().parsePathString("M50 84C44 72 28 58 28 42C28 36 31 30 35 26L50 44z").toPath() }
private val PinRed by lazy { PathParser().parsePathString("M35 26a22 22 0 0 1 22-7L50 44z").toPath() }
private val PinYellow by lazy { PathParser().parsePathString("M57 19a22 22 0 0 1 15 23H50z").toPath() }
private val CloudPath by lazy { PathParser().parsePathString("M26 74h40a15 15 0 0 0 0-30 21 21 0 0 0-40 4 13 13 0 0 0 0 26z").toPath() }
private val RoadPath by lazy { PathParser().parsePathString("M0 52c20-4 30 6 50 0s30-8 50-2").toPath() }

/** Nakreslí ikonu doku do čtverce [side] (v pixelech) se středem [center]. */
internal fun DrawScope.dockIcon(kind: DockKind, side: Float, center: Offset) {
    translate(center.x - side / 2f, center.y - side / 2f) {
        scale(side / 100f, side / 100f, pivot = Offset.Zero) {
            when (kind) {
                DockKind.PHONE -> {
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF8FE85A), Color(0xFF4CBF22)), center = Offset(50f, 30f), radius = 70f), 50f, Offset(50f, 50f))
                    drawPath(HandsetPath, Color.White)
                }
                DockKind.MUSIC -> {
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFFF3B4E), Color(0xFFE0001B)), center = Offset(50f, 30f), radius = 70f), 50f, Offset(50f, 50f))
                    drawCircle(Color.White, 25f, Offset(50f, 50f), style = Stroke(4f))
                    val tri = androidx.compose.ui.graphics.Path().apply { moveTo(43f, 38f); lineTo(43f, 62f); lineTo(63f, 50f); close() }
                    drawPath(tri, Color.White)
                }
                DockKind.NAV -> {
                    val r = androidx.compose.ui.geometry.CornerRadius(24f, 24f)
                    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2A2F36), Color(0xFF14171B))), cornerRadius = r)
                    val street = Color(0xFF3B424B)
                    for (y in listOf(30f, 72f)) drawLine(street, Offset(4f, y), Offset(96f, y), 5f)
                    for (x in listOf(28f, 74f)) drawLine(street, Offset(x, 4f), Offset(x, 96f), 5f)
                    val park = Color(0xFF2F5A3A)
                    drawRect(park, Offset(36f, 38f), Size(12f, 10f))
                    drawRect(park, Offset(80f, 80f), Size(12f, 12f))
                    drawRect(park, Offset(8f, 80f), Size(14f, 10f))
                    drawPath(RoadPath, Color(0xFFD9A520), style = Stroke(5f))
                    drawPath(PinBlue, Color(0xFF3A8BFF))
                    drawPath(PinGreen, Color(0xFF2FB34F))
                    drawPath(PinRed, Color(0xFFFF4A3A))
                    drawPath(PinYellow, Color(0xFFFFC21A))
                    drawCircle(Color(0xFF1B1F24), 8f, Offset(50f, 42f))
                }
                DockKind.WEATHER -> {
                    val r = androidx.compose.ui.geometry.CornerRadius(24f, 24f)
                    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF46A6FF), Color(0xFF1F6FE6))), cornerRadius = r)
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD84A), Color(0xFFFFA400)), center = Offset(58f, 34f), radius = 22f), 18f, Offset(63f, 40f))
                    drawPath(CloudPath, Brush.verticalGradient(listOf(Color(0xFFF4F9FF), Color(0xFFB9D6FF)), startY = 30f, endY = 74f), alpha = 0.93f)
                }
            }
        }
    }
}

/**
 * Ikona doku jako widget: klepnutí otevře plovoucí okno (Rychlá volba, YouTube Music, Počasí)
 * nebo aplikaci Mapy.com v plovoucím okně (Navigace – stejně jako plocha Navigace).
 */
@Composable
fun DockIconWidget(kind: DockKind, modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val navOn by MapyWindow.on
    val open = when (kind) {
        DockKind.PHONE -> UiBus.float == FloatWin.PHONE
        DockKind.MUSIC -> UiBus.float == FloatWin.MUSIC
        DockKind.WEATHER -> UiBus.float == FloatWin.WEATHER
        DockKind.NAV -> navOn
    }
    fun tap() {
        if (preview) return
        when (kind) {
            DockKind.PHONE -> UiBus.float = if (open) null else FloatWin.PHONE
            DockKind.MUSIC -> UiBus.float = if (open) null else FloatWin.MUSIC
            DockKind.WEATHER -> UiBus.float = if (open) null else FloatWin.WEATHER
            DockKind.NAV -> {
                UiBus.float = null
                MapyWindow.on.value = true
                MapyWindow.open(context, MapyWindow.defaultBounds(context))
            }
        }
    }
    fun long() {
        if (preview) return
        if (kind == DockKind.NAV && navOn) {
            MapyWindow.on.value = false
            MapyWindow.hide(context)
            toast(context, "Navigace v okně vypnutá")
        }
    }
    val glow = kind.color()
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * 0.84f
        Box(
            Modifier.size(side)
                .shadow(if (open) 22.dp else 12.dp, if (kind == DockKind.PHONE || kind == DockKind.MUSIC) CircleShape else RoundedCornerShape(side * 0.24f), ambientColor = glow, spotColor = if (open) glow else Color.Black)
                .combinedClickable(enabled = !preview, onClick = { tap() }, onLongClick = { long() })
        ) {
            Canvas(Modifier.fillMaxSize()) {
                dockIcon(kind, size.minDimension, center)
                if (open) {
                    val round = kind == DockKind.PHONE || kind == DockKind.MUSIC
                    if (round) drawCircle(Color.White.copy(alpha = 0.85f), size.minDimension / 2f - 2.dp.toPx(), style = Stroke(3.dp.toPx()))
                    else drawRoundRect(
                        Color.White.copy(alpha = 0.85f), Offset(2.dp.toPx(), 2.dp.toPx()), Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.22f), style = Stroke(3.dp.toPx())
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Rychlá volba – 4 tlačítka (podle Meridianu: tmavý disk se zeleným svítícím prstencem)
// ---------------------------------------------------------------------------------------------

/** Barvy kontaktů jako v aplikaci Kontakty v Androidu (barva podle jména, vždy stejná). */
private val ContactColors = listOf(
    0xFFDB4437, 0xFFE91E63, 0xFF9C27B0, 0xFF673AB7, 0xFF3F51B5, 0xFF4285F4, 0xFF039BE5,
    0xFF0097A7, 0xFF009688, 0xFF0F9D58, 0xFF689F38, 0xFFEF6C00, 0xFFFF5722, 0xFF757575
).map { Color(it) }

internal fun contactColor(name: String): Color = ContactColors[Math.floorMod(name.trim().lowercase().hashCode(), ContactColors.size)]

/** Počet kontaktů ve widgetu Rychlá volba vlevo na Domů. */
const val DIAL4_COUNT = 4

@Composable
fun QuickDial4Widget(modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val slots by QuickDial.slots.collectAsState()
    var pending by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) }
    val askCall = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pending?.let { QuickDial.call(context, it, granted) }
        pending = null
    }
    fun dial(number: String) {
        if (preview) return
        if (QuickDial.canCall(context)) QuickDial.call(context, number, true)
        else {
            pending = number
            askCall.launch(Manifest.permission.CALL_PHONE)
        }
    }
    // 4.0 (připomínky 13. 12.): zadaný kontakt = barevné kolečko s písmenem jako v Kontaktech Androidu,
    // volné tlačítko = šedé (vypnuté); bez popisků pod tlačítky.
    val panelShape = RoundedCornerShape(22.dp)
    val bare = cz.kuba.dash407.ui.LocalBare.current
    BoxWithConstraints(
        if (bare) modifier.fillMaxSize()
        else modifier.fillMaxSize().shadow(10.dp, panelShape, ambientColor = Color.Black, spotColor = Color.Black).clip(panelShape)
            .background(Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color(0x08FFFFFF)))),
        contentAlignment = Alignment.Center
    ) {
        val vertical = maxHeight >= maxWidth
        val footer = if (maxHeight >= 124.dp) 36.dp else 0.dp
        val bodyH = maxHeight - footer
        val cell = if (vertical) bodyH / DIAL4_COUNT else maxWidth / DIAL4_COUNT
        val labelH = 22.dp
        val disc = minOf(if (vertical) maxWidth * 0.8f else bodyH * 0.8f, cell - 12.dp - labelH, 88.dp).coerceAtLeast(28.dp)

        // 4.3: zadaný kontakt = plná zelená ikona sluchátka, volné tlačítko = obrys bez výplně;
        // nad ikonou je jméno kontaktu (u volného „Nezadáno“).
        @Composable
        fun Item(i: Int) {
            val c = slots.getOrNull(i)
            val shape = RoundedCornerShape(disc * 0.21f)
            val rim = Brush.sweepGradient(listOf(Color.White, Color(0xFF787D83), Color(0xFFDCE0E3), Color(0xFF555B60), Color.White))
            val face = if (c != null) Brush.verticalGradient(listOf(Color(0xFF69C638), Color(0xFF0C940C), Color(0xFF004D00)))
                else Brush.sweepGradient(listOf(Color(0xFFE9E9E9), Color(0xFF7B8183), Color(0xFFF9F9F9), Color(0xFF818588), Color(0xFFE9E9E9)))
            Column(Modifier.width(if (vertical) maxWidth else disc + 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    c?.name ?: "Nezadáno", color = if (c != null) Color.White else Color(0xFF7A828C),
                    fontSize = (disc.value * 0.2f).coerceIn(11f, 17f).sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.height(labelH)
                )
                Box(
                    Modifier.size(disc)
                        .shadow(7.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(shape).background(rim).padding((disc.value * 0.055f).dp)
                        .clip(shape).background(Color(0xFF15191C)).padding(2.dp)
                        .clip(shape).background(face)
                        .combinedClickable(
                            enabled = !preview,
                            onClick = { if (c != null) dial(c.number) else editing = i },
                            onLongClick = { editing = i }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (c != null) Icon(Icons.Filled.Phone, c.name, tint = Color.White, modifier = Modifier.size(disc * 0.5f))
                    else Icon(Icons.Filled.Phone, "Nastavit rychlou volbu ${i + 1}", tint = Color(0xFF2E9A2E), modifier = Modifier.size(disc * 0.5f))
                }
            }
        }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (vertical) Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
                for (i in 0 until DIAL4_COUNT) Item(i)
            } else Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until DIAL4_COUNT) Item(i)
            }
            if (footer > 0.dp) Box(Modifier.fillMaxWidth().height(footer).clip(RoundedCornerShape(8.dp))
                .background(Color(0x302E9A2E)).clickable(enabled = !preview) { QuickDial.openNativePhone(context) },
                contentAlignment = Alignment.Center) {
                Text("Telefon", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
    editing?.let { i -> SlotDialog(i, slots.getOrNull(i)) { editing = null } }
}

// ---------------------------------------------------------------------------------------------
// Plovoucí okna nad plochou Domů
// ---------------------------------------------------------------------------------------------

/** Hostitel plovoucích oken: ztmavení plochy, okno s animací, klepnutí mimo okno ho zavře. */
@Composable
fun FloatHost() {
    val current = UiBus.float
    var last by remember { mutableStateOf(current) }
    if (current != null) last = current
    AnimatedVisibility(
        visible = current != null,
        enter = fadeIn(tween(180)) + scaleIn(tween(220), initialScale = 0.94f),
        exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f)
    ) {
        val win = last ?: return@AnimatedVisibility
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = if (win == FloatWin.QUICK) 0.25f else 0.4f))
                .pointerInput(Unit) { detectTapGestures { UiBus.float = null } },
            contentAlignment = if (win == FloatWin.QUICK) Alignment.TopCenter else Alignment.Center
        ) {
            when (win) {
                FloatWin.PHONE -> PhoneWindow()
                FloatWin.MUSIC -> MusicWindow()
                FloatWin.WEATHER -> WeatherWindow()
                FloatWin.QUICK -> QuickWindow()
                FloatWin.REPORT -> ReportWindow()
            }
        }
    }
}

/** Rám plovoucího okna: kouřové sklo, barevný lem se září, nadpis a kulaté zavírací tlačítko. */
@Composable
private fun FloatFrame(
    title: String,
    subtitle: String?,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(30.dp)
    Column(
        modifier
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .fillMaxWidth()
            .shadow(28.dp, shape, ambientColor = color, spotColor = color.copy(alpha = 0.6f))
            .clip(shape)
            .background(Brush.verticalGradient(listOf(GlassTop, GlassBottom)))
            .border(1.5.dp, color.copy(alpha = 0.55f), shape)
            // Klepnutí do okna ho nezavře (jinak by ho zavřelo ztmavení pod ním).
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = GlassText, fontSize = 26.sp, fontWeight = FontWeight.Medium)
                if (subtitle != null) Text(subtitle, color = GlassMuted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.size(60.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xFF2A3038), Color(0xFF11151A))))
                    .border(2.dp, color, CircleShape)
                    .clickable { UiBus.float = null },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Close, "Zavřít", tint = GlassText, modifier = Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        content()
    }
}

/** Široké tlačítko v okně (dlaždice se jemným rámečkem). */
@Composable
private fun RowScope.WinButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(18.dp))
            .clickable { onClick() },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = GlassText, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = GlassText, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

// --- Rychlá volba ---

@Composable
private fun PhoneWindow() {
    val context = LocalContext.current
    val slots by QuickDial.slots.collectAsState()
    var pending by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) }
    val askCall = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pending?.let { QuickDial.call(context, it, granted) }
        pending = null
        UiBus.float = null
    }
    fun dial(number: String) {
        if (QuickDial.canCall(context)) {
            QuickDial.call(context, number, true)
            UiBus.float = null
        } else {
            pending = number
            askCall.launch(Manifest.permission.CALL_PHONE)
        }
    }
    FloatFrame("Rychlá volba", "Klepnutím vytočíš · podržením upravíš", PhoneGreen) {
        for (r in 0 until 2) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (col in 0 until 3) {
                    val i = r * 3 + col
                    Box(Modifier.weight(1f)) {
                        if (i < QuickDial.SLOTS) {
                            val c = slots.getOrNull(i)
                            DialTile(c?.name ?: "Volné místo", if (c != null) "Klepni a volej" else "Klepni a nastav", c?.let { initials(it.name) }) {
                                if (c != null) dial(c.number) else editing = i
                            }.also { }
                        } else {
                            DialTile("Kontakty", "Telefon v rádiu", null, icon = Icons.Filled.Contacts) {
                                if (!QuickDial.openContacts(context)) toast(context, "Vyber aplikaci telefonu v Nastavení › Telefon")
                                UiBus.float = null
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WinButton("Klávesnice", Icons.Filled.Dialpad) {
                try { context.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast(context, "Rádio nemá klávesnici telefonu") }
                UiBus.float = null
            }
            WinButton("Upravit kontakty", null) { editing = 0 }
        }
    }
    editing?.let { i -> SlotDialog(i, slots.getOrNull(i)) { editing = null } }
}

@Composable
private fun DialTile(
    title: String,
    sub: String,
    initials: String?,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .padding(14.dp)
    ) {
        Box(
            Modifier.size(56.dp).clip(CircleShape)
                .background(if (initials != null) PhoneGreen else PhoneGreen.copy(alpha = 0.12f))
                .border(2.dp, PhoneGreen.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            when {
                initials != null -> Text(initials, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                icon != null -> Icon(icon, null, tint = PhoneGreen, modifier = Modifier.size(28.dp))
                else -> Icon(Icons.Filled.Add, null, tint = PhoneGreen, modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(title, color = GlassText, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = GlassMuted, fontSize = 13.sp, maxLines = 1)
    }
}

// --- YouTube Music ---

@Composable
private fun MusicWindow() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { NowPlaying.refresh(context) }
    val m by NowPlaying.state.collectAsState()
    val musicApp by Prefs.musicApp.collectAsState()
    val appName = when (musicApp) {
        Prefs.YT_MUSIC -> "YouTube Music"
        Prefs.SPOTIFY -> "Spotify"
        else -> "Hudba"
    }
    FloatFrame("Právě hraje", appName, MusicRed) {
        if (!m.allowed) {
            Text("Dash 407 zatím nemá přístup k oznámením, takže nevidí, co hraje.", color = GlassMuted, fontSize = 16.sp)
            Spacer(Modifier.height(12.dp))
            Row { WinButton("Povolit přístup k oznámením") {
                try { context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
            } }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(130.dp).clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFFE0457B), Color(0xFF7C3AED), Color(0xFF2B8CEE)))),
                    contentAlignment = Alignment.Center
                ) {
                    val art = m.art
                    if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(56.dp))
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.title ?: if (m.hasSession) "Neznámá skladba" else "Nic nehraje", color = GlassText, fontSize = 24.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(m.artist ?: "", color = GlassMuted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                CtlButton(Icons.Filled.SkipPrevious, "Předchozí", 72.dp, false) { NowPlaying.previous() }
                Spacer(Modifier.width(26.dp))
                CtlButton(if (m.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (m.playing) "Pozastavit" else "Přehrát", 96.dp, true) {
                    if (m.hasSession) NowPlaying.playPause() else AppsRepo.launch(context, musicApp.ifBlank { Prefs.YT_MUSIC })
                }
                Spacer(Modifier.width(26.dp))
                CtlButton(Icons.Filled.SkipNext, "Další", 72.dp, false) { NowPlaying.next() }
            }
        }
        Spacer(Modifier.height(22.dp))
        Row {
            WinButton("Otevřít $appName") {
                AppsRepo.launch(context, musicApp.ifBlank { Prefs.YT_MUSIC })
                UiBus.float = null
            }
        }
    }
}

@Composable
private fun CtlButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, size: Dp, main: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(size)
            .then(if (main) Modifier.shadow(18.dp, CircleShape, ambientColor = MusicRed, spotColor = MusicRed) else Modifier)
            .clip(CircleShape)
            .background(if (main) MusicRed else Color.White.copy(alpha = 0.08f))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(size * 0.46f))
    }
}

// --- Počasí ---

@Composable
private fun WeatherWindow() {
    DisposableEffect(Unit) {
        Weather.acquire()
        onDispose { Weather.release() }
    }
    val w by Weather.state.collectAsState()
    val place = w.place?.let { if (w.approximate) "$it (bez GPS)" else it } ?: "Poloha vozu"
    FloatFrame("Počasí", place, WeatherGold) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(w.tempC?.let { "${it.roundToInt()}°" } ?: "–°", color = GlassText, fontSize = 84.sp, fontWeight = FontWeight.Light)
            Spacer(Modifier.width(14.dp))
            Icon(weatherIcon(w.code, w.isDay), null, tint = weatherTint(w.code, w.isDay), modifier = Modifier.size(84.dp))
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(Weather.describe(w.code), color = GlassText, fontSize = 21.sp, fontWeight = FontWeight.Medium, maxLines = 2)
                val extra = listOfNotNull(
                    w.feelsC?.let { "pocitově ${it.roundToInt()}°" },
                    w.windKmh?.let { "vítr ${it.roundToInt()} km/h" },
                    w.humidity?.let { "vlhkost $it %" }
                ).joinToString(" · ")
                if (extra.isNotEmpty()) Text(extra, color = GlassMuted, fontSize = 14.sp)
            }
        }
        if (w.error != null && w.tempC == null) Text(w.error ?: "", color = Palette.Amber, fontSize = 14.sp)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            w.days.take(5).forEachIndexed { i, d ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        if (i == 0) "Dnes" else d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Czech).replaceFirstChar { it.uppercase() },
                        color = Color(0xFFC8D2DE), fontSize = 15.sp
                    )
                    Icon(weatherIcon(d.code, true), null, tint = weatherTint(d.code, true), modifier = Modifier.size(34.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(d.maxC?.let { "${it.roundToInt()}°" } ?: "–", color = GlassText, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(4.dp))
                        Text(d.minC?.let { "${it.roundToInt()}°" } ?: "", color = GlassMuted, fontSize = 13.sp)
                    }
                    d.rainPct?.takeIf { it >= 20 }?.let { Text("☂ $it %", color = Color(0xFF6FB6FF), fontSize = 12.sp) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Open-Meteo podle polohy vozu", color = GlassMuted, fontSize = 12.sp)
    }
}

// --- Rychlé nastavení ---

/** Okno rychlého nastavení: jas obrazovky, den / noc a rychlý přehled o stavu auta. Po 8 s nečinnosti se schová. */
@Composable
private fun QuickWindow() {
    val context = LocalContext.current
    var touched by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(touched) {
        kotlinx.coroutines.delay(8_000)
        if (UiBus.float == FloatWin.QUICK) UiBus.float = null
    }
    val car by CarRepo.state.collectAsState()
    val obd by Obd.live.collectAsState()
    val look by AppearanceStore.state.collectAsState()
    val fuel by FuelLog.entries.collectAsState()
    val entries by ServiceBook.entries.collectAsState()
    val due = remember(entries, fuel) { ServiceBook.mostUrgent(ServiceBook.currentKm(fuel)) }
    var canWrite by remember { mutableStateOf(Brightness.canWrite(context)) }
    var bright by remember { mutableIntStateOf(Brightness.percent(context)) }
    val activity = context as? android.app.Activity

    fun setBright(p: Int) {
        bright = p.coerceIn(0, 100)
        if (!Brightness.set(context, bright)) {
            canWrite = false
            // Bez oprávnění aspoň jas okna Dash 407.
            activity?.window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = (0.02f + 0.98f * bright / 100f)
                w.attributes = lp
            }
        }
    }

    FloatFrame(
        "Rychlé nastavení", "Jas a přehled vozu", QuickGrey,
        Modifier.padding(top = 8.dp).pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    touched = System.currentTimeMillis()
                }
            }
        }
    ) {
        // Jas: kapslový posuvník (táhnutím nebo klepnutím).
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(40.dp))
                .background(Color(0xFF12161B))
                .pointerInput(Unit) {
                    detectTapGestures { o -> setBright((o.x / size.width * 100).roundToInt()) }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        setBright((change.position.x / size.width * 100).roundToInt())
                    }
                }
        ) {
            Box(
                Modifier.fillMaxHeight().width(maxWidth * (bright / 100f).coerceAtLeast(0.12f)).clip(RoundedCornerShape(40.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFFB07A1C), Color(0xFFF0B43C))))
            )
            Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LightMode, null, tint = Color.White, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Text("JAS", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp)
                Spacer(Modifier.weight(1f))
                Text("$bright %", color = Color.White, fontSize = 26.sp)
            }
        }
        if (!canWrite) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Jas se mění jen v Dash 407. Pro jas celého rádia povol „Změna nastavení systému“.",
                color = Palette.Amber, fontSize = 13.sp
            )
            Spacer(Modifier.height(6.dp))
            Row { WinButton("Povolit změnu jasu") { Brightness.askPermission(context) } }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((mode, label) in listOf("light" to "☀ Den", "auto" to "Automaticky", "dark" to "☾ Noc")) {
                val sel = look.theme == mode
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (sel) NavBlue.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f))
                        .border(1.dp, if (sel) NavBlue else Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                        .clickable { AppearanceStore.update { it.copy(theme = mode) } },
                    contentAlignment = Alignment.Center
                ) { Text(label, color = if (sel) Color(0xFFCFE0FF) else GlassText, fontSize = 15.sp) }
            }
        }
        Spacer(Modifier.height(20.dp))
        Text("STAV VOZU", color = GlassMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp)
        Spacer(Modifier.height(10.dp))
        val volts = car.volts ?: obd.volts
        val doorsOpen = car.doors?.anyOpen
        val tiles = listOf(
            Triple("NAPĚTÍ", volts?.let { decimal(it) + " V" } ?: "–", when {
                volts == null -> Status.UNKNOWN; volts < 11.8 -> Status.BAD; volts < 12.2 -> Status.WARN; else -> Status.OK
            } to (volts?.let { if (it >= 13.2) "dobíjí" else "baterie" } ?: "bez dat")),
            Triple("MOTOR", obd.coolantC?.let { "$it °C" } ?: "–", when {
                obd.coolantC == null -> Status.UNKNOWN; obd.coolantC!! >= 110 -> Status.BAD; obd.coolantC!! < 60 -> Status.WARN; else -> Status.OK
            } to (obd.coolantC?.let { if (it < 60) "studený" else if (it >= 110) "přehřátý" else "zahřátý" } ?: "OBD nepřipojeno")),
            Triple("DOJEZD", car.rangeKm?.let { "$it km" } ?: "–", when {
                car.rangeKm == null -> Status.UNKNOWN; car.rangeKm!! < 60 -> Status.WARN; else -> Status.OK
            } to (car.rangeKm?.let { if (it < 60) "natankuj" else "palivo OK" } ?: "bez dat")),
            Triple("DVEŘE", when (doorsOpen) { true -> "otevřené"; false -> "zavřené"; null -> "–" }, when (doorsOpen) {
                true -> Status.BAD; false -> Status.OK; null -> Status.UNKNOWN
            } to (when (car.handbrake) { true -> "ruční brzda zatažená"; false -> "ruční brzda uvolněná"; null -> "ruční brzda –" })),
            Triple("VÝSTRAHY", if (!car.linked) "–" else if (car.warnings.isEmpty()) "žádné" else "${car.warnings.size}", (if (!car.linked) Status.UNKNOWN else if (car.warnings.isEmpty()) Status.OK else Status.BAD) to (if (car.linked) "CAN box spojen" else "bez CAN boxu")),
            Triple("SERVIS", due?.remainingKm?.let { if (it >= 0) cz.kuba.dash407.ui.kmText(it) else "po termínu" } ?: due?.remainingDays?.let { "$it dní" } ?: "–", (if (due == null) Status.UNKNOWN else when (due.level.name) {
                "OK" -> Status.OK; "SOON" -> Status.WARN; else -> Status.BAD
            }) to (due?.kind?.label ?: "knížka prázdná"))
        )
        for (r in 0 until 2) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (col in 0 until 3) {
                    val (label, value, st) = tiles[r * 3 + col]
                    StatusTile(label, value, st.first, st.second, Modifier.weight(1f)) {
                        UiBus.float = null
                        UiBus.open(if (label == "SERVIS") Panel.SERVICE else if (label == "MOTOR") Panel.OBD else Panel.CAR)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        // Ukazatel, za jak dlouho se okno samo schová.
        AutoHideBar(touched)
    }
}

private enum class Status { OK, WARN, BAD, UNKNOWN }

@Composable
private fun StatusTile(label: String, value: String, status: Status, sub: String, modifier: Modifier, onClick: () -> Unit) {
    val dot = when (status) {
        Status.OK -> Color(0xFF2FE39A)
        Status.WARN -> Color(0xFFFFB020)
        Status.BAD -> Color(0xFFFF4B4B)
        Status.UNKNOWN -> Color(0xFF5D6773)
    }
    Column(
        modifier.clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.dp, if (status == Status.BAD) dot.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.07f), RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(label, color = GlassMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp, maxLines = 1)
        Text(value, color = GlassText, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).shadow(6.dp, CircleShape, ambientColor = dot, spotColor = dot).clip(CircleShape).background(dot))
            Spacer(Modifier.width(6.dp))
            Text(sub, color = Color(0xFFA9B6C3), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AutoHideBar(touched: Long) {
    val progress = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(touched) {
        progress.snapTo(1f)
        progress.animateTo(0f, tween(8_000, easing = androidx.compose.animation.core.LinearEasing))
    }
    Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.08f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress.value).background(NavBlue))
    }
}


// --- 4.7: Nahlásit problém ---

@Composable
private fun ReportWindow() {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val violet = Color(0xFFB48CFF)
    FloatFrame("Nahlásit problém", "Popiš vlastními slovy, co se stalo. Stačí pár vět.", violet) {
        if (result == "Odesláno") {
            Text("Hlášení je odeslané. Děkujeme!", color = GlassText, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            Text("Podíváme se na něj a opravíme to v nejbližší aktualizaci.", color = GlassMuted, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(14.dp))
            Row { WinButton("Zavřít") { UiBus.float = null } }
        } else {
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(1500); result = null },
                label = { Text("Co nefunguje nebo co by mělo být jinak?") },
                modifier = Modifier.fillMaxWidth().height(170.dp)
            )
            result?.let { Text(it, color = Palette.Amber, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WinButton("Zrušit") { UiBus.float = null }
                WinButton(if (busy) "Odesílám…" else "Odeslat") {
                    if (busy) return@WinButton
                    if (text.trim().length < 5) { result = "Napiš aspoň pár slov."; return@WinButton }
                    busy = true
                    cz.kuba.dash407.data.GitHubExport.report(text) { r -> busy = false; result = r }
                }
            }
        }
    }
}
