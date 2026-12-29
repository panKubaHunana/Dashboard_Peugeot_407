package cz.kuba.dash407.car

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Stav klimatizace, jak ho hlásí auto (jen čtení, ovládat ji Dash neumí). */
data class Climate(
    val ac: Boolean,
    val frontDefrost: Boolean,
    val rearDefrost: Boolean,
    /** Ventilátor 0–15 podle rádia (auta mívají 7 nebo 8 stupňů). */
    val fan: Int,
    val airUp: Boolean,
    val airFace: Boolean,
    val airDown: Boolean,
    /** Vnitřní cirkulace; venkovní vzduch = klimatizace běží a vnitřní cirkulace je vypnutá. */
    val inside: Boolean,
    val outside: Boolean,
    /** Nastavená teplota vlevo a vpravo, jak se ukazuje na liště; null = auto ji neposlalo. */
    val left: String? = null,
    val right: String? = null,
)

/**
 * 6.0.4: signalizace klimatizace na spodní liště. Aplikace rádia com.qf.vehicle čte CAN box a údaje posílá
 * spouštěčům, které si o ně řeknou v globálním nastavení (WRITE_SECURE_SETTINGS, stejné oprávnění jako lišty).
 * Jestli CAN box klimatizaci Peugeotu 407 posílá, ukáže až test v autě; bez údajů zůstává lišta jako dřív.
 */
@SuppressLint("StaticFieldLeak") // drží se jen applicationContext
object ClimateLink {
    private const val TAG = "ClimateLink"
    private const val ACTION = "com.qf.vehicle.action.DATA_SHARE"
    private const val EXTRA = "extra_DATA_SHARE"
    private const val LAUNCHERS = "KeyAllPackages"
    /** Klimatizace a (6.7) karoserie: světla a ruční brzda. */
    private val WANTED = listOf("KeyShareAcState", "KeyShareCarbodyState")
    private const val MAGIC = 0x2E
    private const val TYPE_CLIMATE = 1

    private val _state = MutableStateFlow<Climate?>(null)
    /** null = auto zatím o klimatizaci nic neposlalo. */
    val state: StateFlow<Climate?> = _state
    private var app: Context? = null
    @Volatile private var heard = 0
    @Volatile private var lastHex = ""

    fun init(context: Context) {
        if (app != null) return
        val a = context.applicationContext
        app = a
        try {
            ContextCompat.registerReceiver(a, receiver, IntentFilter(ACTION), ContextCompat.RECEIVER_EXPORTED)
            subscribe(a)
        } catch (e: Exception) {
            Log.w(TAG, "údaje klimatizace nejde přijímat", e)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val d = try { intent.getByteArrayExtra(EXTRA) } catch (e: Exception) { null } ?: return
            heard++
            if (McuLink.isPaused) return
            // Do přehledu Auto a signály, aby šel význam bajtů ověřit z fotky.
            if (d.size > 1) CarRepo.logRaw("QF " + (d[1].toInt() and 0xFF), d)
            if (BodySignals.onShare(d)) return
            val c = decode(d) ?: return
            lastHex = d.take(12).joinToString(" ") { String.format("%02X", it.toInt() and 0xFF) }
            _state.value = c
        }
    }

    /** Zapíše Dash 407 mezi spouštěče, kterým rádio údaje posílá. Ostatní zapsané nechá být. */
    private fun subscribe(c: Context) {
        if (!allowed(c)) return
        val r = c.contentResolver
        val listed = Settings.Global.getString(r, LAUNCHERS).orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }
        if (c.packageName !in listed) Settings.Global.putString(r, LAUNCHERS, (listed + c.packageName).joinToString(","))
        for (want in WANTED) {
            val key = c.packageName + want
            if (Settings.Global.getString(r, key) != "1") Settings.Global.putString(r, key, "1")
        }
    }

    private fun allowed(c: Context) =
        c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Teplota je v půlstupních; krajní hodnoty jsou LO (nejchladnější) a HI (nejteplejší). */
    private fun temperature(raw: Int): String? = when (raw) {
        0xFE -> null
        0 -> "LO"
        0xFF -> "HI"
        else -> "${raw / 2}${if (raw % 2 == 1) ",5" else ""}°"
    }

    /** Zpráva typu 1: bajt 2 = 0x80 zapnuto, 0x40 A/C, 0x10 vnitřní cirkulace. Další příznaky v bajtech 2 a 3, směr vzduchu a ventilátor v bajtu 4, teploty v bajtech 7 a 8. */
    fun decode(d: ByteArray): Climate? {
        fun u(i: Int) = d[i].toInt() and 0xFF
        if (d.size < 11 || u(0) != MAGIC || u(1) != TYPE_CLIMATE) return null
        return Climate(
            ac = u(2) and 0x40 != 0,
            frontDefrost = u(3) and 0x80 != 0,
            rearDefrost = u(3) and 0x40 != 0,
            fan = u(4) and 0x0F,
            airUp = u(4) and 0x80 != 0,
            airFace = u(4) and 0x40 != 0,
            airDown = u(4) and 0x20 != 0,
            inside = u(2) and 0x10 != 0,
            outside = u(2) and 0x80 != 0 && u(2) and 0x10 == 0,
            left = temperature(u(7)),
            right = temperature(u(8)),
        )
    }

    /** Pro Nastavení › Lišty. */
    fun diagnostics(c: Context): String = "Klimatizace: " + when {
        lastHex.isNotEmpty() -> "auto stav posílá · $lastHex"
        !allowed(c) -> "chybí oprávnění z ADB"
        heard > 0 -> "rádio posílá jiné údaje z auta, klimatizaci ne ($heard zpráv)"
        else -> "rádio zatím nic neposlalo"
    }
}
