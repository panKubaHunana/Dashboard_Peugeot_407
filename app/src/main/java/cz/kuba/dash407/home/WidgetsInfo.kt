package cz.kuba.dash407.home

import androidx.compose.foundation.layout.aspectRatio
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.data.AppsRepo
import cz.kuba.dash407.data.NowPlaying
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.data.DayForecast
import cz.kuba.dash407.data.Weather
import cz.kuba.dash407.ui.Czech
import cz.kuba.dash407.ui.FitText
import cz.kuba.dash407.ui.LocalLook
import cz.kuba.dash407.ui.Palette
import cz.kuba.dash407.ui.RoundButton
import cz.kuba.dash407.ui.WidgetCard
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Aktuální čas. Bez [seconds] se mění jen jednou za 10 sekund (vždy i na začátku minuty),
 * aby se kvůli hodinám nekreslil celý widget každou sekundu.
 */
@Composable
fun rememberNow(seconds: Boolean = false): State<LocalDateTime> = produceState(initialValue = LocalDateTime.now(), seconds) {
    val step = if (seconds) 1_000L else 10_000L
    while (true) {
        value = LocalDateTime.now()
        // Nejvýš po sekundě se zkontroluje, jestli se neposunuly hodiny rádia.
        val shown = System.currentTimeMillis() / step
        do delay(1_000L - System.currentTimeMillis() % 1_000L) while (System.currentTimeMillis() / step == shown)
    }
}

fun timeText(t: LocalDateTime, seconds: Boolean): String =
    t.format(DateTimeFormatter.ofPattern(if (seconds) "H:mm:ss" else "H:mm", Czech))

fun dateText(t: LocalDateTime): String = t.format(DateTimeFormatter.ofPattern("EEEE d. MMMM", Czech))
    .replaceFirstChar { it.uppercase() }

@Composable
fun ClockWidget(modifier: Modifier) {
    val look = LocalLook.current
    val now by rememberNow(look.seconds)
    WidgetCard(null, modifier, padding = 10.dp) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(timeText(now, look.seconds), Modifier.fillMaxWidth().weight(1f), weight = FontWeight.Bold, maxSp = 140f)
            Text(dateText(now), color = Palette.Muted, fontSize = 17.sp, maxLines = 1)
        }
    }
}

internal fun weatherIcon(code: Int?, day: Boolean): ImageVector = when (code) {
    0, 1 -> if (day) Icons.Filled.WbSunny else Icons.Filled.NightsStay
    2 -> Icons.Filled.WbCloudy
    3, 45, 48 -> Icons.Filled.Cloud
    71, 73, 75, 77, 85, 86 -> Icons.Filled.AcUnit
    95, 96, 99 -> Icons.Filled.Bolt
    null -> Icons.Filled.Cloud
    else -> Icons.Filled.Grain
}

/**
 * Přehrávač: barevný přechod (nebo obal alba), uprostřed ♪ a název skladby,
 * dole předchozí – přehrát – další přes celou šířku.
 */
