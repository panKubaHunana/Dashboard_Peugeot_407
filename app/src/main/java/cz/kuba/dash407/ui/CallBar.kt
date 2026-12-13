package cz.kuba.dash407.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.data.CallState
import kotlinx.coroutines.delay

/**
 * Lišta probíhajícího hovoru nad všemi plochami: kdo, „Volám…“ nebo délka hovoru
 * a velké červené sluchátko pro zavěšení.
 */
@Composable
fun BoxScope.CallBar() {
    val context = LocalContext.current
    val call by CallState.state.collectAsState()
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(call.active) {
        while (call.active) {
            now = android.os.SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    val askManage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { CallState.hangUp(context) }

    AnimatedVisibility(
        visible = call.active,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp, start = 12.dp, end = 12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50.dp)).background(Color(0xF5000000))
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val shown = call.name ?: call.number ?: "Hovor"
            Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0xFF3B4045)), contentAlignment = Alignment.Center) {
                Text(shown.trim().take(1).uppercase().takeIf { it.firstOrNull()?.isLetter() == true } ?: "", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(shown, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val status = when {
                    call.connectedAt != 0L -> formatCall((now - call.connectedAt).coerceAtLeast(0) / 1000)
                    call.incoming -> "Příchozí hovor"
                    else -> "Volám…  " + formatCall((now - call.startedAt).coerceAtLeast(0) / 1000)
                }
                val num = if (call.name != null) call.number else null
                Text(
                    listOfNotNull(num, status).joinToString(" · "), color = Color(0xFF9AA0A6), fontSize = 19.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            // Zavřít lištu, když rádio konec hovoru nepozná (jen „Volám…“ bez spojení).
            if (call.connectedAt == 0L && !call.incoming) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable { CallState.dismiss() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Close, "Skrýt lištu hovoru", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(26.dp)) }
                Spacer(Modifier.width(6.dp))
            }
            Box(
                Modifier.size(80.dp).clip(CircleShape).background(Color(0xFFEF5350)).clickable {
                    if (CallState.canManageCalls(context)) CallState.hangUp(context)
                    else askManage.launch(Manifest.permission.ANSWER_PHONE_CALLS)
                },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.CallEnd, "Ukončit hovor", tint = Color.White, modifier = Modifier.size(42.dp))
            }
            if (call.incoming && call.connectedAt == 0L) {
                Spacer(Modifier.width(14.dp))
                Box(
                    Modifier.size(80.dp).clip(CircleShape).background(Color(0xFF4CBB6B)).clickable { CallState.answer(context) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Phone, "Přijmout hovor", tint = Color.White, modifier = Modifier.size(42.dp))
                }
            }
        }
    }
}

private fun formatCall(s: Long): String =
    if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
