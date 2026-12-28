package cz.kuba.dash407.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.data.FuelLog
import cz.kuba.dash407.data.FuelStops

/**
 * Okno automatického tankování: „Tankoval jsi u …?“ s předvyplněným tachometrem.
 * Zapsat / Později (ukáže se znovu při další zastávce) / Netankoval jsem.
 */
@Composable
fun FuelPromptDialog() {
    val prompt by FuelStops.prompt.collectAsState()
    val p = prompt ?: return
    val refuels by FuelLog.entries.collectAsState()
    val lastKm = refuels.maxOfOrNull { it.odometerKm }
    val form = remember(p.at) { FuelForm(lastKm) }

    AlertDialog(
        onDismissRequest = { FuelStops.later() },
        icon = { Icon(Icons.Filled.LocalGasStation, null, tint = Palette.Amber, modifier = Modifier.size(34.dp)) },
        title = { Text("Tankoval jsi?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(p.station.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                FuelFields(form, lastKm)
            }
        },
        confirmButton = {
            Button(enabled = form.valid, onClick = { if (form.save(p.station)) FuelStops.saved() }) { Text("Zapsat") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { FuelStops.decline() }) { Text("Netankoval jsem") }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = { FuelStops.later() }) { Text("Později") }
            }
        }
    )
}