@Composable
fun MediaWidget(modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val look = LocalLook.current
    val m by NowPlaying.state.collectAsState()
    val musicPkg by Prefs.musicApp.collectAsState()
    val shape = RoundedCornerShape(look.corner)
    Box(modifier.fillMaxSize().clip(shape)) {
        val art = m.art
        // 3.0.4: průhledné widgety – bez obalu alba i barevného přechodu, jen text a tlačítka na pozadí aplikace.
        if (look.card.alpha < 0.01f) {
            // nic
        } else if (art != null) {
            Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.8f)))))
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(Color(0xFF3D8FC4), Color(0xFF7466A6), Color(0xFFB8735E), Color(0xFF1A1414)))
                )
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.3f)))))
        }
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .clickable(enabled = !preview) {
                    val pkg = m.packageName
                    if (!m.allowed) UiBus.open(Panel.SETTINGS)
                    else if (pkg != null) AppsRepo.launch(context, pkg)
                    else if (musicPkg.isNotBlank()) AppsRepo.launch(context, musicPkg)
                }
                .padding(horizontal = 22.dp, vertical = 12.dp)
        ) {
            // 2.13: tři tlačítka se vejdou vedle sebe i v úzkém widgetu (velké + 2 × 0,86 = 2,72 × velké + 2 mezery 8 dp).
            val big = minOf(maxHeight * 0.36f, 76.dp, (maxWidth - 16.dp) / 2.72f).coerceAtLeast(32.dp)
            val small = big * 0.86f
            val titleSp = minOf(maxHeight.value * 0.13f, 32f).coerceAtLeast(16f)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                // 6.0.2: v průhledném vzhledu se obal alba ukáže jako čtvercový obrázek nad názvem
                // (dřív se v tomto vzhledu nezobrazoval vůbec, byl vidět jen název skladby).
                if (look.card.alpha < 0.01f && art != null && m.hasSession) {
                    Box(Modifier.fillMaxWidth().weight(1.1f).padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
                        Image(
                            art, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .clip(RoundedCornerShape(minOf(look.corner, 12.dp)))
                        )
                    }
                } else {
                    Spacer(Modifier.weight(1.1f))
                }
                val title = when {
                    !m.allowed -> "Povol přístup k oznámením"
                    !m.hasSession -> "Nic nehraje"
                    else -> m.title ?: "Neznámá skladba"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.size((titleSp * 1.1f).dp))
                    Text(title, color = Color.White, fontSize = titleSp.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TitleShadow)
                }
                val artist = m.artist
                if (m.hasSession && !artist.isNullOrBlank()) {
                    Text(artist, color = Color.White.copy(alpha = 0.85f), fontSize = (titleSp * 0.65f).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TitleShadow)
                }
                Spacer(Modifier.weight(0.5f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Icons.Filled.SkipPrevious, "Předchozí", size = small) { if (!preview) NowPlaying.previous() }
                    RoundButton(
                        if (m.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (m.playing) "Pozastavit" else "Přehrát", size = big, filled = true
                    ) {
                        if (!preview) {
                            if (!m.hasSession && musicPkg.isNotBlank()) AppsRepo.launch(context, musicPkg) else NowPlaying.playPause()
                        }
                    }
                    RoundButton(Icons.Filled.SkipNext, "Další", size = small) { if (!preview) NowPlaying.next() }
                }
                Spacer(Modifier.weight(0.15f))
            }
        }
    }
}

/** 2.13: stín pod názvem skladby, aby byl čitelný i přes světlý obal alba. */
private val TitleShadow = androidx.compose.ui.text.TextStyle(
    shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), androidx.compose.ui.geometry.Offset(0f, 2f), 6f)
)

@Composable
fun DockWidget(modifier: Modifier, preview: Boolean) {
    val context = LocalContext.current
    val apps by AppsRepo.apps.collectAsState()
    val favorites by Prefs.favorites.collectAsState()
    val shown = favorites.mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
    WidgetCard(null, modifier, padding = 8.dp) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val slots = shown.size + 1
            val vertical = maxHeight > maxWidth * 1.4f
            val byMain = (if (vertical) maxHeight else maxWidth) / slots
            val cross = if (vertical) maxWidth else maxHeight
            val icon = minOf(byMain * 0.8f, cross * 0.8f, 84.dp)
            val content: @Composable () -> Unit = {
                if (shown.isEmpty()) {
                    Text(
                        "Dok je prázdný – klepni na tužku a vyber aplikace",
                        color = Palette.Muted, fontSize = 15.sp, maxLines = 2,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
                for (app in shown) {
                    val bmp = app.icon
                    Box(
                        Modifier.size(icon).clip(CircleShape).background(Color.White.copy(alpha = 0.92f))
                            .clickable(enabled = !preview) { AppsRepo.launch(context, app.packageName) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (bmp != null) Image(bmp, app.label, Modifier.size(icon * 0.72f))
                        else Text(app.label.take(2), color = Color.Black, fontSize = 18.sp)
                    }
                }
                Box(
                    Modifier.size(icon * 0.7f).clip(CircleShape)
                        .clickable(enabled = !preview) {
                            UiBus.pickerTab = 1
                            UiBus.open(Panel.PICKER)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (shown.isEmpty()) Icons.Filled.Add else Icons.Filled.Edit, "Upravit dok", tint = Palette.Muted, modifier = Modifier.size(icon * 0.4f))
                }
            }
            if (vertical) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) { content() }
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { content() }
            }
        }
    }
}

/** Krátká hláška (např. „Na ploše není místo“). */
fun toast(context: android.content.Context, text: String) {
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}
