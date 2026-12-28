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
    private val baseMinH: Int = 1
) {
    MAP("Mapa", "Mapa Mapy.com s polohou auta a naplánovanou trasou", Category.NAVIGATION, 4, 4, 2, 2),
    DIRECTIONS("Navigační pokyny", "Další manévr z Mapy.com, cíl a příjezd, rychlé cíle Domů a Práce", Category.NAVIGATION, 2, 3, 2, 2),
    SPEED_LIMIT("Povolená rychlost", "Omezení na silnici, kde jedeš (OpenStreetMap)", Category.NAVIGATION, 1, 2, 1, 2),
    COMPASS("Kompas", "Směr jízdy, nadmořská výška a rychlost z GPS", Category.NAVIGATION, 2, 3, 1, 2),
    SPEED_GAUGE("Rychloměr a spotřeba", "Obloukový rychloměr a pod ním okamžitá a průměrná spotřeba, ujeto a dojezd z auta", Category.DRIVING, 2, 4, 2, 2),
    GFORCE("Přetížení", "Boční a podélné přetížení v g se špičkami", Category.DRIVING, 2, 3, 2, 2),
    PERF("Časomíra", "0–50, 0–100 km/h a 400 m s pevným startem", Category.DRIVING, 4, 3, 2, 2),
    TRIP_COMPUTER("Jízda", "Ujeto, čas v pohybu, průměrná a nejvyšší rychlost, začátek, počet jízd a průměrná spotřeba; podržením vynuluješ", Category.VEHICLE, 2, 6, 2, 4),
    CAR_APPS("Zvuk, volant, klima", "Rychlé zkratky: DSP a ekvalizér, učení tlačítek na volantu, klimatizace, nastavení vozu", Category.VEHICLE, 4, 2, 2, 1),
    SERVICE("Servis", "Nejbližší termín z servisní knížky: olej, filtry, brzdy", Category.VEHICLE, 2, 2, 2, 2),
    FUEL("Spotřeba z tankování", "Dlouhodobý průměr a poslední nádrž", Category.VEHICLE, 2, 2, 2, 2),
    CLOCK("Hodiny", "Čas a datum", Category.INFO, 4, 2, 1, 1),
    MEDIA("Právě hraje", "Skladba, obal alba a ovládání přehrávání", Category.MEDIA, 2, 3, 2, 2),
    PHONE_DIAL("Rychlá volba", "Pět kontaktů v zelených kolečkách se jménem a seznam kontaktů, volání jedním klepnutím", Category.PHONE, 1, 7, 1, 1),
    DOCK("Dok aplikací", "Oblíbené aplikace na jedno klepnutí", Category.MEDIA, 4, 2, 1, 1),
    // Nové widgety 3.0.4 podle Kubových obrázků (19. 12. 2026).
    PEUGEOT_407SW("Peugeot 407SW", "Auto shora, výstrahy, napětí, ruční brzda a světla – zeleně v pořádku, červeně problém", Category.VEHICLE, 2, 5, 2, 3),
    CLOCK_WEATHER("Hodiny a počasí", "Velký čas a datum, teplota, stav počasí a předpověď na 5 dní", Category.INFO, 4, 3, 2, 2),
    PHONE_DIAL_METAL("Rychlá volba kov", "Stejné kontakty jako Rychlá volba na lesklých kovových tlačítkách, prázdné místo „Nezadáno“", Category.PHONE, 1, 7, 1, 1),
    CAR_BOOK("Kniha vozu", "Stav tachometru, dnešní jízdy, poslední tankování a příští servis; tlačítka Kniha jízd, Tankování a Servis – navržené přes celou plochu", Category.VEHICLE, 4, 12, 2, 4),
    COMPUTER("Počítač", "Rychlost, tachometr a palubní počítač auta: Trip 1 / Trip 2, dojezd, průměrná spotřeba a rychlost", Category.VEHICLE, 2, 4, 2, 3),
    NAV_QUICK("Domů a Práce", "Rychlá navigace domů nebo do práce – nízký proužek přes celou šířku, např. pod okno Navigace", Category.NAVIGATION, 4, 2, 2, 1),
    // Živé hodnoty z OBD adaptéru (převzato z 5.0, 19. 12. 2026).
    M_RPM("Otáčky", "Otáčky motoru z OBD s průběhem", Category.DIAG, 2, 3, 1, 2),
    M_SPEED("Rychlost", "Rychlost z GPS, bez GPS z OBD, s průběhem", Category.DIAG, 2, 3, 1, 2),
    M_COOLANT("Chladivo", "Teplota chladicí kapaliny z OBD", Category.DIAG, 2, 3, 1, 2),
    M_BATTERY("Akumulátor", "Napětí palubní sítě a stav dobíjení", Category.DIAG, 2, 3, 1, 2),
    M_INTAKE("Nasávaný vzduch", "Teplota nasávaného vzduchu z OBD", Category.DIAG, 2, 3, 1, 2),
    M_MAP("Tlak v sání", "Absolutní tlak v sacím potrubí (OBD)", Category.DIAG, 2, 3, 1, 2),
    M_LOAD("Zatížení motoru", "Vypočtené zatížení motoru z OBD", Category.DIAG, 2, 3, 1, 2),
    M_MAF("Průtok vzduchu", "Hmotnostní průtok vzduchu (OBD)", Category.DIAG, 2, 3, 1, 2),
    M_RAIL("Tlak v railu", "Tlak paliva v common railu (OBD)", Category.DIAG, 2, 3, 1, 2),
    M_BOOST("Plnicí tlak turba", "Přetlak turba nad atmosférickým tlakem (OBD)", Category.DIAG, 2, 3, 1, 2),
    M_AMBIENT("Venkovní teplota", "Venkovní teplota z OBD", Category.DIAG, 2, 3, 1, 2),
    M_THROTTLE("Plyn", "Poloha plynu (škrticí klapky) z OBD", Category.DIAG, 2, 3, 1, 2),
    CAR_CHECK("Kontrola vozu", "Motor, dobíjení, dveře a výstrahy na jednom místě; tlačítkem spustíš úplný test", Category.DIAG, 2, 4, 2, 3),
    DTC("Chybové kódy", "Načtení a vymazání chybových kódů motoru (OBD) s popisem z databáze", Category.DIAG, 2, 4, 2, 3),
    MONITORS("Monitory", "Připravenost testů emisí a kontrolka motoru (OBD)", Category.DIAG, 3, 3, 2, 2);

    // Velikosti se počítají z aktuální mřížky (24 sloupců, řádků podle tvaru plochy).
    /** Výchozí velikost je zapsaná v mřížce 4 × 12. */
    val w: Int get() = baseW * LayoutStore.COLS / 4
    val h: Int get() = ((baseH * LayoutStore.ROWS + 6) / 12).coerceAtLeast(1)
    /** Nejmenší šířka: fyzicky stejná jako dřív (minimum zapsané v 8 sloupcích). */
    val minW: Int get() = (baseMinW * LayoutStore.COLS / 8).coerceAtLeast(1)
    /** Nejmenší výška: minimum zapsané v 16 řádcích, přepočtené na aktuální mřížku. */
    val minH: Int get() = (baseMinH * LayoutStore.ROWS / 16).coerceAtLeast(1)

    companion object {
        fun of(name: String): WidgetType? = values().firstOrNull { it.name == name }

        /** Nahrazené widgety: na plochách zůstanou, ale nenabízejí se k přidání. */
        val retired: Set<WidgetType> get() = emptySet()

        /**
         * Odstraněné widgety (Kuba schválil 19. 12. 2026) a čím se na plochách nahradí.
         * Uložené rozložení se převede jednorázově v LayoutStore (migrateRemoved).
         */
        val replaced: Map<String, WidgetType> = mapOf(
            "DOORS" to PEUGEOT_407SW, "VOLTAGE" to PEUGEOT_407SW, "SPEED" to SPEED_GAUGE, "GPS" to COMPASS,
            "WEATHER" to CLOCK_WEATHER, "CAR_COMPUTER" to COMPUTER, "TRIP" to TRIP_COMPUTER
        )
    }
}

