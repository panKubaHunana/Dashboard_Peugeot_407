package cz.kuba.dash407.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import cz.kuba.dash407.nav.MapSources

/** Vzhled prostředí, který si uživatel nastaví v panelu Vzhled. */
data class Appearance(
    val accent: Long = 0xFF4FC3F7,
    /** 3.0.4: výchozí pozadí = 7 Broušený kov, widgety bez karet (průhledné). */
    val background: Int = 7,
    val cardAlpha: Float = 0f,
    val corner: Int = 0,
    val gap: Int = 8,
    val border: Boolean = false,
    val textScale: Float = 1f,
    val animations: Boolean = false,
    val titles: Boolean = false,
    val darkMap: Boolean = false,
    val mapStyle: String = "esri_sat",
    val seconds: Boolean = false,
    val cardTint: Boolean = false,
    /** dark, light, auto (podle světlometů a času – zatím podle systému). */
    val theme: String = "dark",
    val font: String = "default",
    val intro: Boolean = true,
    /** photo, modern, retro, custom */
    val introStyle: String = "photo",
    val introSeconds: Float = 3f
)

/** Index pozadí Broušený kov (obrázek res/drawable-nodpi/kov_pozadi.jpg přes celý displej). */
const val METAL_BACKGROUND = 7

object AppearanceStore {
    private const val KEY = "appearance_v1"
    /** Příznaky jednorázových převodů vzhledu v [init]. */
    private val MIGRATIONS = listOf("map_migrated_v22", "map_esri_v304", "kov_v304", "vzhled_v601")
    private val _state = MutableStateFlow(Appearance())
    val state: StateFlow<Appearance> = _state
    private var loaded = false

    fun init() {
        if (loaded) return
        loaded = true
        val raw = try { Prefs.shared().getString(KEY, null) } catch (e: Exception) { null }
        if (raw == null) {
            // Nová instalace: výchozí vzhled je nejnovější. Všechny převody se označí za hotové,
            // jinak by po restartu přepsaly první vlastní nastavení.
            try {
                val e = Prefs.shared().edit()
                for (f in MIGRATIONS) e.putBoolean(f, true)
                e.apply()
            } catch (e: Exception) { }
            return
        }
        try {
            val o = JSONObject(raw)
            val d = Appearance()
            _state.value = Appearance(
                accent = o.optLong("accent", d.accent),
                background = o.optInt("background", d.background),
                cardAlpha = o.optDouble("cardAlpha", d.cardAlpha.toDouble()).toFloat(),
                corner = o.optInt("corner", d.corner),
                gap = o.optInt("gap", d.gap),
                border = o.optBoolean("border", d.border),
                textScale = o.optDouble("textScale", d.textScale.toDouble()).toFloat(),
                animations = o.optBoolean("animations", d.animations),
                titles = o.optBoolean("titles", d.titles),
                darkMap = o.optBoolean("darkMap", d.darkMap),
                mapStyle = o.optString("mapStyle", d.mapStyle),
                seconds = o.optBoolean("seconds", d.seconds),
                cardTint = o.optBoolean("cardTint", d.cardTint),
                theme = o.optString("theme", d.theme),
                font = o.optString("font", d.font),
                intro = o.optBoolean("intro", d.intro),
                introStyle = o.optString("introStyle", d.introStyle),
                introSeconds = o.optDouble("introSeconds", d.introSeconds.toDouble()).toFloat()
            )
        } catch (e: Exception) {
            // Poškozené nastavení: zůstane výchozí vzhled.
        }
        // Verze 2.2: mapy Mapy.com a OpenStreetMap se jednorázově vymění za CARTO (Kuba si to přál).
        val flag = "map_migrated_v22"
        if (!Prefs.shared().getBoolean(flag, false)) {
            Prefs.shared().edit().putBoolean(flag, true).apply()
            if (_state.value.mapStyle in setOf("basic", "osm")) update { it.copy(mapStyle = MapSources.FALLBACK) }
        }
        // Verze 3.0.4: CARTO chce API klíč – mapy CARTO se jednorázově vymění za Esri Silniční (Kuba si to přál).
        val esri = "map_esri_v304"
        if (!Prefs.shared().getBoolean(esri, false)) {
            Prefs.shared().edit().putBoolean(esri, true).apply()
            if (_state.value.mapStyle.startsWith("carto")) update { it.copy(mapStyle = MapSources.FALLBACK) }
        }
        // Verze 3.0.4: jednorázově kovové pozadí a průhledné widgety (Kuba si to přál).
        val kov = "kov_v304"
        if (!Prefs.shared().getBoolean(kov, false)) {
            Prefs.shared().edit().putBoolean(kov, true).apply()
            update { it.copy(background = METAL_BACKGROUND, cardAlpha = 0f, border = false) }
        }
        // Verze 6.0.1: jednorázově vzhled ze Sandboxu (Kuba 19. 12. 2026) – ostré rohy, bez animací a nadpisů,
        // světlá satelitní mapa, úvod 3 s.
        val v601 = "vzhled_v601"
        if (!Prefs.shared().getBoolean(v601, false)) {
            Prefs.shared().edit().putBoolean(v601, true).apply()
            update {
                it.copy(
                    background = METAL_BACKGROUND, cardAlpha = 0f, border = false, corner = 0,
                    animations = false, titles = false, darkMap = false, mapStyle = "esri_sat", introSeconds = 3f
                )
            }
        }
    }

    fun update(change: (Appearance) -> Appearance) {
        val a = change(_state.value)
        _state.value = a
        val o = JSONObject()
            .put("accent", a.accent)
            .put("background", a.background)
            .put("cardAlpha", a.cardAlpha.toDouble())
            .put("corner", a.corner)
            .put("gap", a.gap)
            .put("border", a.border)
            .put("textScale", a.textScale.toDouble())
            .put("animations", a.animations)
            .put("titles", a.titles)
            .put("darkMap", a.darkMap)
            .put("mapStyle", a.mapStyle)
            .put("seconds", a.seconds)
            .put("cardTint", a.cardTint)
            .put("theme", a.theme)
            .put("font", a.font)
            .put("intro", a.intro)
            .put("introStyle", a.introStyle)
            .put("introSeconds", a.introSeconds.toDouble())
        try {
            Prefs.shared().edit().putString(KEY, o.toString()).apply()
        } catch (e: Exception) {
            // Neuloženo.
        }
    }

    fun reset() = update { Appearance() }
}
