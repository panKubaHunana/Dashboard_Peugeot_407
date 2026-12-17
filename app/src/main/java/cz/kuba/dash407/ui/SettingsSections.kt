package cz.kuba.dash407.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.bar.TopBar
import cz.kuba.dash407.car.Dtc
import cz.kuba.dash407.car.Obd
import cz.kuba.dash407.data.AppearanceStore
import cz.kuba.dash407.data.DriveLog
import cz.kuba.dash407.data.FuelLog
import cz.kuba.dash407.data.FuelStops
import cz.kuba.dash407.data.GitHubExport
import cz.kuba.dash407.data.Opts
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.data.ServiceBook
import cz.kuba.dash407.data.ServiceKind
import cz.kuba.dash407.home.DtcSearchDialog
import cz.kuba.dash407.home.Panel
import cz.kuba.dash407.home.SliderRow
import cz.kuba.dash407.home.UiBus
import cz.kuba.dash407.home.toast
import cz.kuba.dash407.nav.Mapy
import cz.kuba.dash407.nav.Tiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

/** 4.0: nadpis skupiny v Nastavení. */
@Composable
internal fun GroupTitle(text: String) {
    Text(text, color = Palette.Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, top = 10.dp))
}

/** 4.0: nové, jednodušší Nastavení – pět skupin nahoře, systémové podrobnosti pod nimi. */
@Composable
fun SettingsSections() {
    WidgetsGroup()
    BehaviourGroup()
    ObdGroup()
    DiagnosticsGroup()
    LogbookGroup()
    ServiceGroup()
    GroupTitle("SYSTÉM A PŘIPOJENÍ")
}

@Composable
private fun WidgetsGroup() {
    val a by AppearanceStore.state.collectAsState()
    val context = LocalContext.current
    var presetDialog by remember { mutableStateOf(false) }
    var backedUp by remember { mutableStateOf(cz.kuba.dash407.home.LayoutStore.hasReferenceBackup()) }
    GroupTitle("WIDGETY")
    Card("Předloha Domů – kov", "Nativní testovací rozložení 17. 12.; původní widgety Domů zůstanou v záloze. Kontakty, kniha jízd a ostatní plochy se nemění.") {
        Button(onClick = { presetDialog = true }) { Text("Použít rozložení z předlohy") }
        if (backedUp) OutlinedButton(onClick = {
            val ok = cz.kuba.dash407.home.LayoutStore.restoreReferenceHome()
            backedUp = cz.kuba.dash407.home.LayoutStore.hasReferenceBackup()
            toast(context, if (ok) "Původní rozložení obnoveno" else "Obnovení se nezdařilo")
        }) { Text("Obnovit původní widgety Domů") }
    }
    if (presetDialog) androidx.compose.material3.AlertDialog(
        onDismissRequest = { presetDialog = false },
        title = { Text("Použít kovovou předlohu Domů?") },
        text = { Text("Změní se pouze rozložení widgetů Domů. Původní rozložení lze obnovit z tohoto nastavení.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            cz.kuba.dash407.home.LayoutStore.applyReferenceHome()
            backedUp = cz.kuba.dash407.home.LayoutStore.hasReferenceBackup()
            presetDialog = false
            if (backedUp) {
                AppearanceStore.update { it.copy(background = 7) }
                toast(context, "Předloha Domů nastavena")
            } else toast(context, "Zálohu se nepodařilo uložit; rozložení nezměněno")
        }) { Text("Použít") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { presetDialog = false }) { Text("Zrušit") } }
    )
    Card("Vzhled widgetů", "Platí pro všechny widgety najednou. Změna je hned vidět na ploše; styl jednotlivého widgetu změníš v úpravách plochy tlačítkem Vzhled.") {
        Text("Pozadí plochy", color = Palette.Text, fontSize = 16.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackgroundNames.forEachIndexed { i, name -> Pill(name, a.background == i) { AppearanceStore.update { it.copy(background = i) } } }
        }
        SliderRow("Průhlednost oken", "${100 - (a.cardAlpha * 100).roundToInt()} %", 1.2f - a.cardAlpha, 0.2f..1f) { v ->
            AppearanceStore.update { it.copy(cardAlpha = ((1.2f - v) * 20).roundToInt() / 20f) }
        }
        SliderRow("Zaoblené rohy", "${a.corner} dp", a.corner.toFloat(), 0f..36f) { v -> AppearanceStore.update { it.copy(corner = v.roundToInt()) } }
        SliderRow("Mezery mezi widgety", "${a.gap} dp", a.gap.toFloat(), 0f..20f) { v -> AppearanceStore.update { it.copy(gap = v.roundToInt()) } }
        Text("Písmo", color = Palette.Text, fontSize = 16.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((id, name) in FontChoices) Pill(name, a.font == id) { AppearanceStore.update { it.copy(font = id) } }
        }
        Text("Motiv", color = Palette.Text, fontSize = 16.sp)
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((id, name) in listOf("dark" to "Tmavý", "light" to "Světlý", "auto" to "Podle systému")) {
                Pill(name, a.theme == id) { AppearanceStore.update { it.copy(theme = id) } }
            }
        }
        Text("Světlý motiv je pro den, v noci oslňuje. Další volby (barva zvýraznění, nadpisy, animace) jsou v panelu Vzhled.", color = Palette.Muted, fontSize = 13.sp)
    }
}

