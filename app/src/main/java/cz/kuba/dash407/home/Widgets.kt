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
    DOCK("Dok a okna")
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
    private val baseMinH: Int = 1
) {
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
    CLOCK("Hodiny", "Čas a datum", Category.INFO, 4, 2, 1, 1),
    WEATHER("Počasí", "Aktuální teplota a předpověď na 5 dní v místě, kde jsi", Category.INFO, 2, 3, 2, 2),
    MEDIA("Právě hraje", "Skladba, obal alba a ovládání přehrávání", Category.MEDIA, 2, 3, 2, 2),
    PHONE_DIAL("Rychlá volba", "Pět kontaktů v zelených kolečkách se jménem a seznam kontaktů, volání jedním klepnutím", Category.PHONE, 1, 7, 1, 1),
    DOCK("Dok aplikací", "Oblíbené aplikace na jedno klepnutí", Category.MEDIA, 4, 2, 1, 1),
    PHONE_DIAL4("Rychlá volba 4×", "Čtyři kontakty v zelených kruzích (jako v Meridianu), volání jedním klepnutím", Category.PHONE, 1, 7, 1, 2),
    DOCK_PHONE("Dok: Telefon", "Ikona, která otevře plovoucí okno s rychlou volbou a kontakty", Category.DOCK, 1, 3, 1, 1),
    DOCK_MUSIC("Dok: YouTube Music", "Ikona, která otevře plovoucí okno přehrávače", Category.DOCK, 1, 3, 1, 1),
    DOCK_NAV("Dok: Navigace", "Ikona, která otevře Mapy.com v plovoucím okně (podržením zavřeš)", Category.DOCK, 1, 3, 1, 1),
    DOCK_WEATHER("Dok: Počasí", "Ikona, která otevře plovoucí okno s předpovědí", Category.DOCK, 1, 3, 1, 1),
    OBD_ALL("Motor (OBD)", "Otáčky, teploty, zatížení, plyn a tlak v sání najednou", Category.VEHICLE, 2, 4, 2, 2),
    M_RPM("Otáčky", "Otáčky motoru z OBD na oblouku", Category.VEHICLE, 1, 3, 1, 2),
    M_COOLANT("Teplota motoru", "Teplota chladicí kapaliny z OBD", Category.VEHICLE, 1, 3, 1, 2),
    M_INTAKE("Teplota sání", "Teplota nasávaného vzduchu z OBD", Category.VEHICLE, 1, 3, 1, 2),
    M_LOAD("Zatížení motoru", "Vypočtené zatížení motoru z OBD", Category.VEHICLE, 1, 3, 1, 2),
    M_THROTTLE("Plyn", "Poloha škrticí klapky z OBD", Category.VEHICLE, 1, 3, 1, 2),
    M_BOOST("Tlak v sání", "Absolutní tlak v sání (plnicí tlak) z OBD", Category.VEHICLE, 1, 3, 1, 2),
    M_INSTANT("Okamžitá spotřeba", "Okamžitá spotřeba z palubního počítače (CAN box)", Category.VEHICLE, 1, 3, 1, 2),
    M_RANGE("Dojezd", "Dojezd z palubního počítače (CAN box)", Category.VEHICLE, 1, 3, 1, 2);

    // Velikosti se počítají z aktuální mřížky (24 sloupců, řádků podle tvaru plochy).
    val w: Int get() = Grid.col(baseW)
    val h: Int get() = Grid.row(baseH)
    /** Nejmenší šířka: fyzicky stejná jako dřív (minimum zapsané v 8 sloupcích). */
    val minW: Int get() = (baseMinW * LayoutStore.COLS / 8).coerceAtLeast(1)
    /** Nejmenší výška: minimum zapsané v 16 řádcích, přepočtené na aktuální mřížku. */
    val minH: Int get() = (baseMinH * LayoutStore.ROWS / 16).coerceAtLeast(1)

    companion object {
        fun of(name: String): WidgetType? = values().firstOrNull { it.name == name }

        /** Nahrazené widgety: na plochách zůstanou, ale nenabízejí se k přidání. */
        val retired: Set<WidgetType> get() = setOf(CAR_COMPUTER, TRIP)
    }
}

/** Vykreslí obsah widgetu. V náhledu (výběr widgetů) jsou tlačítka vypnutá. */
@Composable
fun WidgetContent(type: WidgetType, cell: Cell?, modifier: Modifier = Modifier, preview: Boolean = false) {
    val look = cell?.look ?: 0
    if (look in 1 until WidgetLooks.COUNT && WidgetLooks.has(type)) {
        StyledWidget(type, look, modifier, preview)
        return
    }
    when (type) {
        WidgetType.MAPY_WINDOW -> MapyWindowWidget(modifier, preview)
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
        WidgetType.OBD_ALL -> ObdAllWidget(modifier, preview)
        WidgetType.M_RPM -> MetricWidget(Metric.RPM, modifier, preview)
        WidgetType.M_COOLANT -> MetricWidget(Metric.COOLANT, modifier, preview)
        WidgetType.M_INTAKE -> MetricWidget(Metric.INTAKE, modifier, preview)
        WidgetType.M_LOAD -> MetricWidget(Metric.LOAD, modifier, preview)
        WidgetType.M_THROTTLE -> MetricWidget(Metric.THROTTLE, modifier, preview)
        WidgetType.M_BOOST -> MetricWidget(Metric.BOOST, modifier, preview)
        WidgetType.M_INSTANT -> MetricWidget(Metric.INSTANT, modifier, preview)
        WidgetType.M_RANGE -> MetricWidget(Metric.RANGE, modifier, preview)
    }
}
