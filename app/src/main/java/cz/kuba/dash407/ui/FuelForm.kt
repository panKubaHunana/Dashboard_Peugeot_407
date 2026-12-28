package cz.kuba.dash407.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.R
import cz.kuba.dash407.data.FuelLog
import cz.kuba.dash407.data.Odometer
import cz.kuba.dash407.data.Station

/**
 * Pojistka proti překlepu v tachometru: když se zadaný stav liší od známého o víc než
 * [Odometer.JUMP_KM], první klepnutí na Uložit jen upozorní a uloží se až druhým.
 */
class OdoCheck {
    private var asked by mutableStateOf<Int?>(null)
    private var jump by mutableStateOf<Int?>(null)

    /** True = smí se uložit; false = zobrazilo se upozornění a čeká se na druhé klepnutí. */
    fun confirm(km: Int?): Boolean {
        if (km == null || asked == km) return true
        jump = Odometer.jump(km)
        if (jump == null) return true
        asked = km
        return false
    }

    /** Upozornění pro právě zadaný stav, nebo null. */
    fun warning(km: Int?): String? = jump?.takeIf { km != null && asked == km }?.let {
        "To je o ${kmText(kotlin.math.abs(it))} ${if (it > 0) "víc" else "méně"} než známý stav. Když to sedí se štítem, klepni znovu."
    }
}

@Composable
fun rememberOdoCheck(key: Any? = null) = remember(key) { OdoCheck() }

/** Údaje o tankování – společné pro ruční zápis i pro nabídku u pumpy. */
class FuelForm(private val lastKm: Int?) {
    /** Předvyplněno odhadem z Knihy jízd, když dává smysl. */
    var km by mutableStateOf(Odometer.km()?.takeIf { lastKm == null || it > lastKm }?.toString() ?: "")
    var litres by mutableStateOf("")
    var price by mutableStateOf("")
    var full by mutableStateOf(true)
    val prefilled = km.isNotEmpty()
    val check = OdoCheck()

    val kmValue get() = km.toIntOrNull()
    val litresValue get() = parseNumber(litres)
    val priceValue get() = parseNumber(price)
    val kmTooLow get() = kmValue.let { it != null && lastKm != null && it <= lastKm }
    val valid get() = (kmValue ?: 0) > 0 && (litresValue ?: 0.0) > 0.0 && !kmTooLow

    /** Zapíše tankování; false = čeká se na potvrzení podezřelého stavu tachometru. */
    fun save(station: Station? = null): Boolean {
        val k = kmValue ?: return false
        val l = litresValue ?: return false
        if (!valid || !check.confirm(k)) return false
        FuelLog.add(k, l, priceValue ?: 0.0, full, station)
        return true
    }
}

@Composable
fun FuelFields(form: FuelForm, lastKm: Int?) {
    val numbers = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val warning = form.check.warning(form.kmValue)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = form.km, onValueChange = { form.km = it.filter { c -> c.isDigit() }.take(7) },
            label = { Text(stringResource(R.string.fuel_field_km)) }, singleLine = true, isError = form.kmTooLow || warning != null,
            supportingText = {
                when {
                    form.kmTooLow -> Text(stringResource(R.string.fuel_error_km, lastKm ?: 0))
                    warning != null -> Text(warning)
                    form.prefilled -> Text("Předvyplněno odhadem z Knihy jízd – oprav podle štítu")
                    lastKm != null -> Text(stringResource(R.string.fuel_last_km, lastKm))
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = form.litres, onValueChange = { form.litres = it.take(7) }, label = { Text("Litrů") },
                singleLine = true, keyboardOptions = numbers, modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = form.price, onValueChange = { form.price = it.take(8) }, label = { Text("Cena celkem Kč") },
                singleLine = true, keyboardOptions = numbers, modifier = Modifier.weight(1f)
            )
        }
        val l = form.litresValue ?: 0.0
        val p = form.priceValue ?: 0.0
        if (l > 0 && p > 0) Text("${decimal(p / l, 2)} Kč/l", color = Palette.Muted, fontSize = 14.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = form.full, onCheckedChange = { form.full = it })
            Text(stringResource(R.string.fuel_field_full))
        }
        Text(stringResource(R.string.fuel_full_hint), color = Palette.Muted, fontSize = 13.sp)
    }
}
