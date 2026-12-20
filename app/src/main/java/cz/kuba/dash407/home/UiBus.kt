package cz.kuba.dash407.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Panely, které se otevírají přes plochy. */
enum class Panel { APPS, SETTINGS, FUEL, CAR, APPEARANCE, DESTINATION, PICKER, PAGES, OBD, SERVICE, CARAPPS, LOGBOOK }

/** Společný stav uživatelského rozhraní, aby ho widgety mohly ovládat. */
object UiBus {
    var panel by mutableStateOf<Panel?>(null)
    var editing by mutableStateOf(false)
    var slot by mutableStateOf(Slot.CENTER)
    var selected by mutableStateOf<String?>(null)
    /** 3.0.4: Rychlá volba v pozadí, která je právě na 3 s ukázaná navrchu (id buňky). */
    var raisedBack by mutableStateOf<String?>(null)
    var showGrid by mutableStateOf(true)
    /** 6.0.3: běží úvodní animace (podržení pro úpravy se pak nehlídá). */
    var introShowing = false
    /** 0 = widgety, 1 = aplikace do doku. */
    var pickerTab by mutableStateOf(0)

    /** 6.0.3: smí podržení prstu 2 s otevřít úpravy plochy? Jen na ploše s widgety, bez panelu. */
    fun canHoldEdit(): Boolean = !editing && panel == null && slot != Slot.MENU && !introShowing

    /**
     * 6.0.3: tah dolů v panelu (Nastavení, Kniha jízd…) zavře panel. Když byl otevřený z Menu, vrátí se
     * rovnou o plochu výš – stejně jako tah dolů v Menu (Kuba: z Nastavení tahem dolů zpět na Knihu jízd).
     */
    fun closeDown() {
        panel = null
        if (slot != Slot.MENU) return
        val pages = LayoutStore.pages.value
        var y = slot.dy
        while (true) {
            y -= 1
            val target = Slot.at(0, y) ?: return
            if (pages.firstOrNull { it.slot == target }?.enabled == true) { selected = null; slot = target; return }
        }
    }

    fun open(p: Panel) {
        panel = p
    }

    fun close() {
        panel = null
    }

    /** Tlačítko Domů: zavřít vše a zpět na střední plochu. */
    fun home() {
        panel = null
        editing = false
        selected = null
        slot = Slot.CENTER
    }
}
