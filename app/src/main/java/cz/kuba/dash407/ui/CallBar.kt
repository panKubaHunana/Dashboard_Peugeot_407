package cz.kuba.dash407.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cz.kuba.dash407.data.CallPhase
import cz.kuba.dash407.data.CallState
import kotlinx.coroutines.delay

/** Same dark pill and large round buttons. Only verified controls are red/green. */
@Composable
fun BoxScope.CallBar() {
    val context = LocalContext.current
    val call by CallState.state.collectAsState()
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(call.connectedAt) {
        if (call.connectedAt > 0) {
            while (true) {
                now = android.os.SystemClock.elapsedRealtime()
                delay(1_000)
            }
        }
    }
    if (!call.active) return
    val shown = call.name ?: call.number ?: "Bluetooth telefon"
    val status = when {
        call.commandPending -> "Čekám na potvrzení telefonu…"
        else -> when (call.phase) {
            CallPhase.REQUESTED -> "Vytáčení předáno telefonu"
            CallPhase.UNCONFIRMED -> "Stav hovoru nepotvrzen"
            CallPhase.INCOMING -> "Příchozí hovor"
            CallPhase.REPORTED -> "Hovor · stav spojení neznámý"
            CallPhase.CONNECTED -> "Čas dle telefonu  " + formatCall((now - call.connectedAt).coerceAtLeast(0) / 1000)
            CallPhase.IDLE -> ""
        }
    }
    Row(
        Modifier.align(Alignment.TopCenter).zIndex(100f).padding(top = 10.dp, start = 12.dp, end = 12.dp)
            .fillMaxWidth().clip(RoundedCornerShape(34.dp)).background(Color(0xF51A1A1A)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(Color(0xFF3B4045)), contentAlignment = Alignment.Center) {
            val initial = shown.trim().take(1).uppercase().takeIf { it.firstOrNull()?.isLetter() == true }
            if (initial != null) Text(initial, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            else Icon(Icons.Filled.Phone, null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(shown, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val num = call.number?.takeIf { call.name != null }
            Text(listOfNotNull(num, status).joinToString(" · "), color = Color(0xFFBEC1C6), fontSize = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (call.phase == CallPhase.UNCONFIRMED || call.phase == CallPhase.REQUESTED) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { CallState.dismiss() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, "Skrýt lištu, nikoli ukončit hovor", tint = Color.White, modifier = Modifier.size(25.dp))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { CallState.openPhone(context) }.padding(4.dp)) {
            Icon(Icons.Filled.Phone, "Otevřít ovládání v telefonu rádia", tint = Color.White, modifier = Modifier.size(30.dp))
            Text("Telefon", color = Color.White, fontSize = 12.sp)
        }
        if (call.canHangUp) {
            CallButton(Icons.Filled.CallEnd, if (call.incoming) "Odmítnout hovor" else "Ukončit hovor",
                Color(0xFFBD1717), !call.commandPending) { CallState.hangUp(context) }
        }
        if (call.canAnswer && call.incoming) {
            CallButton(Icons.Filled.Phone, "Přijmout hovor", Color(0xFF13862F), !call.commandPending) { CallState.answer(context) }
        }
    }
}

@Composable
private fun CallButton(icon: ImageVector, label: String, color: Color, enabled: Boolean, click: () -> Unit) {
    Box(Modifier.size(68.dp).clip(CircleShape).background(if (enabled) color else color.copy(alpha = 0.4f))
        .clickable(enabled = enabled, onClick = click), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(37.dp))
    }
}

private fun formatCall(s: Long): String =
    if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