@Composable
private fun BehaviourGroup() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val a by AppearanceStore.state.collectAsState()
    val topBar by TopBar.wanted.collectAsState()
    val sound by Opts.soundAlerts.flow.collectAsState()
    val mapyKey by Prefs.mapyKey.collectAsState()
    val home by Prefs.homeAddress.collectAsState()
    val work by Prefs.workAddress.collectAsState()
    val split by Prefs.splitScreen.collectAsState()
    var keyText by remember { mutableStateOf(mapyKey) }
    var showKey by remember { mutableStateOf(false) }
    var keyResult by remember { mutableStateOf<String?>(null) }
    var homeText by remember { mutableStateOf(home) }
    var workText by remember { mutableStateOf(work) }

    GroupTitle("CHOVÁNÍ APLIKACE")
    Card("Horní lišta a upozornění", "Horní lišta Dash 407 nahradí lištu rádia šesti tlačítky (Aplikace, Domů, skladby, Nastavení, Zpět). Pojistka: podržením Domů na 3 s se vypne. Povolení a stav lišty najdeš níže v části Systém.") {
        SwitchLine("Horní lišta Dash 407", topBar) { TopBar.setWanted(context, it) }
        SwitchLine("Zvukové výstrahy (dveře za jízdy, přehřátí, nízké napětí, nový chybový kód)", sound) { Opts.soundAlerts.set(it) }
        Text("Bez zvuku se výstraha ukáže jen jako krátké hlášení na obrazovce.", color = Palette.Muted, fontSize = 13.sp)
    }
    val autoStart by Opts.autoStart.flow.collectAsState()
    Card("Spuštění po zapnutí rádia", "Dash 407 se otevře sám po startu rádia i po probuzení displeje. Android 10 to dovolí jen s povoleným „Zobrazit přes jiné aplikace“. Pokud se Dash stejně neotevře, rádio ho nejspíš přebíjí vlastním spouštěčem – pak pomůže nastavení autostartu v továrním menu rádia.") {
        SwitchLine("Otevřít Dash 407 po zapnutí rádia", autoStart) { Opts.autoStart.set(it) }
        val overlay = cz.kuba.dash407.data.AutoStart.canDrawOverlays(context)
        Text(
            "Zobrazit přes jiné aplikace: " + if (overlay) "povoleno" else "NEpovoleno",
            color = if (overlay) Palette.Good else Palette.Amber, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp)
        )
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                try {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + context.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) { toast(context, "Nastavení se nepodařilo otevřít") }
            }, shape = RoundedCornerShape(16.dp)) { Text("Povolit zobrazení přes jiné aplikace", fontSize = 16.sp) }
        }
        val last = cz.kuba.dash407.data.AutoStart.last()
        Text("Poslední automatické spuštění: " + last.ifBlank { "zatím žádné" }, color = Palette.Muted, fontSize = 13.sp)
    }
    Card("Úvodní animace", "Lev Peugeot po zapnutí rádia. Styl animace vybereš v panelu Vzhled.") {
        SwitchLine("Přehrát po spuštění", a.intro) { v -> AppearanceStore.update { it.copy(intro = v) } }
        SliderRow("Délka úvodní animace", "${"%.1f".format(a.introSeconds)} s", a.introSeconds, 2f..8f) { v ->
            AppearanceStore.update { it.copy(introSeconds = (v * 2).roundToInt() / 2f) }
        }
    }
    Card("Mapy.com API klíč", "Klíč potřebuje mapa v Dash 407, hledání míst a plánování trasy. Zdarma ho získáš na developer.mapy.com (Můj účet › API klíče). Zůstává jen v rádiu. Hlasová navigace v aplikaci Mapy.com klíč nepotřebuje.") {
        OutlinedTextField(
            value = keyText, onValueChange = { keyText = it.trim() }, singleLine = true,
            label = { Text("API klíč") }, modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (showKey) "Skrýt klíč" else "Zobrazit klíč")
                }
            }
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                Prefs.setMapyKey(keyText)
                Tiles.clear()
                keyResult = "Ověřuji…"
                scope.launch { keyResult = withContext(Dispatchers.IO) { Tiles.test(keyText) } }
            }, shape = RoundedCornerShape(16.dp)) { Text("Uložit a ověřit", fontSize = 16.sp) }
            OutlinedButton(onClick = { Mapy.openWeb(context, "https://developer.mapy.com/") }, shape = RoundedCornerShape(16.dp)) { Text("Získat klíč", fontSize = 16.sp) }
        }
        keyResult?.let { Text(it, color = Palette.Muted, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp)) }
        SwitchLine("Otevírat Mapy.com v rozdělené obrazovce (zkušebně)", split) { Prefs.setSplitScreen(it) }
        if (!Mapy.isInstalled(context)) Text("Aplikace Mapy.com v rádiu není. Nainstaluj ji z Obchodu Play.", color = Palette.Amber, fontSize = 15.sp)
    }
    Card("Adresa Domů a Práce", "Cíle tlačítek Domů a Práce na widgetu Rychlá navigace. Stačí adresa, Mapy.com ji samy najdou. Cíle 3 a 4 upravíš podržením tlačítka přímo na widgetu.") {
        OutlinedTextField(value = homeText, onValueChange = { homeText = it }, singleLine = true, label = { Text("Domů") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(value = workText, onValueChange = { workText = it }, singleLine = true, label = { Text("Práce") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            Prefs.setHomeAddress(homeText.trim())
            Prefs.setWorkAddress(workText.trim())
            toast(context, "Cíle uloženy")
        }, shape = RoundedCornerShape(16.dp)) { Text("Uložit adresy", fontSize = 16.sp) }
    }
}

@Composable
private fun ObdGroup() {
    val context = LocalContext.current
    val cfg by Obd.config.collectAsState()
    val live by Obd.live.collectAsState()
    GroupTitle("OBD")
    Card("OBD adaptér", "Bluetooth nebo Wi-Fi adaptér ELM327 v diagnostické zásuvce. Čte otáčky, teploty, tlaky a chybové kódy z řídicí jednotky motoru. Adaptér se páruje v Nastavení Androidu › Bluetooth, tady se jen vybírá.") {
        val device = if (cfg.mode == "wifi") "Wi-Fi ${cfg.host}:${cfg.port}" else cfg.btName.ifBlank { "nevybráno" }
        Text("Zařízení: $device", color = Palette.Text, fontSize = 16.sp)
        Text("Stav spojení: ${live.status}", color = if (live.connected) Palette.Good else Palette.Muted, fontSize = 16.sp)
        Spacer(Modifier.height(6.dp))
        SliderRow("Frekvence obnovení dat", "každých ${cfg.intervalMs} ms", cfg.intervalMs.toFloat(), 200f..2000f) { v ->
            Obd.update { it.copy(intervalMs = (v / 100).roundToInt() * 100) }
        }
        Text("Kratší interval = plynulejší ručičky, ale levné adaptéry pak mohou vynechávat. Doporučeno 500 ms.", color = Palette.Muted, fontSize = 13.sp)
        SwitchLine("Připojit automaticky po spuštění", cfg.autoConnect) { v -> Obd.update { it.copy(autoConnect = v) } }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { if (live.connected || live.busy) Obd.disconnect() else Obd.connect(context) }, shape = RoundedCornerShape(16.dp)) {
                Text(if (live.connected || live.busy) "Odpojit" else "Připojit", fontSize = 16.sp)
            }
            OutlinedButton(onClick = { UiBus.open(Panel.OBD) }, shape = RoundedCornerShape(16.dp)) { Text("Výběr adaptéru a záznam", fontSize = 16.sp) }
        }
    }
}

