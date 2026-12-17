package cz.kuba.dash407.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Skupiny ve výběru widgetů. */
enum class Category(val label: String) {
    DRIVING("Jízda"),
    NAVIGATION("Navigace"),
    VEHICLE("Vozidlo"),
    INFO("Info"),
    MEDIA("Média"),
    PHONE("Telefon"),
    DOCK("Dok a okna"),
    DIAG("Diagnostika")
}

/** Všechny widgety, které jdou dát na plochu, s výchozí a nejmenší velikostí v mřížce 4 × 12. */
/**
 * Velikosti jsou zapsané v původní mřížce 4 × 12; skutečné hodnoty v jemné mřížce 8 × 32
 * se dopočítají v mřížce 16 × 32 (šířka × 4, výška × 32/12). Minimum je jemnější, aby šly widgety víc zmenšit.
 */
enum class WidgetType(
    val title: String,
    val description: String,
    val category: Category,
    private val baseW: Int,
    private val baseH: Int,
    private val baseMinW: Int = 1,
    private val baseMinH: Int = 1,
    /** 4.0: výchozí velikost přímo v mřížce 24 × 21 (podle Kuby), 0 = podle baseW/baseH. */
    private val gridW: Int = 0,
    private val gridH: Int = 0
) {
    BOOK_OVERVIEW("Kniha vozu", "Stav tachometru, dnešní jízdy, poslední tankování a příští servis; tlačítka otevřou knihu jízd, tankování a servis (jako v Meridianu)", Category.VEHICLE, 4, 12, 2, 4),
    MAPY_WINDOW("Navigace Mapy.com", "Vypínač a okno s plnohodnotnou aplikací Mapy.com nad plochou (jako v Meridianu)", Category.NAVIGATION, 4, 12, 2, 4),
    MAP("Mapa", "Mapa Mapy.com s polohou auta a naplánovanou trasou", Category.NAVIGATION, 4, 4, 2, 2),
    DIRECTIONS("Navigační pokyny", "Další manévr z Mapy.com, cíl a příjezd, rychlé cíle Domů a Práce", Category.NAVIGATION, 2, 3, 2, 2),
    SPEED_LIMIT("Povolená rychlost", "Omezení na silnici, kde jedeš (OpenStreetMap)", Category.NAVIGATION, 1, 2, 1, 2),
    COMPASS("Kompas", "Směr jízdy, nadmořská výška a rychlost z GPS", Category.NAVIGATION, 2, 3, 1, 2),
    GPS("GPS", "Satelity, přesnost, výška a stáří polohy", Category.NAVIGATION, 2, 3, 2, 2),
    SPEED("Navigace", "Velká rychlost z GPS, spotřeba a dojezd z auta, příjezd do cíle a zbývající km", Category.NAVIGATION, 2, 3, 1, 2),
    SPEED_GAUGE("Rychloměr a spotřeba", "Obloukový rychloměr a pod ním okamžitá a průměrná spotřeba, ujeto a dojezd z auta", Category.DRIVING, 2, 4, 2, 2),
    TRIP("Jízda", "Ujetá vzdálenost, čas, průměr, maximum, odhad paliva a ceny", Category.DRIVING, 2, 3, 2, 2),
    GFORCE("Přetížení", "Boční a podélné přetížení v g se špičkami", Category.DRIVING, 2, 3, 2, 2),
    PERF("Časomíra", "0–50, 0–100 km/h a 400 m s pevným startem", Category.DRIVING, 4, 3, 2, 2),
    TRIP_COMPUTER("Jízda", "Ujeto, čas v pohybu, průměrná a nejvyšší rychlost, začátek, počet jízd a průměrná spotřeba; podržením vynuluješ", Category.VEHICLE, 2, 6, 2, 4),
    CAR_COMPUTER("Palubní počítač", "Okamžitá spotřeba, dojezd a průměr z auta", Category.VEHICLE, 2, 4, 2, 2),
    DOORS("Stav vozu", "Auto shora s dveřmi, výstrahy, světla, ruční brzda a napětí", Category.VEHICLE, 2, 4, 2, 2),
    VOLTAGE("Napětí", "Napětí palubní sítě a spojení s autem", Category.VEHICLE, 2, 2, 1, 2),
    CAR_APPS("Zvuk, volant, klima", "Rychlé zkratky: DSP a ekvalizér, učení tlačítek na volantu, klimatizace, nastavení vozu", Category.VEHICLE, 4, 2, 2, 1),
    SERVICE("Servis", "Nejbližší termín z servisní knížky: olej, filtry, brzdy", Category.VEHICLE, 2, 2, 2, 2),
    FUEL("Spotřeba z tankování", "Dlouhodobý průměr a poslední nádrž", Category.VEHICLE, 2, 2, 2, 2),
    REF_CLOCK_WEATHER("Hodiny a předpověď – kov", "Hodiny, datum, počasí a pětidenní předpověď podle předlohy", Category.INFO, 4, 2, 2, 2, gridW = 20, gridH = 4),
    REF_TRIP("Rychlost a Trip – kov", "Digitální GPS rychlost, tachometr, Trip 1 a 2, dojezd a průměr z CAN", Category.DRIVING, 3, 5, 2, 3, gridW = 20, gridH = 9),
    REF_WEATHER("Počasí – kov", "Aktuální počasí a pětidenní předpověď", Category.INFO, 2, 4, 2, 3, gridW = 9, gridH = 7),
    REF_CAR("Stav vozu – kov", "Vodorovný vůz, výstrahy, napětí, ruční brzda a světla", Category.VEHICLE, 2, 4, 2, 3, gridW = 10, gridH = 7),
    CLOCK("Hodiny", "Čas a datum", Category.INFO, 4, 2, 1, 1),
    WEATHER("Počasí", "Aktuální teplota a předpověď na 5 dní v místě, kde jsi", Category.INFO, 2, 3, 2, 2),
    MEDIA("Právě hraje", "Skladba, obal alba a ovládání přehrávání", Category.MEDIA, 2, 3, 2, 2),
    PHONE_DIAL("Rychlá volba", "Pět kontaktů v zelených kolečkách se jménem a seznam kontaktů, volání jedním klepnutím", Category.PHONE, 1, 7, 1, 1),
    DOCK("Dok aplikací", "Oblíbené aplikace na jedno klepnutí", Category.MEDIA, 4, 2, 1, 1),
    PHONE_DIAL4("Rychlá volba 4×", "Čtyři kontakty na kovových zelených tlačítkách pod sebou, volání jedním klepnutím", Category.PHONE, 1, 7, 1, 2, gridW = 3, gridH = 12),
    DOCK_PHONE("Dok: Telefon", "Ikona, která otevře plovoucí okno s rychlou volbou a kontakty", Category.DOCK, 1, 3, 1, 1),
    DOCK_MUSIC("Dok: YouTube Music", "Ikona, která otevře plovoucí okno přehrávače", Category.DOCK, 1, 3, 1, 1),
    DOCK_NAV("Dok: Navigace", "Ikona, která otevře Mapy.com v plovoucím okně (podržením zavřeš)", Category.DOCK, 1, 3, 1, 1),
    DOCK_WEATHER("Dok: Počasí", "Ikona, která otevře plovoucí okno s předpovědí", Category.DOCK, 1, 3, 1, 1),
    DOCK_BAR("Dok 5 tlačítek", "Telefon, YouTube Music, Navigace, Počasí a Hlasový asistent v jednom pruhu se stínováním", Category.DOCK, 4, 2, 2, 1, gridW = 21, gridH = 3),
    QUICK_NAV("Rychlá navigace", "Domů | Práce (volitelně další dva cíle); otevře navigaci Mapy.com v plovoucím okně. Rozložení 1 × 2 nebo 2 × 2 přepneš tlačítkem Vzhled", Category.NAVIGATION, 3, 3, 2, 1, gridW = 18, gridH = 5),
    ECON("Spotřeba | Dojezd", "Proužek s okamžitou spotřebou a dojezdem z palubního počítače (CAN box)", Category.VEHICLE, 1, 1, 1, 1, gridW = 6, gridH = 2),
    CAR_CHECK("Kontrola vozu", "Motor, dobíjení, dveře a výstrahy na jednom místě; tlačítkem spustíš úplný test", Category.DIAG, 2, 7, 1, 3, gridW = 9, gridH = 12),
    DTC("Chybové kódy", "Načtení a vymazání chybových kódů motoru (OBD) s popisem z databáze", Category.DIAG, 3, 4, 2, 3, gridW = 15, gridH = 7),
    MONITORS("Monitory", "Připravenost testů emisí a kontrolka motoru (OBD)", Category.DIAG, 3, 3, 2, 2, gridW = 15, gridH = 5),
    OBD_ALL("Motor (OBD)", "Otáčky, teploty, zatížení, plyn a tlak v sání najednou", Category.VEHICLE, 2, 4, 2, 2),
    M_RPM("Otáčky", "Otáčky motoru z OBD s průběhem", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_COOLANT("Chladivo", "Teplota chladicí kapaliny z OBD", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_INTAKE("Nasávaný vzduch", "Teplota nasávaného vzduchu z OBD", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_LOAD("Zatížení motoru", "Vypočtené zatížení motoru z OBD", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_THROTTLE("Plyn", "Poloha plynu (škrticí klapky) z OBD", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_BOOST("Plnicí tlak turba", "Přetlak turba nad atmosférickým tlakem (OBD)", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_AMBIENT("Venkovní teplota", "Venkovní teplota z OBD", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_SPEED("Rychlost", "Rychlost z GPS, bez GPS z OBD, s průběhem", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_BATTERY("Akumulátor", "Napětí palubní sítě a stav dobíjení", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_MAP("Tlak v sání", "Absolutní tlak v sacím potrubí (OBD)", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_MAF("Průtok vzduchu", "Hmotnostní průtok vzduchu (OBD)", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_RAIL("Tlak v railu", "Tlak paliva v common railu (OBD)", Category.DIAG, 1, 3, 1, 2, gridW = 9, gridH = 6),
    M_INSTANT("Okamžitá spotřeba", "Okamžitá spotřeba z palubního počítače (CAN box)", Category.VEHICLE, 1, 3, 1, 2),
    M_RANGE("Dojezd", "Dojezd z palubního počítače (CAN box)", Category.VEHICLE, 1, 3, 1, 2);

    // Velikosti se počítají z aktuální mřížky (24 sloupců, řádků podle tvaru plochy).
    val w: Int get() = if (gridW > 0) gridW.coerceAtMost(LayoutStore.COLS) else Grid.col(baseW)
    val h: Int get() = if (gridH > 0) ((gridH * LayoutStore.ROWS + 10) / 21).coerceIn(1, LayoutStore.ROWS) else Grid.row(baseH)
    /** Nejmenší šířka: fyzicky stejná jako dřív (minimum zapsané v 8 sloupcích). */
    val minW: Int get() = (baseMinW * LayoutStore.COLS / 8).coerceAtLeast(1)
    /** Nejmenší výška: minimum zapsané v 16 řádcích, přepočtené na aktuální mřížku. */
    val minH: Int get() = (baseMinH * LayoutStore.ROWS / 16).coerceAtLeast(1)

    companion object {
        fun of(name: String): WidgetType? = values().firstOrNull { it.name == name }

        /** Nahrazené widgety: na plochách zůstanou, ale nenabízejí se k přidání. */
        val retired: Set<WidgetType> get() = setOf(DOCK_BAR, CAR_COMPUTER, TRIP, DOCK_PHONE, DOCK_MUSIC, DOCK_NAV, DOCK_WEATHER, OBD_ALL, M_INSTANT, M_RANGE)
    }
}

/** Vykreslí obsah widgetu. V náhledu (výběr widgetů) jsou tlačítka vypnutá. */
@Composable
fun WidgetContent(type: WidgetType, cell: Cell?, modifier: Modifier = Modifier, preview: Boolean = false) {
    val look = cell?.look ?: 0
    // 4.0 (připomínky 13. 12.): styl A rychloměru a stavu vozu = nový prémiový vzhled podle Kubových obrázků.
    if (look == 1 && type == WidgetType.SPEED_GAUGE) { SpeedPremium(modifier, preview); return }
    if (look == 1 && type == WidgetType.DOORS) { CarPremium(modifier, preview); return }
    if (look in 1 until WidgetLooks.COUNT && WidgetLooks.has(type)) {
        StyledWidget(type, look, modifier, preview)
        return
    }
    when (type) {
        WidgetType.MAPY_WINDOW -> MapyWindowWidget(modifier, preview)
        WidgetType.BOOK_OVERVIEW -> BookOverviewWidget(modifier, preview)
        WidgetType.MAP -> MapWidget(modifier, preview)
        WidgetType.DIRECTIONS -> DirectionsWidget(modifier, preview)
        WidgetType.SPEED_LIMIT -> SpeedLimitWidget(modifier, preview)
        WidgetType.COMPASS -> CompassWidget(modifier)
        WidgetType.GPS -> GpsWidget(modifier)
        WidgetType.SPEED -> SpeedWidget(modifier)
        WidgetType.SPEED_GAUGE -> SpeedGaugeWidget(modifier)
        WidgetType.TRIP -> TripWidget(modifier, preview)
        WidgetType.GFORCE -> GForceWidget(modifier, preview)
        WidgetType.PERF -> PerfWidget(modifier, preview)
        WidgetType.CAR_COMPUTER -> CarComputerWidget(modifier)
        WidgetType.TRIP_COMPUTER -> TripComputerWidget(modifier, preview)
        WidgetType.DOORS -> DoorsWidget(modifier)
        WidgetType.VOLTAGE -> VoltageWidget(modifier)
        WidgetType.FUEL -> FuelWidget(modifier, preview)
        WidgetType.SERVICE -> ServiceWidget(modifier, preview)
        WidgetType.CAR_APPS -> CarAppsWidget(modifier, preview)
        WidgetType.REF_CLOCK_WEATHER -> ReferenceClockWeather(modifier)
        WidgetType.REF_TRIP -> ReferenceTrip(modifier, preview)
        WidgetType.REF_WEATHER -> ReferenceWeather(modifier)
        WidgetType.REF_CAR -> ReferenceCar(modifier)
        WidgetType.CLOCK -> ClockWidget(modifier)
        WidgetType.WEATHER -> WeatherWidget(modifier, preview)
        WidgetType.MEDIA -> MediaWidget(modifier, preview)
        WidgetType.DOCK -> DockWidget(modifier, preview)
        WidgetType.PHONE_DIAL -> QuickDialWidget(modifier, preview)
        WidgetType.PHONE_DIAL4 -> QuickDial4Widget(modifier, preview)
        WidgetType.DOCK_PHONE -> DockIconWidget(DockKind.PHONE, modifier, preview)
        WidgetType.DOCK_MUSIC -> DockIconWidget(DockKind.MUSIC, modifier, preview)
        WidgetType.DOCK_NAV -> DockIconWidget(DockKind.NAV, modifier, preview)
        WidgetType.DOCK_WEATHER -> DockIconWidget(DockKind.WEATHER, modifier, preview)
        WidgetType.DOCK_BAR -> DockBarWidget(modifier, preview)
        WidgetType.QUICK_NAV -> QuickNavWidget(cell?.look == 1, modifier, preview)
        WidgetType.ECON -> EconWidget(modifier, preview)
        WidgetType.CAR_CHECK -> CarCheckWidget(modifier, preview)
        WidgetType.DTC -> DtcWidget(modifier, preview)
        WidgetType.MONITORS -> MonitorsWidget(modifier, preview)
        WidgetType.OBD_ALL -> ObdAllWidget(modifier, preview)
        WidgetType.M_RPM -> ObdTileWidget(ObdTile.RPM, modifier, preview)
        WidgetType.M_COOLANT -> ObdTileWidget(ObdTile.COOLANT, modifier, preview)
        WidgetType.M_INTAKE -> ObdTileWidget(ObdTile.INTAKE, modifier, preview)
        WidgetType.M_LOAD -> ObdTileWidget(ObdTile.LOAD, modifier, preview)
        WidgetType.M_THROTTLE -> ObdTileWidget(ObdTile.THROTTLE, modifier, preview)
        WidgetType.M_BOOST -> ObdTileWidget(ObdTile.BOOST, modifier, preview)
        WidgetType.M_AMBIENT -> ObdTileWidget(ObdTile.AMBIENT, modifier, preview)
        WidgetType.M_SPEED -> ObdTileWidget(ObdTile.SPEED, modifier, preview)
        WidgetType.M_BATTERY -> ObdTileWidget(ObdTile.BATTERY, modifier, preview)
        WidgetType.M_MAP -> ObdTileWidget(ObdTile.MAP, modifier, preview)
        WidgetType.M_MAF -> ObdTileWidget(ObdTile.MAF, modifier, preview)
        WidgetType.M_RAIL -> ObdTileWidget(ObdTile.RAIL, modifier, preview)
        WidgetType.M_INSTANT -> MetricWidget(Metric.INSTANT, modifier, preview)
        WidgetType.M_RANGE -> MetricWidget(Metric.RANGE, modifier, preview)
    }
}
