package cz.kuba.dash407.car

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import cz.kuba.dash407.data.Prefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Zpráva typu 2 aplikace rádia com.qf.vehicle: světla a ruční brzda, jak je CAN box čte ze sběrnice auta. */
data class CarBody(val lights: Boolean, val handbrake: Boolean) {
    companion object {
        /** null = jiná zpráva, nebo prázdná (samé 00/FF = CAN box v tomto autě nic z toho neposílá). */
        fun decode(d: ByteArray): CarBody? {
            fun u(i: Int) = d[i].toInt() and 0xFF
            if (d.size < 20 || u(0) != 0x2E || u(1) != 2) return null
            if ((2 until d.size).all { u(it) == 0 || u(it) == 0xFF }) return null
            // Bajt 2: 0x80 dálková, 0x40 potkávací; bajt 3: 0x80 obrysová; bajt 6: 0x10 ruční brzda.
            return CarBody(lights = u(2) and 0xC0 != 0 || u(3) and 0x80 != 0, handbrake = u(6) and 0x10 != 0)
        }
    }
}

/**
 * Jeden údaj ze dvou zdrojů: CAN box a samostatný vodič rádia. CAN box má přednost, ale teprve až údaj
 * aspoň jednou hlásil jako zapnutý. Kdyby ho v tomto autě vůbec neposílal, jeho trvalá nula by jinak
 * tvrdila „povoleno“ i se zataženou brzdou.
 */
class TwoSource(var proven: Boolean = false) {
    var can: Boolean? = null; private set
    var wire: Boolean? = null; private set
    /** Kdy se zdroj naposledy změnil (pro porovnání zpoždění v Auto a signály). */
    var canChanged = 0L; private set
    var wireChanged = 0L; private set
    private var canHeard = 0L

    fun can(on: Boolean, now: Long) {
        if (on != can) { can = on; canChanged = now }
        canHeard = now
        if (on) proven = true
    }

    fun wire(on: Boolean, now: Long) {
        if (on != wire) { wire = on; wireChanged = now }
    }

    val value: Boolean?
        get() {
            // CAN box mlčí a vodič se od té doby změnil: platí vodič (jeho běžné zpoždění je asi 10 s).
            val canSilent = wire != null && wire != can && wireChanged > canHeard + WIRE_LAG_MS
            return if (proven && can != null && !canSilent) can else wire
        }

    private companion object { const val WIRE_LAG_MS = 15_000L }
}

/**
 * 6.7: ruční brzda a světla. Dřív se četly jen vodiče rádia ze služby MCU: vodič ruční brzdy v autě nic
 * neposílal (na widgetu zůstala pomlčka) a světla přicházela asi o 10 s později.
 */
object BodySignals {
    private const val TAG = "BodySignals"
    /** Stav vodiče ruční brzdy v globálním nastavení rádia (překlep je výrobce). */
    private const val GLOBAL_BRAKE = "qf.vehilce.handbrake"
    private const val PROVEN_LIGHTS = "can_lights_proven"
    private const val PROVEN_BRAKE = "can_brake_proven"

    private var app: Context? = null
    private var lights = TwoSource()
    private var brake = TwoSource()
    private var heard = 0

    @Synchronized
    fun init(context: Context) {
        if (app != null) return
        val a = context.applicationContext
        app = a
        lights.proven = Prefs.shared().getBoolean(PROVEN_LIGHTS, false)
        brake.proven = Prefs.shared().getBoolean(PROVEN_BRAKE, false)
        try {
            // Jen změna: hodnota, která se nikdy nezmění, může patřit nezapojenému vodiči.
            a.contentResolver.registerContentObserver(Settings.Global.getUriFor(GLOBAL_BRAKE), false,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean, uri: Uri?) { globalBrake(a)?.let { onWireBrake(it == "1") } }
                })
        } catch (e: Exception) {
            Log.w(TAG, "stav ruční brzdy v nastavení rádia nejde sledovat", e)
        }
    }

    private fun globalBrake(c: Context): String? =
        try { Settings.Global.getString(c.contentResolver, GLOBAL_BRAKE) } catch (e: Exception) { null }

    /** Zpráva com.qf.vehicle; vrací, jestli to byl stav karoserie. */
    @Synchronized
    fun onShare(d: ByteArray, now: Long = System.currentTimeMillis()): Boolean {
        val b = CarBody.decode(d) ?: return false
        heard++
        val hadLights = lights.proven; val hadBrake = brake.proven
        lights.can(b.lights, now)
        brake.can(b.handbrake, now)
        if (lights.proven != hadLights || brake.proven != hadBrake) {
            Prefs.shared().edit().putBoolean(PROVEN_LIGHTS, lights.proven).putBoolean(PROVEN_BRAKE, brake.proven).apply()
        }
        publish()
        return true
    }

    @Synchronized
    fun onWireLights(on: Boolean, now: Long = System.currentTimeMillis()) { lights.wire(on, now); publish() }

    @Synchronized
    fun onWireBrake(on: Boolean, now: Long = System.currentTimeMillis()) { brake.wire(on, now); publish() }

    /** Promítne poslední známý stav (i po skončení ukázkového režimu). */
    @Synchronized
    fun publish() {
        if (McuLink.isPaused) return
        val l = lights.value; val b = brake.value
        CarRepo.update { if (it.headlights == l && it.handbrake == b) it else it.copy(headlights = l, handbrake = b) }
    }

    /** Pro Auto a signály: co a kdy hlásil který zdroj. */
    @Synchronized
    fun diagnostics(c: Context): List<String> {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        fun one(v: Boolean?, at: Long) = if (v == null) "nic" else (if (v) "ano " else "ne ") + time.format(Date(at))
        fun row(name: String, s: TwoSource) = "$name: CAN box ${one(s.can, s.canChanged)}" +
            (if (s.can != null && !s.proven) " (zatím neověřeno)" else "") + " · vodič ${one(s.wire, s.wireChanged)}"
        return listOf(
            row("Světla", lights),
            row("Ruční brzda", brake) + " · nastavení rádia ${globalBrake(c) ?: "nic"}",
            "Zprávy o karoserii z CAN boxu: $heard"
        )
    }
}