@Composable
private fun DiagnosticsGroup() {
    val context = LocalContext.current
    val auto by Opts.diagAuto.flow.collectAsState()
    val notify by Opts.diagNotify.flow.collectAsState()
    val dtc by Dtc.state.collectAsState()
    var search by remember { mutableStateOf(false) }
    GroupTitle("DIAGNOSTIKA")
    Card("Chybové kódy a test vozu", "Dash 407 přes OBD přečte uložené chybové kódy (P0…, P1…) a stav autotestů řídicí jednotky. Mazání kódů najdeš přímo na widgetu Chybové kódy.") {
        SwitchLine("Spustit test automaticky 10 s po nastartování", auto) { Opts.diagAuto.set(it) }
        SwitchLine("Upozornit na nový chybový kód", notify) { Opts.diagNotify.set(it) }
        val summary = when {
            dtc.busy != null -> "Probíhá test…"
            dtc.codes == null -> "Test zatím neproběhl."
            dtc.codes!!.isEmpty() -> "Poslední test: bez chybových kódů."
            else -> "Poslední test: ${dtc.codes!!.joinToString()}"
        }
        Text(summary, color = Palette.Muted, fontSize = 15.sp, modifier = Modifier.padding(vertical = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (!Obd.requestDiag("read")) toast(context, "OBD adaptér není připojený")
            }, enabled = dtc.busy == null, shape = RoundedCornerShape(16.dp)) { Text("Spustit úplný test", fontSize = 16.sp) }
            OutlinedButton(onClick = { search = true }, shape = RoundedCornerShape(16.dp)) { Text("Databáze kódů", fontSize = 16.sp) }
        }
    }
    if (search) DtcSearchDialog { search = false }
}

