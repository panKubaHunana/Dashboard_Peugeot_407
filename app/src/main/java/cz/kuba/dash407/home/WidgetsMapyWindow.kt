package cz.kuba.dash407.home

import android.graphics.Rect
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.nav.Mapy
import cz.kuba.dash407.nav.MapyWindow
import cz.kuba.dash407.ui.LocalLook
import cz.kuba.dash407.ui.Palette
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val NavBlue = Color(0xFF3D9BFF)
private val OnGreen = Color(0xFF3DDC84)
private val OffRed = Color(0xFFFF4B4B)

/**
 * Plocha Navigace podle Meridianu: nahoře nadpis, uprostřed okno a dole velký vypínač.
 * Po zapnutí se do okna otevře plnohodnotná aplikace Mapy.com (plovoucí okno freeform).
 */
@Composable
fun MapyWindowWidget(modifier: Modifier, preview: Boolean) {
    val look = LocalLook.current
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val on by MapyWindow.on
    val status by MapyWindow.status
    // Poloha okna na obrazovce v pixelech (kam se otevře Mapy.com).
    val bounds = remember { mutableStateOf<Rect?>(null) }
    val inset = with(density) { 3.dp.toPx() }.roundToInt()

    fun open() {
        val b = bounds.value ?: return
        MapyWindow.open(context, b)
    }

    fun toggle() {
        if (preview) return
        if (!on) {
            MapyWindow.on.value = true
            if (!MapyWindow.supported(context) && MapyWindow.hasPermission(context)) {
                MapyWindow.status.value = MapyWindow.enable(context)
                return
            }
            open()
        } else {
            MapyWindow.on.value = false
            MapyWindow.status.value = null
            cz.kuba.dash407.nav.NavTrip.stop()
            MapyWindow.hide(context)
        }
    }

    if (!preview) {
        // 4.3: příchod na plochu Navigace nic nespouští – Mapy.com se otevřou jen vypínačem (nebo klepnutím do okna).
        // Odchod na jinou plochu: okno se schová, Mapy.com běží dál na pozadí.
        DisposableEffect(Unit) {
            // 4.6: výchozí stav plochy Navigace je vždy „Vypnuto“ – po odchodu se vypínač vrátí do vypnuto
            // (Mapy.com i s trasou běží dál na pozadí, vypínačem se otevřou znovu).
            onDispose {
                if (MapyWindow.on.value) {
                    MapyWindow.hide(context)
                    MapyWindow.on.value = false
                    MapyWindow.status.value = null
                }
            }
        }
    }

    val ring by animateColorAsState(if (on) OnGreen else OffRed, tween(400), label = "vypínač")
    val frame by animateColorAsState(if (on) NavBlue.copy(alpha = 0.75f) else Palette.Line, tween(400), label = "okno")

    BoxWithConstraints(modifier.fillMaxSize().clip(RoundedCornerShape(look.corner)).background(look.card)) {
        val small = maxHeight < 420.dp
        val btn = if (small) 40.dp else 46.dp
        Column(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 6.dp)) {
            // Záhlaví: nadpis vlevo a malý vypínač hned pod horní lištou vpravo
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("NAVIGACE", color = Palette.Text, fontSize = if (small) 16.sp else 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 2.sp)
                    Text(
                        "Mapy.com · " + if (on) "zapnuto" else "vypnuto",
                        color = Palette.Muted, fontSize = if (small) 11.sp else 13.sp
                    )
                }
                Box(
                    Modifier
                        .size(btn)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(ring.copy(alpha = 0.18f), ring.copy(alpha = 0.03f))))
                        .border(2.dp, ring, CircleShape)
                        .clickable(enabled = !preview) { toggle() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.PowerSettingsNew, if (on) "Vypnout navigaci" else "Zapnout navigaci", Modifier.size(btn * 0.5f), tint = ring)
                }
            }
            Spacer(Modifier.height(4.dp))
            // Okno, do kterého se otevře Mapy.com – zabírá všechno zbylé místo
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xEB080C12))
                    .border(BorderStroke(if (on) 2.dp else 1.dp, frame), RoundedCornerShape(22.dp))
                    .onGloballyPositioned { c ->
                        val p = c.positionInWindow()
                        val loc = IntArray(2)
                        view.rootView.getLocationOnScreen(loc)
                        val l = loc[0] + p.x.roundToInt()
                        val t = loc[1] + p.y.roundToInt()
                        bounds.value = Rect(l + inset, t + inset, l + c.size.width - inset, t + c.size.height - inset)
                    }
                    .clickable(enabled = on && !preview) { open() },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Outlined.Place, null,
                        Modifier.size(if (small) 56.dp else 120.dp),
                        tint = (if (on) NavBlue else Color(0xFFA9D2FF)).copy(alpha = if (on) 0.6f else 0.35f)
                    )
                    Text(
                        if (on) "Mapy.com běží v okně" else "Navigace je vypnutá",
                        color = Palette.Text, fontSize = if (small) 17.sp else 26.sp, fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        status ?: if (on) "Klepnutím okno ukážeš" else "Zapni ji tlačítkem vpravo nahoře",
                        color = if (status != null) Palette.Amber else Palette.Muted,
                        fontSize = if (small) 12.sp else 15.sp, textAlign = TextAlign.Center
                    )
                    if (on && status != null && !preview) {
                        Row(
                            Modifier.clip(RoundedCornerShape(16.dp)).background(Palette.Text.copy(alpha = 0.10f))
                                .clickable { Mapy.openApp(context) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Fullscreen, null, Modifier.size(22.dp), tint = Palette.Text)
                            Spacer(Modifier.size(8.dp))
                            Text("Otevřít na celou obrazovku", color = Palette.Text, fontSize = 15.sp)
                        }
                    }
                }
            }
            if (on) {
                Spacer(Modifier.height(6.dp))
                NavTripStrip(small)
            }
        }
    }
}

