package cz.kuba.dash407.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kuba.dash407.BuildConfig
import cz.kuba.dash407.R
import cz.kuba.dash407.car.Demo
import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.data.NowPlaying
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.home.LayoutStore
import cz.kuba.dash407.home.Panel
import cz.kuba.dash407.home.Slot
import cz.kuba.dash407.home.UiBus
import cz.kuba.dash407.nav.Mapy
import cz.kuba.dash407.nav.Tiles
import cz.kuba.dash407.service.DriveService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val demo by Prefs.demo.collectAsState()
    val gpsAllowed by Gps.allowed.collectAsState()
    val gpsOutage by Gps.outage.collectAsState()
    val media by NowPlaying.state.collectAsState()
    val mapyKey by Prefs.mapyKey.collectAsState()
    val home by Prefs.homeAddress.collectAsState()
    val work by Prefs.workAddress.collectAsState()
    val drive by Prefs.driveService.collectAsState()
    val navTarget by Prefs.navTarget.collectAsState()
    val googleKey by Prefs.googleKey.collectAsState()
    var googleText by remember { mutableStateOf(googleKey) }
    var googleResult by remember { mutableStateOf<String?>(null) }
    val navVoice by Prefs.navVoice.collectAsState()
    val navHeading by Prefs.navHeadingUp.collectAsState()
    val pages by LayoutStore.pages.collectAsState()
    var keyText by remember { mutableStateOf(mapyKey) }
    var showMapy by remember { mutableStateOf(false) }
    var showGoogle by remember { mutableStateOf(false) }
    var keyResult by remember { mutableStateOf<String?>(null) }
    var homeText by remember { mutableStateOf(home) }
    var workText by remember { mutableStateOf(work) }
    var confirmReset by remember { mutableStateOf(false) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        Gps.start(context)
        DriveService.start(context)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingCard(
            stringResource(R.string.settings_home_title),
            stringResource(R.string.settings_home_text),
            stringResource(R.string.settings_home_button)
        ) { open(context, Settings.ACTION_HOME_SETTINGS) }

        SettingCard(
            "Zvuk, volant a klimatizace", "Zkratky na původní aplikace rádia: DSP a ekvalizér, učení tlačítek na volantu, klimatizace a nastavení vozu.",
            "Otevřít zkratky"
        ) { UiBus.open(Panel.CARAPPS) }

        SettingCard(
            "OBD adaptér", "Bluetooth nebo Wi-Fi adaptér ELM327: otáčky, teplota motoru, tlak v sání a další data z řídicí jednotky.",
            "Otevřít nastavení OBD"
        ) { UiBus.open(Panel.OBD) }

        SettingCard(
            "Servisní knížka", "SPZ, VIN, motorizace, olej, filtry a brzdy s upozorněním na termín.",
            "Otevřít servisní knížku"
        ) { UiBus.open(Panel.SERVICE) }

        Card("Mapy.com", "Mapa v rádiu, hledání míst a plánování trasy používají REST API Mapy.com. " +
            "Bezplatný API klíč získáš na developer.mapy.com (Můj účet › API klíče). Klíč zůstává jen v rádiu. " +
            "Hlasová navigace běží v aplikaci Mapy.com a klíč nepotřebuje.") {
            OutlinedTextField(
                value = keyText, onValueChange = { keyText = it.trim() }, singleLine = true,
                label = { Text("API klíč") }, modifier = Modifier.fillMaxWidth(),
                // Klíč je skrytý tečkami; okem se dá dočasně zobrazit.
                visualTransformation = if (showMapy) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showMapy = !showMapy }) {
                        Icon(if (showMapy) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (showMapy) "Skrýt klíč" else "Zobrazit klíč")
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
                OutlinedButton(onClick = { Mapy.openWeb(context, "https://developer.mapy.com/") }, shape = RoundedCornerShape(16.dp)) {
                    Text("Získat klíč", fontSize = 16.sp)
                }
            }
            keyResult?.let { Text(it, color = Palette.Muted, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.height(8.dp))
            // 6.0.3: rozdělená obrazovka a plovoucí okna zrušeny – Mapy.com se otevírají vždy přes celou obrazovku.
            val freeform = remember { Mapy.freeformStatus(context) }
            Text(freeform + ". Mapy.com se otevírají vždy přes celou obrazovku. Když Mapy.com při navigaci ukazují malé okno " +
                "přes Dash 407 (Obraz v obraze), vypni ho v informacích o aplikaci Mapy.com › Rozšířená nastavení › Obraz v obraze.",
                color = Palette.Muted, fontSize = 15.sp)
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = { Mapy.openAppInfo(context) }, shape = RoundedCornerShape(16.dp)) {
                Text("Mapy.com – informace o aplikaci", fontSize = 16.sp)
            }
            if (!Mapy.isInstalled(context)) {
                Text("Aplikace Mapy.com v rádiu není. Nainstaluj ji z Obchodu Play.", color = Palette.Amber, fontSize = 15.sp)
            }
        }

        val autoFuel by cz.kuba.dash407.data.FuelStops.enabled.collectAsState()
        Card("Automatické tankování", "Když auto stojí aspoň minutu u čerpací stanice (podle OpenStreetMap), Dash 407 nabídne zápis tankování s předvyplněným tachometrem. Okno zmizí při rozjezdu a ukáže se ještě jednou při další zastávce.") {
            SwitchLine("Nabízet zápis tankování u pumpy", autoFuel) { cz.kuba.dash407.data.FuelStops.setEnabled(it) }
        }

        BarsCard()

        // 6.0.2: spuštění po zapnutí rádia (v řadě 6.0 chybělo).
        var autoOn by remember { mutableStateOf(cz.kuba.dash407.data.AutoStart.enabled()) }
        var overlayOk by remember { mutableStateOf(cz.kuba.dash407.data.AutoStart.canDrawOverlays(context)) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            while (true) { kotlinx.coroutines.delay(2000); overlayOk = cz.kuba.dash407.data.AutoStart.canDrawOverlays(context) }
        }
        Card("Spuštění po zapnutí rádia", "Dash 407 se sám otevře po startu rádia a po probuzení displeje. Android to dovolí jen s povolením „Zobrazit přes jiné aplikace“.") {
            SwitchLine("Otevřít Dash 407 po zapnutí rádia", autoOn) { autoOn = it; cz.kuba.dash407.data.AutoStart.setEnabled(it) }
            Text(
                "Zobrazit přes jiné aplikace: " + (if (overlayOk) "povoleno" else "NEPOVOLENO – bez toho se Dash sám neotevře"),
                color = if (overlayOk) Palette.Muted else Palette.Amber, fontSize = 13.sp
            )
            if (!overlayOk) {
                Row(Modifier.padding(vertical = 6.dp)) {
                    cz.kuba.dash407.ui.Pill("Povolit", false) {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + context.packageName))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (e: Exception) {
                            try { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e2: Exception) { }
                        }
                    }
                }
            }
            val last = cz.kuba.dash407.data.AutoStart.last()
            Text("Poslední automatické spuštění: " + last.ifBlank { "zatím žádné" }, color = Palette.Muted, fontSize = 13.sp)
            // 6.0.4: rádio má vlastní volbu spouštěče, na tu z Androidu se po startu neptá.
            var radioHome by remember { mutableStateOf(cz.kuba.dash407.car.RadioLauncher.current()) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                while (true) { kotlinx.coroutines.delay(2000); radioHome = cz.kuba.dash407.car.RadioLauncher.current() }
            }
            radioHome?.let { home ->
                val mine = home == context.packageName
                Text(
                    "Spouštěč nastavený v rádiu: " + (if (mine) "Dash 407" else "$home – rádio po startu otevře tuto aplikaci místo Dash 407"),
                    color = if (mine) Palette.Muted else Palette.Amber, fontSize = 13.sp
                )
                Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!mine) cz.kuba.dash407.ui.Pill("Nastavit Dash 407 v rádiu", false) { cz.kuba.dash407.car.RadioLauncher.useDash(context) }
                    else if (cz.kuba.dash407.car.RadioLauncher.original() != null) {
                        cz.kuba.dash407.ui.Pill("Vrátit původní spouštěč", false) { cz.kuba.dash407.car.RadioLauncher.giveBack(context) }
                    }
                }
                Text("Rádio se po změně může samo restartovat.", color = Palette.Muted, fontSize = 13.sp)
            }
        }

        var phoneInfo by remember { mutableStateOf<String?>(null) }
        var choosePhone by remember { mutableStateOf(false) }
        Card("Telefon a kontakty", "Rychlá volba čte kontakty uložené v rádiu. Telefonní seznam z mobilu má rádio jen ve své aplikaci pro Bluetooth – tu otevírá tlačítko Kontakty.") {
            val apps by cz.kuba.dash407.data.AppsRepo.apps.collectAsState()
            val pkg = cz.kuba.dash407.data.QuickDial.phoneApp()
            Text(
                "Aplikace pro telefon: " + (apps.firstOrNull { it.packageName == pkg }?.label ?: if (pkg.isBlank()) "nevybráno" else pkg),
                color = Palette.Text, fontSize = 15.sp
            )
            phoneInfo?.let { Text(it, color = Palette.Muted, fontSize = 13.sp) }
            // 6.0.10: průběh posledních hovorů (bez jmen a čísel).
            val calls by cz.kuba.dash407.data.CallLog.lines.collectAsState()
            androidx.compose.runtime.LaunchedEffect(Unit) { cz.kuba.dash407.data.CallLog.load() }
            Text("Průběh posledních hovorů:\n" + calls.ifEmpty { listOf("zatím žádný") }.joinToString("\n"), color = Palette.Muted, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { choosePhone = true }, shape = RoundedCornerShape(16.dp)) { Text("Vybrat aplikaci") }
                OutlinedButton(onClick = {
                    val n = cz.kuba.dash407.data.QuickDial.allContacts(context).size
                    val h = cz.kuba.dash407.data.QuickDial.callHandler(context)
                    phoneInfo = "Kontakty čitelné v rádiu: $n" + (if (!cz.kuba.dash407.data.QuickDial.canRead(context)) " (chybí povolení Kontakty)" else "") +
                        " · Volání obslouží: " + (h ?: "žádná aplikace") + "\n" + cz.kuba.dash407.data.CallState.diagnostics(context)
                }, shape = RoundedCornerShape(16.dp)) { Text("Zkontrolovat") }
            }
        }
        if (choosePhone) PhoneAppDialog { choosePhone = false }

        Card("Navigace", "Navigace krok za krokem přímo v Dash 407: mapa Mapy.com, trasa a české pokyny z otevřeného routeru Valhalla (OpenStreetMap), hlas z převodu textu na řeč v rádiu. " +
            "Když jednotka nemá českou řeč, nainstaluj „Převod textu na řeč Google“ a v nastavení Androidu zvol češtinu.") {
            Text("Tlačítko Navigovat spustí navigaci v:", color = Palette.Text, fontSize = 16.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((id, name) in cz.kuba.dash407.nav.ExternalNav.targets) {
                    val ok = cz.kuba.dash407.nav.ExternalNav.installed(context, id)
                    Pill(if (ok) name else "$name (není)", navTarget == id) { Prefs.setNavTarget(id) }
                }
            }
            Spacer(Modifier.height(8.dp))
            SwitchLine("Hlasové pokyny", navVoice) { Prefs.setNavVoice(it) }
            SwitchLine("Mapa natočená po směru jízdy", navHeading) { Prefs.setNavHeadingUp(it) }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = { cz.kuba.dash407.nav.NavEngine.say("Za 300 metrů odbočte vpravo.") }, shape = RoundedCornerShape(16.dp)) {
                Text("Vyzkoušet hlas", fontSize = 16.sp)
            }
            if (!cz.kuba.dash407.nav.NavEngine.voiceAvailable()) {
                Text("Česká řeč zatím není připravená nebo v rádiu chybí.", color = Palette.Amber, fontSize = 14.sp)
            }
        }

        Card("Google mapy", "Podklady Google (mapa, satelit, terén) přes oficiální Map Tiles API. Klíč vytvoříš v Google Cloud Console: " +
            "založ projekt, připoj fakturační účet, zapni „Map Tiles API“ a vytvoř API klíč. Prvních 100 000 dlaždic měsíčně je zdarma, " +
            "pak Google účtuje (cca 0,60 USD za 1 000). Podklad pak vybereš ve Vzhledu › Mapa.") {
            OutlinedTextField(
                value = googleText, onValueChange = { googleText = it.trim() }, singleLine = true,
                label = { Text("Google API klíč") }, modifier = Modifier.fillMaxWidth(),
                // Klíč je skrytý tečkami; okem se dá dočasně zobrazit.
                visualTransformation = if (showGoogle) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showGoogle = !showGoogle }) {
                        Icon(if (showGoogle) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (showGoogle) "Skrýt klíč" else "Zobrazit klíč")
                    }
                }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    Prefs.setGoogleKey(googleText)
                    Tiles.clear()
                    googleResult = "Ověřuji…"
                    scope.launch { googleResult = withContext(Dispatchers.IO) { cz.kuba.dash407.nav.GoogleTiles.test(googleText) } }
                }, shape = RoundedCornerShape(16.dp)) { Text("Uložit a ověřit", fontSize = 16.sp) }
                OutlinedButton(onClick = { Mapy.openWeb(context, "https://console.cloud.google.com/google/maps-apis/") }, shape = RoundedCornerShape(16.dp)) {
                    Text("Google Cloud", fontSize = 16.sp)
                }
            }
            googleResult?.let { Text(it, color = Palette.Muted, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp)) }
        }

        Card("Otevřené mapy", "OpenStreetMap a OpenTopoMap fungují bez klíče a zdarma. Bez klíče Mapy.com se cíle hledají v otevřených datech OpenStreetMap " +
            "(Nominatim) a trasa i pokyny jdou z otevřeného routeru Valhalla. Dlaždice se pamatují na disku (aspoň 7 dní, jak žádají pravidla OpenStreetMap) a bez internetu se použijí i starší.") {
            Text("Podklad přepneš ve Vzhledu (✦) › Mapa.", color = Palette.Text, fontSize = 15.sp)
        }

        Card("Rychlé cíle", "Tlačítka Domů a Práce na widgetu Navigace. Stačí adresa, Mapy.com ji samy najdou.") {
            OutlinedTextField(value = homeText, onValueChange = { homeText = it }, singleLine = true, label = { Text("Domů") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = workText, onValueChange = { workText = it }, singleLine = true, label = { Text("Práce") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                Prefs.setHomeAddress(homeText.trim())
                Prefs.setWorkAddress(workText.trim())
                android.widget.Toast.makeText(context, "Cíle uloženy", android.widget.Toast.LENGTH_SHORT).show()
            }, shape = RoundedCornerShape(16.dp)) { Text("Uložit cíle", fontSize = 16.sp) }
        }

        Card("Hudba", "Widget Právě hraje má přednost u zvolené aplikace. Když nic nehraje, klepnutí otevře její aplikaci. Výchozí je YouTube Music.") {
            val musicApp by Prefs.musicApp.collectAsState()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("YouTube Music", musicApp == Prefs.YT_MUSIC) { Prefs.setMusicApp(Prefs.YT_MUSIC); NowPlaying.refresh(context) }
                Pill("Spotify", musicApp == Prefs.SPOTIFY) { Prefs.setMusicApp(Prefs.SPOTIFY); NowPlaying.refresh(context) }
                Pill("Jakákoli", musicApp.isEmpty()) { Prefs.setMusicApp(""); NowPlaying.refresh(context) }
            }
        }

        Card("Plochy", "Plochy tvoří kříž kolem střední plochy. Přecházíš mezi nimi tahem prstu, aktuální ukazuje kříž ve spodní liště.") {
            for (slot in listOf(Slot.UP, Slot.LEFT, Slot.RIGHT, Slot.DOWN)) {
                val page = pages.firstOrNull { it.slot == slot } ?: continue
                SwitchLine("${page.name} (${slot.where})", page.enabled) {
                    LayoutStore.setEnabled(slot, it)
                    if (!it && UiBus.slot == slot) UiBus.slot = Slot.CENTER
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = { confirmReset = true }, shape = RoundedCornerShape(16.dp)) { Text("Obnovit výchozí rozložení ploch", fontSize = 16.sp) }
        }

        SettingCard(
            stringResource(R.string.settings_media_title),
            if (media.allowed) "Přístup k oznámením je povolený. Z oznámení se čte jen navigace Mapy.com (další manévr)."
            else "Dlaždice Právě hraje a další manévr z Mapy.com potřebují přístup k oznámením. Na Androidu 13 a novějším nejdřív v Informacích o aplikaci › ⋮ povol „omezená nastavení“.",
            stringResource(R.string.settings_media_button)
        ) { open(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }

        SettingCard(
            stringResource(R.string.settings_location_title),
            if (gpsAllowed) "Oprávnění k poloze je udělené. Poslední výpadek GPS: ${gpsOutage.ifBlank { "žádný" }}" else "Mapa, rychlost, palubní počítač z GPS a počasí potřebují oprávnění k poloze.",
            if (gpsAllowed) null else stringResource(R.string.settings_location_button)
        ) { askLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION) }

        Card("Jízda na pozadí", "Palubní počítač Jízda počítá kilometry i ve chvíli, kdy je vpředu jiná aplikace (třeba navigace). V liště oznámení je pak tichá ikona.") {
            SwitchLine("Počítat jízdu i na pozadí", drive) {
                Prefs.setDriveService(it)
                if (it) DriveService.start(context) else DriveService.stop(context)
            }
        }

        Surface(shape = RoundedCornerShape(24.dp), color = Palette.Tile, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_demo_title), color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("Vymyšlená jízda kolem Hradce Králové pro vyzkoušení mimo auto (rychlost, mapa, palubní počítač).", color = Palette.Muted, fontSize = 15.sp)
                }
                Switch(
                    checked = demo,
                    onCheckedChange = {
                        Prefs.setDemo(it)
                        if (it) Demo.start() else Demo.stop()
                    }
                )
            }
        }

        StatusCard()
        BackupCard()
        CrashCard()

        SettingCard(
            "Aktualizace",
            "Dash 407 se při každém spuštění podívá na GitHub. Když je tam novější verze, nabídne její stažení a rovnou ji nainstaluje; po aktualizaci ukáže novinky. Nainstalováno: ${BuildConfig.VERSION_NAME}.",
            "Zkontrolovat teď"
        ) { cz.kuba.dash407.data.Updater.check(context, manual = true) }

        Surface(shape = RoundedCornerShape(24.dp), color = Palette.Tile, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(R.string.settings_about_title), color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME), color = Palette.Muted, fontSize = 15.sp)
                Text(
                    "Vlastní prostředí pro Peugeot 407 SW s jednotkou ROCO K706. Kód je původní. " +
                        "Mapové podklady © Seznam.cz a.s. a další (Mapy.com), počasí Open-Meteo, rychlostní limity a mapa silnic © přispěvatelé OpenStreetMap (ODbL), úprava Overture Maps.",
                    color = Palette.Muted, fontSize = 15.sp
                )
                // 6.0.4: podle čeho se právě řídí barva rychloměru.
                val road by cz.kuba.dash407.data.SpeedLimit.source.collectAsState()
                Text("Typ silnice: $road (${cz.kuba.dash407.data.SpeedLimit.mapInfo()})", color = Palette.Muted, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Obnovit rozložení?") },
            text = { Text("Všechny plochy dostanou výchozí widgety. Tvoje úpravy rozložení se ztratí.") },
            confirmButton = { TextButton(onClick = { LayoutStore.resetAll(); UiBus.slot = Slot.CENTER; confirmReset = false }) { Text("Obnovit") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Zrušit") } }
        )
    }
}