@Composable
private fun LogbookGroup() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val logAuto by Opts.logAuto.flow.collectAsState()
    val minM by Opts.logMinM.flow.collectAsState()
    val every by Opts.exportEvery.flow.collectAsState()
    val gh by Opts.ghExport.flow.collectAsState()
    val repo by Opts.ghRepo.flow.collectAsState()
    val fuelAuto by FuelStops.enabled.collectAsState()
    val fuelRise by Opts.fuelRise.flow.collectAsState()
    val ghStatus by GitHubExport.status.collectAsState()
    var repoText by remember { mutableStateOf(repo) }
    var tokenText by remember { mutableStateOf(Opts.ghToken.value) }
    var showToken by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }

    GroupTitle("KNIHA JÍZD")
    Card("Zápis jízd", "Jízda = od nastartování do vypnutí motoru. Ukládá čas, trasu, tachometr a souřadnice startu a cíle.") {
        SwitchLine("Zapisovat jízdy automaticky", logAuto) { Opts.logAuto.set(it) }
        SliderRow("Nejkratší délka pro zápis", "$minM m", minM.toFloat(), 0f..1000f) { v -> Opts.logMinM.set((v / 50).roundToInt() * 50) }
        Text("Interval exportu do Excelu (uloží se do Stažené soubory/Dash407)", color = Palette.Text, fontSize = 16.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((id, name) in listOf("off" to "Vypnuto", "day" to "Denně", "week" to "Týdně", "month" to "Měsíčně")) {
                Pill(name, every == id) { Opts.exportEvery.set(id) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { UiBus.open(Panel.LOGBOOK) }, shape = RoundedCornerShape(16.dp)) { Text("Otevřít knihu jízd", fontSize = 16.sp) }
            OutlinedButton(onClick = {
                val list = DriveLog.entries.value
                if (list.isEmpty()) { toast(context, "Kniha jízd je zatím prázdná"); return@OutlinedButton }
                scope.launch {
                    try {
                        val uri = withContext(Dispatchers.IO) { DriveLog.exportXlsx(context, list, FuelLog.entries.value, "Kniha_jizd_${LocalDate.now()}.xlsx") }
                        share(context, uri, "Kniha jízd")
                    } catch (e: Exception) { toast(context, "Export se nepovedl: ${e.message ?: "neznámá chyba"}") }
                }
            }, shape = RoundedCornerShape(16.dp)) { Text("Sdílet / odeslat", fontSize = 16.sp) }
        }
    }
    Card("Export na GitHub po nastartování", "Minutu po nastartování nahraje knihu jízd (Excel) do tvého SOUKROMÉHO repozitáře na GitHubu. Do veřejného repozitáře Dash 407 nikdy nic nejde – pokud by zadané repo bylo veřejné, export se zastaví. Token vytvoříš na github.com › Settings › Developer settings › Fine-grained tokens: jen pro toto jedno repo, oprávnění Contents: Read and write. Token zůstává jen v rádiu.") {
        SwitchLine("Exportovat na GitHub po nastartování", gh) { Opts.ghExport.set(it) }
        OutlinedTextField(value = repoText, onValueChange = { repoText = it.trim() }, singleLine = true, label = { Text("Repozitář (uživatel/název)") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = tokenText, onValueChange = { tokenText = it.trim() }, singleLine = true,
            label = { Text("Token") }, modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showToken = !showToken }) {
                    Icon(if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (showToken) "Skrýt token" else "Zobrazit token")
                }
            }
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { Opts.ghRepo.set(repoText); Opts.ghToken.set(tokenText); toast(context, "Uloženo") }, shape = RoundedCornerShape(16.dp)) { Text("Uložit", fontSize = 16.sp) }
            OutlinedButton(onClick = {
                Opts.ghRepo.set(repoText); Opts.ghToken.set(tokenText)
                sending = true
                GitHubExport.now(context) { sending = false; toast(context, it) }
            }, enabled = !sending, shape = RoundedCornerShape(16.dp)) { Text(if (sending) "Odesílám…" else "Odeslat teď", fontSize = 16.sp) }
        }
        if (ghStatus.isNotBlank()) Text("Poslední export: $ghStatus", color = Palette.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }
    Card("Tankování", "Když auto stojí aspoň minutu u čerpací stanice (podle OpenStreetMap), Dash 407 nabídne zápis tankování s předvyplněným tachometrem.") {
        SwitchLine("Zapisovat tankování automaticky", fuelAuto) { FuelStops.setEnabled(it) }
        SwitchLine("Upozornit na nárůst spotřeby (o víc než 15 % nad průměr)", fuelRise) { Opts.fuelRise.set(it) }
    }
}