/** Vykreslí obsah widgetu. V náhledu (výběr widgetů) jsou tlačítka vypnutá. */
@Composable
fun WidgetContent(type: WidgetType, cell: Cell?, modifier: Modifier = Modifier, preview: Boolean = false) {
    when (type) {
        WidgetType.MAP -> MapWidget(modifier, preview)
        WidgetType.DIRECTIONS -> DirectionsWidget(modifier, preview)
        WidgetType.SPEED_LIMIT -> SpeedLimitWidget(modifier, preview)
        WidgetType.COMPASS -> CompassWidget(modifier)
        WidgetType.SPEED_GAUGE -> SpeedGaugeWidget(modifier)
        WidgetType.GFORCE -> GForceWidget(modifier, preview)
        WidgetType.PERF -> PerfWidget(modifier, preview)
        WidgetType.TRIP_COMPUTER -> TripComputerWidget(modifier, preview)
        WidgetType.FUEL -> FuelWidget(modifier, preview)
        WidgetType.SERVICE -> ServiceWidget(modifier, preview)
        WidgetType.CAR_APPS -> CarAppsWidget(modifier, preview)
        WidgetType.CLOCK -> ClockWidget(modifier)
        WidgetType.MEDIA -> MediaWidget(modifier, preview)
        WidgetType.DOCK -> DockWidget(modifier, preview)
        WidgetType.PHONE_DIAL -> QuickDialWidget(modifier, preview)
        WidgetType.PEUGEOT_407SW -> Peugeot407Widget(modifier)
        WidgetType.CLOCK_WEATHER -> ClockWeatherWidget(modifier)
        WidgetType.COMPUTER -> ComputerWidget(modifier, preview)
        WidgetType.CAR_BOOK -> CarBookWidget(modifier, preview)
        WidgetType.NAV_QUICK -> NavQuickWidget(modifier, preview)
        WidgetType.M_RPM -> ObdTileWidget(ObdTile.RPM, modifier, preview)
        WidgetType.M_SPEED -> ObdTileWidget(ObdTile.SPEED, modifier, preview)
        WidgetType.M_COOLANT -> ObdTileWidget(ObdTile.COOLANT, modifier, preview)
        WidgetType.M_BATTERY -> ObdTileWidget(ObdTile.BATTERY, modifier, preview)
        WidgetType.M_INTAKE -> ObdTileWidget(ObdTile.INTAKE, modifier, preview)
        WidgetType.M_MAP -> ObdTileWidget(ObdTile.MAP, modifier, preview)
        WidgetType.M_LOAD -> ObdTileWidget(ObdTile.LOAD, modifier, preview)
        WidgetType.M_MAF -> ObdTileWidget(ObdTile.MAF, modifier, preview)
        WidgetType.M_RAIL -> ObdTileWidget(ObdTile.RAIL, modifier, preview)
        WidgetType.M_BOOST -> ObdTileWidget(ObdTile.BOOST, modifier, preview)
        WidgetType.M_AMBIENT -> ObdTileWidget(ObdTile.AMBIENT, modifier, preview)
        WidgetType.M_THROTTLE -> ObdTileWidget(ObdTile.THROTTLE, modifier, preview)
        WidgetType.CAR_CHECK -> CarCheckWidget(modifier, preview)
        WidgetType.DTC -> DtcWidget(modifier, preview)
        WidgetType.MONITORS -> MonitorsWidget(modifier, preview)
        WidgetType.PHONE_DIAL_METAL -> QuickDialWidget(modifier, preview, metal = true)
    }
}