/** 4.1: pruh pod oknem Mapy.com – zbývá, celá trasa, odpočet a čas příjezdu. Klepnutí ukáže zdroj a text oznámení. */
@Composable
private fun NavTripStrip(small: Boolean) {
    val info by cz.kuba.dash407.nav.NavTrip.info.collectAsState()
    val notice by cz.kuba.dash407.nav.NavNotice.state.collectAsState()
    var raw by remember { mutableStateOf(false) }
    fun km(m: Double?) = when {
        m == null -> "–"
        m < 1000 -> "${(m / 10).roundToInt() * 10} m"
        m < 100_000 -> String.format(java.util.Locale("cs"), "%.1f km", m / 1000)
        else -> "${(m / 1000).roundToInt()} km"
    }
    fun dur(s: Int?) = when {
        s == null -> "–"
        s < 3600 -> "${(s + 59) / 60} min"
        else -> "${s / 3600} h ${(s % 3600) / 60} min"
    }
    val vs = if (small) 18.sp else 24.sp
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.Text.copy(alpha = 0.06f))
            .clickable { raw = !raw }.padding(horizontal = 12.dp, vertical = if (small) 8.dp else 12.dp)
    ) {
        Row(Modifier.fillMaxWidth()) {
            @Composable
            fun androidx.compose.foundation.layout.RowScope.Cell(label: String, value: String, color: Color = Palette.Text) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, color = Palette.Muted, fontSize = 12.sp, letterSpacing = 1.2.sp, maxLines = 1)
                    Text(value, color = color, fontSize = vs, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            Cell("ZBÝVÁ", km(info.remainingM), NavBlue)
            Cell("TRASA", km(info.totalM))
            Cell("ZA", dur(info.remainingS))
            Cell("PŘÍJEZD", info.arrival?.let { String.format("%d:%02d", it.hour, it.minute) } ?: "–", OnGreen)
        }
        if (raw) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Zdroj: " + (info.source ?: "zatím žádný (spusť navigaci z Rychlé navigace)") +
                    "\nOznámení Mapy.com: " + (notice?.let { listOfNotNull(it.title, it.text, it.sub).joinToString(" · ") } ?: "žádné"),
                color = Palette.Muted, fontSize = 12.sp
            )
        }
    }
}