@Composable
private fun ServiceGroup() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val watch by Opts.serviceWatch.flow.collectAsState()
    var stk by remember { mutableStateOf(isoToCz(Opts.stkDate.value)) }
    var service by remember { mutableStateOf(isoToCz(Opts.serviceDate.value)) }
    Card("Servisní knížka", "Prohlídky, olej, filtry a brzdy. Po nastartování Dash 407 upozorní, když se blíží termín (méně než 30 dní nebo 1 000 km) nebo už uplynul.") {
        SwitchLine("Hlídat servisní prohlídky a STK", watch) { Opts.serviceWatch.set(it) }
        OutlinedTextField(value = service, onValueChange = { service = it }, singleLine = true, label = { Text("Nejbližší servis (např. 31. 3. 2027)") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(value = stk, onValueChange = { stk = it }, singleLine = true, label = { Text("Nejbližší STK (např. 15. 6. 2027)") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            val s = czToIso(service); val t = czToIso(stk)
            if (s == null || t == null) { toast(context, "Datum zadej jako den. měsíc. rok, např. 31. 3. 2027"); return@Button }
            Opts.serviceDate.set(s); Opts.stkDate.set(t)
            toast(context, "Termíny uloženy")
        }, shape = RoundedCornerShape(16.dp)) { Text("Uložit termíny", fontSize = 16.sp) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { UiBus.open(Panel.SERVICE) }, shape = RoundedCornerShape(16.dp)) { Text("Otevřít", fontSize = 16.sp) }
            OutlinedButton(onClick = { scope.launch { exportService(context, false) } }, shape = RoundedCornerShape(16.dp)) { Text("Excel", fontSize = 16.sp) }
            OutlinedButton(onClick = { scope.launch { exportService(context, true) } }, shape = RoundedCornerShape(16.dp)) { Text("Sdílet / odeslat", fontSize = 16.sp) }
        }
    }
}