@Composable
private fun Card(title: String, text: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = Palette.Tile, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(title, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = Palette.Muted, fontSize = 15.sp)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SwitchLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Palette.Text, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingCard(title: String, text: String, button: String?, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = Palette.Tile, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(title, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = Palette.Muted, fontSize = 15.sp)
            if (button != null) {
                Spacer(Modifier.height(12.dp))
                Button(onClick = onClick, shape = RoundedCornerShape(16.dp)) { Text(button, fontSize = 17.sp) }
            }
        }
    }
}

private fun open(context: Context, action: String) {
    try {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        // Jednotka tuhle obrazovku nastavení nemá.
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (ignored: Exception) {
        }
    }
}


/** Jediné místo pro lišty: horní i spodní zvlášť – lišta rádia, lišta Dash 407 přes ni, nebo skrytá. */
@Composable
private fun BarsCard() {
    val context = LocalContext.current
    val top by cz.kuba.dash407.bar.BarModes.top.collectAsState()
    val bottom by cz.kuba.dash407.bar.BarModes.bottom.collectAsState()
    val err by cz.kuba.dash407.bar.TopBar.error.collectAsState()
    val running by cz.kuba.dash407.bar.TopBarService.running.collectAsState()
    Card(
        "Lišty",
        "Horní i spodní lišta má tři stavy. Rádio = původní lišta výrobce. Dash 407 = naše lišta nakreslená přesně přes ni. " +
            "Skrytá = lišta zmizí a plocha se zvětší. Pojistka: podržením Domů na horní liště Dash 407 na 3 s se naše lišty vypnou a vrátí se lišty rádia. " +
            "Když zhasne displej: klepni 5× rychle kamkoli, nebo podrž horní lištu Dash 407 na 5 s. Když to nestačí, do 30 s ji podrž znovu – displej se vypne a zapne."
    ) {
        val modes = listOf(
            cz.kuba.dash407.bar.BarMode.RADIO to "Rádio",
            cz.kuba.dash407.bar.BarMode.DASH to "Dash 407",
            cz.kuba.dash407.bar.BarMode.HIDDEN to "Skrytá"
        )
        Text("Horní lišta (napětí, hlasitost, ikony aplikací)", color = Palette.Text, fontSize = 16.sp)
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            modes.forEach { (m, name) -> cz.kuba.dash407.ui.Pill(name, top == m) { cz.kuba.dash407.bar.BarModes.set(context, true, m) } }
        }
        Text("Spodní lišta (klimatizace, hlasitost)", color = Palette.Text, fontSize = 16.sp)
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            modes.forEach { (m, name) -> cz.kuba.dash407.ui.Pill(name, bottom == m) { cz.kuba.dash407.bar.BarModes.set(context, false, m) } }
        }
        val climateKeys by cz.kuba.dash407.bar.BarModes.climateKeys.collectAsState()
        Text("Velká tlačítka spodní lišty Dash 407", color = Palette.Text, fontSize = 16.sp)
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cz.kuba.dash407.ui.Pill("Klimatizace", climateKeys) { cz.kuba.dash407.bar.BarModes.setClimateKeys(context, true) }
            cz.kuba.dash407.ui.Pill("Zkratky aplikací", !climateKeys) { cz.kuba.dash407.bar.BarModes.setClimateKeys(context, false) }
        }
        // 6.0.6: tlačítko TRIP na volantu nemá přepínat do aplikace výrobce (hlídá služba lišt).
        val trip by cz.kuba.dash407.car.TripGuard.enabled.collectAsState()
        val tripLast by cz.kuba.dash407.car.TripGuard.log.collectAsState()
        Text("Tlačítko TRIP na volantu (potřebuje aspoň jednu lištu Dash 407)", color = Palette.Text, fontSize = 16.sp)
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cz.kuba.dash407.ui.Pill("Zůstat v aplikaci", trip) { cz.kuba.dash407.car.TripGuard.set(true) }
            cz.kuba.dash407.ui.Pill("Otevřít počítač rádia", !trip) { cz.kuba.dash407.car.TripGuard.set(false) }
        }
        Text("Poslední cizí obrazovky:\n" + tripLast.ifEmpty { listOf("zatím žádná") }.joinToString("\n"), color = Palette.Muted, fontSize = 13.sp)
        // 6.0.9: panel jasu z horní lišty.
        val lightLast by cz.kuba.dash407.data.Brightness.last.collectAsState()
        val lightOk by androidx.compose.runtime.produceState(cz.kuba.dash407.data.Brightness.canWrite(context)) {
            while (true) { value = cz.kuba.dash407.data.Brightness.canWrite(context); kotlinx.coroutines.delay(2_000) }
        }
        Text("Jas obrazovky: táhni prstem dolů po horní liště Dash 407", color = Palette.Text, fontSize = 16.sp)
        if (!lightOk) Row(Modifier.padding(vertical = 6.dp)) {
            cz.kuba.dash407.ui.Pill("Povolit změnu jasu", false) { cz.kuba.dash407.data.Brightness.askPermission(context) }
        }
        Text("Poslední změna jasu: " + (if (!lightOk) "chybí povolení" else lightLast.ifEmpty { "zatím žádná" }), color = Palette.Muted, fontSize = 13.sp)
        val perm = cz.kuba.dash407.data.Bars.hasPermission(context)
        val sys = cz.kuba.dash407.data.Bars.supported
        val diag = remember(top, bottom, running, err) { cz.kuba.dash407.bar.TopBar.diagnostics(context) }
        // 6.0.2: hodnota se zapisuje až po překreslení – přečíst ji s malým zpožděním, ať neukazuje předchozí stav.
        val sysNow by androidx.compose.runtime.produceState<String?>(cz.kuba.dash407.data.Bars.current(context), top, bottom) {
            kotlinx.coroutines.delay(700)
            value = cz.kuba.dash407.data.Bars.current(context)
        }
        Text(diag, color = Palette.Muted, fontSize = 13.sp)
        Text(
            "Systémové skrytí: ${if (sys) "rádio ho podporuje" else "tato verze Androidu ho nemá"}" +
                (sysNow?.let { " · nastaveno: $it" } ?: ""),
            color = Palette.Muted, fontSize = 13.sp
        )
        if (err.isNotBlank()) Text("Poslední chyba: $err", color = Palette.Amber, fontSize = 13.sp)
        // 6.0.3: co udělalo poslední klepnutí na hlasitost ve spodní liště (diagnostika pro rádio).
        val vol by cz.kuba.dash407.bar.TopBarService.lastVolume.collectAsState()
        Text(
            "Hlasitost ze spodní lišty: " + vol.ifBlank { "zatím nezkoušeno" },
            color = if (vol.contains("BEZ ZMĚNY")) Palette.Amber else Palette.Muted, fontSize = 13.sp
        )
        // 6.0.4: jestli auto posílá stav klimatizace (signalizace na spodní liště).
        val climate by cz.kuba.dash407.car.ClimateLink.state.collectAsState()
        Text(androidx.compose.runtime.remember(climate) { cz.kuba.dash407.car.ClimateLink.diagnostics(context) }, color = Palette.Muted, fontSize = 13.sp)
        val climateCmd by cz.kuba.dash407.car.ClimateControl.last.collectAsState()
        Text(
            "Poslední příkaz klimatizaci: " + climateCmd.ifBlank { "zatím nezkoušeno" },
            color = if (climateCmd.contains("BEZ REAKCE") || climateCmd.contains("NEODESLÁNO")) Palette.Amber else Palette.Muted, fontSize = 13.sp
        )
        if (!perm) {
            Text(
                "Lišty Dash 407 i skrytí lišt potřebují jednorázové povolení z počítače přes ADB: " +
                    "adb shell pm grant cz.kuba.dash407 android.permission.WRITE_SECURE_SETTINGS",
                color = Palette.Amber, fontSize = 13.sp
            )
        }
    }
}
