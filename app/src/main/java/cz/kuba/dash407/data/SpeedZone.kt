package cz.kuba.dash407.data

import androidx.compose.ui.graphics.Color

/**
 * Barva aktuální rychlosti podle typu silnice (Kubovo pravidlo překročení rychlosti):
 * zelená = v limitu, oranžová = mírně nad limitem, červená = překročení.
 */
enum class RoadZone(val label: String, val orangeFrom: Int, val redFrom: Int) {
    TOWN("v obci", 50, 54),
    RURAL("mimo obec", 90, 99),
    MOTORWAY("dálnice", 130, 145);

    companion object {
        /**
         * Typ silnice z OSM. Pořadí: dálnice podle druhu silnice → výslovná značka obce/mimo obec
         * (maxspeed:type, zone:traffic, např. CZ:urban) → povolená rychlost → zastavěné území
         * (auto je uvnitř landuse=residential…) → druh silnice.
         */
        fun of(limitKmh: Int?, highway: String?, hint: String? = null, builtUp: Boolean = false): RoadZone? {
            if (highway == "motorway" || highway == "motorway_link") return MOTORWAY
            if (highway !in CAR_ROADS) return null
            val h = hint?.lowercase().orEmpty()
            return when {
                "motorway" in h -> MOTORWAY
                "urban" in h || "living_street" in h || "zone" in h -> TOWN
                "rural" in h || "trunk" in h -> RURAL
                limitKmh != null && limitKmh >= 130 -> MOTORWAY
                limitKmh != null && limitKmh <= 50 -> TOWN
                limitKmh != null -> RURAL
                builtUp -> TOWN
                highway == "residential" || highway == "living_street" -> TOWN
                else -> RURAL
            }
        }

        /** Silnice pro auta (chodníky, cyklostezky a polní cesty se nepočítají). */
        private val CAR_ROADS = setOf(
            "trunk", "trunk_link", "primary", "primary_link", "secondary", "secondary_link",
            "tertiary", "tertiary_link", "unclassified", "residential", "living_street",
        )
    }
}

object SpeedZone {
    val Green = Color(0xFF04A439)
    val Orange = Color(0xFFD1E308)
    val Red = Color(0xFFC00404)

    /** Bez známého typu silnice platí pravidlo „mimo obec“. */
    fun color(speedKmh: Int?, zone: RoadZone?, fallback: Color): Color {
        val v = speedKmh ?: return fallback
        val z = zone ?: RoadZone.RURAL
        return when {
            v >= z.redFrom -> Red
            v >= z.orangeFrom -> Orange
            else -> Green
        }
    }
}
