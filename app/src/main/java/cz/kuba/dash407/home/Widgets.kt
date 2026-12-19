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
    PHONE("Telefon")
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
    COMPUTER("Počítač", "Rychlost, tachometr a palubní počítač auta: Trip 1 / Trip 2, dojezd, průměrná spotřeba a rychlost", Category.VEHICLE, 2, 4, 2, 3);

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
        WidgetType.PHONE_DIAL_METAL -> QuickDialWidget(modifier, preview, metal = true)
    }
}
