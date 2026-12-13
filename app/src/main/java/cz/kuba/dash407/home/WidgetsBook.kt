package cz.kuba.dash407.home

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.data.DriveLog
import cz.kuba.dash407.data.FuelLog
import cz.kuba.dash407.data.Odometer
import cz.kuba.dash407.data.ServiceBook
import cz.kuba.dash407.data.Trip
import cz.kuba.dash407.ui.decimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private val BookBlue = Color(0xFF4FA3FF)
private val BookAmber = Color(0xFFFFB020)
private val BookViolet = Color(0xFFB48CFF)
private val BookMuted = Color(0xFFAEB8C5)

private fun groups(n: Int): String = NumberFormat.getIntegerInstance(Locale("cs", "CZ")).format(n)

/**
 * 4.4: plocha Diagnostika = Kniha vozu podle Meridianu. Nahoře stav tachometru, pod ním Dnes / Poslední tankování /
 * Příští servis a dole tři tlačítka, která otevírají Knihu jízd, Tankování a Servis.
 */
@Composable
fun BookOverviewWidget(modifier: Modifier, preview: Boolean) {
    val drives by DriveLog.entries.collectAsState()
    val fuel by FuelLog.entries.collectAsState()
    val trip by Trip.state.collectAsState()
    val services by ServiceBook.entries.collectAsState()
    val intervals by ServiceBook.intervals.collectAsState()
    val km = ServiceBook.currentKm(fuel) ?: Odometer.km()

    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val todays = drives.filter { java.time.Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() == today }
    val count = todays.size + if (trip.active) 1 else 0
    val meters = todays.sumOf { it.distanceM } + if (trip.active) trip.distanceM else 0.0
    val word = when (count) { 1 -> "jízda"; 2, 3, 4 -> "jízdy"; else -> "jízd" }
    val todayText = "$count $word · ${decimal(meters / 1000.0)} km"

    val last = fuel.maxByOrNull { it.at }
    val lastText = last?.let { ServiceBook.dateFormat.format(ServiceBook.dateOf(it.at)) + " · " + decimal(it.litres) + " l" } ?: "–"

    val due = remember(services, intervals, km) { ServiceBook.mostUrgent(km) }
    val dueText = due?.let { d ->
        d.kind.label + " · " + when {
            d.remainingKm != null -> if (d.remainingKm >= 0) groups(d.remainingKm) + " km" else "o " + groups(-d.remainingKm) + " km přes"
            d.remainingDays != null -> if (d.remainingDays >= 0) "za ${d.remainingDays} dní" else "o ${-d.remainingDays} dní přes"
            else -> ""
        }
    } ?: "–"

    BoxWithConstraints(modifier.fillMaxSize()) {
        val h = maxHeight
        val compact = h < 420.dp
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("KNIHA VOZU", color = Color(0xFFEEF2F6), fontSize = if (compact) 24.sp else 38.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
            Text("Peugeot 407 SW · kniha jízd, tankování, servis", color = BookMuted, fontSize = if (compact) 12.sp else 15.sp)
            Spacer(Modifier.weight(0.5f))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("STAV TACHOMETRU", color = BookMuted, fontSize = if (compact) 11.sp else 13.sp, letterSpacing = 2.sp)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(km?.let { groups(it) } ?: "—", color = Color(0xFFEEF2F6), fontSize = if (compact) 30.sp else 52.sp, fontWeight = FontWeight.Light, maxLines = 1)
                    Spacer(Modifier.width(6.dp))
                    Text("km", color = BookMuted, fontSize = if (compact) 14.sp else 20.sp, modifier = Modifier.padding(bottom = if (compact) 4.dp else 8.dp))
                }
            }
            Spacer(Modifier.height(if (compact) 8.dp else 18.dp))
            Column(Modifier.fillMaxWidth().padding(horizontal = if (compact) 4.dp else 28.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp)) {
                BookRow(BookBlue, "DNES", todayText, compact)
                BookRow(BookAmber, "POSLEDNÍ TANKOVÁNÍ", lastText, compact)
                BookRow(BookViolet, "PŘÍŠTÍ SERVIS", dueText, compact)
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 34.dp, Alignment.CenterHorizontally)) {
                val d = if (compact) 64.dp else 96.dp
                BookButton(Icons.Filled.Book, "Kniha jízd", BookBlue, d) { if (!preview) UiBus.open(Panel.LOGBOOK) }
                BookButton(Icons.Filled.LocalGasStation, "Tankování", BookAmber, d) { if (!preview) UiBus.open(Panel.FUEL) }
                BookButton(Icons.Filled.Build, "Servis", BookViolet, d) { if (!preview) UiBus.open(Panel.SERVICE) }
            }
            Spacer(Modifier.height(if (compact) 4.dp else 16.dp))
        }
    }
}

@Composable
private fun BookRow(color: Color, label: String, value: String, compact: Boolean) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(Color(0x8C2E3E52), Color(0x800C1017))))
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)), shape)
            .padding(horizontal = 22.dp, vertical = if (compact) 10.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(14.dp).shadow(8.dp, CircleShape, ambientColor = color, spotColor = color).clip(CircleShape).background(color))
        Spacer(Modifier.width(18.dp))
        Text(label, color = BookMuted, fontSize = if (compact) 12.sp else 14.sp, letterSpacing = 1.2.sp, maxLines = 1, modifier = Modifier.weight(1f))
        Text(value, color = Color(0xFFEEF2F6), fontSize = if (compact) 15.sp else 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1.4f))
    }
}

@Composable
private fun BookButton(icon: ImageVector, desc: String, color: Color, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size)
            .shadow(14.dp, CircleShape, ambientColor = color, spotColor = color.copy(alpha = 0.6f))
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color(0xFF2A3038), Color(0xFF11151A))))
            .border(2.5.dp, color.copy(alpha = 0.8f), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = color, modifier = Modifier.size(size * 0.42f))
    }
}
