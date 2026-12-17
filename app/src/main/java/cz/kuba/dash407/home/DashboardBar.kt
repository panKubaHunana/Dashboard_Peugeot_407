package cz.kuba.dash407.home

import android.content.Context
import android.content.Intent
import android.util.Log
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.vectorResource
import cz.kuba.dash407.R
import androidx.compose.ui.unit.dp
import cz.kuba.dash407.nav.Mapy
import cz.kuba.dash407.nav.MapyWindow

@Composable
fun DashboardBar() {
    val context = LocalContext.current
    fun launch(name: String, pkg: String) {
        UiBus.float = null
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) { toast(context, "$name není v rádiu nainstalovaný."); return }
        if (MapyWindow.supported(context) && MapyWindow.openPackage(context, pkg)) return
        // Freeform is optional on OEM radio. Follow the same native fallback as MapyWindow.open().
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Log.i("Dash407Diag", "Dashboard shortcut normal activity: $pkg")
        } catch (e: Exception) {
            Log.w("Dash407Diag", "Dashboard shortcut failed: $pkg ${e.javaClass.simpleName}")
            toast(context, "$name se nepodařilo otevřít.")
        }
    }
    fun volume(direction: Int) {
        val audio = context.getSystemService(AudioManager::class.java)
        if (audio == null || audio.isVolumeFixed) toast(context, "Hlasitost řídí přímo rádio.")
        else {
            try {
                Log.i("Dash407Diag", "Volume before=${audio.getStreamVolume(AudioManager.STREAM_MUSIC)} direction=$direction")
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            } catch (e: Exception) {
                Log.w("Dash407Diag", "Volume failed: ${e.javaClass.simpleName}")
                toast(context, "Hlasitost musí řídit přímo rádio.")
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(116.dp)) {
        val side = minOf(62.dp, maxWidth / 6)
        Row(Modifier.fillMaxWidth().align(Alignment.TopCenter), horizontalArrangement = Arrangement.Center) {
            BarKey("Zvýšit hlasitost", Icons.Filled.VolumeUp, Color.White, Modifier.size(48.dp), true) { volume(AudioManager.ADJUST_RAISE) }
            Spacer(Modifier.width(10.dp))
            BarKey("Snížit hlasitost", Icons.Filled.VolumeDown, Color.White, Modifier.size(48.dp), true) { volume(AudioManager.ADJUST_LOWER) }
        }
        Row(Modifier.fillMaxWidth().align(Alignment.BottomCenter), horizontalArrangement = Arrangement.SpaceAround) {
            BarKey("YouTube Music", Icons.Filled.PlayCircle, Color(0xFFFF485B), Modifier.offset(y = (-23).dp).size(side)) {
                launch("YouTube Music", "com.google.android.apps.youtube.music")
            }
            BarKey("Mapy.com", Icons.Filled.Navigation, Color(0xFF75D8FF), Modifier.offset(y = (-8).dp).size(side)) {
                launch("Mapy.com", Mapy.APP)
            }
            BarKey("Diagnostika", Icons.Filled.CarRepair, Color(0xFFABECEC), Modifier.size(side)) {
                UiBus.float = null
                UiBus.slot = Slot.DOWN
            }
            BarKey("Pitomeček", ImageVector.vectorResource(R.drawable.ic_chatgpt), Color(0xFFC9F6EE), Modifier.offset(y = (-8).dp).size(side)) {
                launch("ChatGPT", "com.openai.chatgpt")
            }
            BarKey("Kniha jízd – Statistika", Icons.Filled.MenuBook, Color(0xFFFFC56D), Modifier.offset(y = (-23).dp).size(side)) {
                UiBus.float = null
                UiBus.open(Panel.LOGBOOK_STATS)
            }
        }
    }
}

@Composable
private fun BarKey(label: String, icon: ImageVector, tint: Color, modifier: Modifier, round: Boolean = false, click: () -> Unit) {
    val shape = if (round) CircleShape else RoundedCornerShape(10.dp)
    Box(modifier.clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0xFF38444E), Color(0xFF151B22))))
        .border(1.5.dp, Color(0xFF89969F), shape)
        .clickable(role = Role.Button, onClick = click), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.fillMaxSize(0.55f), tint = tint)
    }
}