private suspend fun exportService(context: Context, send: Boolean) {
    val entries = ServiceBook.entries.value
    if (entries.isEmpty()) { toast(context, "Servisní knížka je zatím prázdná"); return }
    try {
        val name = "Servisni_knizka_${LocalDate.now()}.xlsx"
        val uri = withContext(Dispatchers.IO) {
            val km = ServiceBook.currentKm(FuelLog.entries.value)
            val rows = entries.sortedBy { it.dateMs }.map {
                listOf<Any?>(ServiceBook.dateFormat.format(ServiceBook.dateOf(it.dateMs)), it.kind.label, it.km, it.price, it.note)
            } + listOf(listOf<Any?>()) + listOf(listOf<Any?>("Příští termíny")) + ServiceKind.values().map {
                val d = ServiceBook.due(it, km)
                listOf<Any?>(d.nextDate?.let { x -> ServiceBook.dateFormat.format(x) } ?: "", it.label, d.nextKm, null, "")
            }
            DriveLog.exportTable(context, name, "Servisní knížka", listOf(12, 24, 12, 12, 40), listOf("Datum", "Úkon", "Tachometr km", "Cena Kč", "Poznámka"), rows)
        }
        if (send) share(context, uri, "Servisní knížka") else toast(context, "Uloženo do Stažené soubory/Dash407/$name")
    } catch (e: Exception) {
        toast(context, "Export se nepovedl: ${e.message ?: "neznámá chyba"}")
    }
}

private fun share(context: Context, uri: Uri, subject: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(DriveLog.XLSX_MIME)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(send, "Odeslat: $subject").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        toast(context, "Rádio nemá aplikaci ke sdílení – soubor je ve Stažených souborech/Dash407")
    }
}


/** 2027-03-31 → 31. 3. 2027 */
private fun isoToCz(iso: String): String =
    try { if (iso.isBlank()) "" else ServiceBook.dateFormat.format(LocalDate.parse(iso)) } catch (e: Exception) { "" }

/** 31. 3. 2027 → 2027-03-31; prázdné = "" ; neplatné = null */
private fun czToIso(cz: String): String? {
    val t = cz.trim()
    if (t.isEmpty()) return ""
    val m = Regex("""(\d{1,2})\.\s*(\d{1,2})\.\s*(\d{4})""").matchEntire(t) ?: return null
    return try { LocalDate.of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt()).toString() } catch (e: Exception) { null }
}
