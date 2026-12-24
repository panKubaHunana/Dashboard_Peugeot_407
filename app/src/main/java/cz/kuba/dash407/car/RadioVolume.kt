package cz.kuba.dash407.car

import android.annotation.SuppressLint
import android.content.Context
import android.os.IBinder
import android.os.Parcel
import android.util.Log

/**
 * 6.0.4: hlasitost rádia s firmwarem QF (K706). Zvuk do reproduktorů zesiluje MCU, hlasitost Androidu
 * na něj nemá vliv (proto „hudba 9 → 9“ ve verzi 6.0.3).
 *
 * 1. cesta: třída firmwaru android.qf.os.VolumeManager – stejné volání, jaké dělá knoflík rádia. Uloží úroveň,
 *    pošle ji do MCU a při 0 ztlumí.
 * 2. cesta (když třída není dostupná): přímý příkaz službě mcu_service. Zvuk se změní, ale rádio si
 *    novou úroveň nemusí zapamatovat, takže knoflík pak může navázat na starou.
 * Rozhraní popisuje https://github.com/ril3y/cart-dash (docs/head-units/k706.md), ověřené na stejném modelu.
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi")
object RadioVolume {
    private const val TAG = "RadioVolume"
    const val MAX = 32
    private const val SERVICE = "mcu_service"
    private const val IFACE = "android.qf.mcu.IMcuManager"
    private const val CALL_GET_VOLUME = 12
    private const val CALL_SET_VOLUME = 13

    /** Zdroj zvuku → (kde je aktuální úroveň, kde výchozí po startu). */
    private val LEVELS = mapOf(
        "media_type" to ("sys.media.vol" to "persist.sys.main_volume"),
        "btcall_type" to ("sys.call.vol" to "persist.sys.phone_volume"),
        "aux_type" to ("sys.aux.vol" to "persist.sys.aux_volume"),
        "radio_type" to ("sys.radio.vol" to "persist.sys.radio_volume"),
    )

    /** Výsledek jednoho kroku; [ok] = úroveň se opravdu změnila (nebo je na kraji rozsahu). */
    data class Result(val before: Int, val after: Int, val way: String, val ok: Boolean)

    fun next(level: Int, up: Boolean): Int = (level + if (up) 1 else -1).coerceIn(0, MAX)

    /** Jeden krok hlasitosti; null = tohle zařízení vlastní hlasitost QF nemá. */
    @Synchronized
    fun step(context: Context, up: Boolean): Result? {
        val vendor = vendorState(context)
        val binder = service()
        if (vendor == null && binder == null) return null
        val before = (if (levelStuck) binder?.let { getVolume(it) } else null) ?: level() ?: binder?.let { getVolume(it) } ?: return null
        val want = next(before, up)
        if (vendor != null) {
            val done = try {
                vendor.javaClass.getMethod("setVolumeVal", Int::class.javaPrimitiveType).invoke(vendor, want)
                true
            } catch (e: Throwable) {
                Log.w(TAG, "hlasitost přes firmware selhala", e)
                false
            }
            val after = level() ?: want
            if (done && after == want) levelStuck = false
            if (done && after == want) return Result(before, after, "rádio", true)
        }
        if (binder != null && setVolume(binder, want)) {
            // Uložená úroveň se nepohnula: příště vycházet z toho, co hlásí MCU.
            levelStuck = level() != want
            val after = getVolume(binder) ?: before
            return Result(before, after, "MCU", after == want)
        }
        return Result(before, level() ?: before, "rádio neodpovědělo", false)
    }

    /** Úroveň právě hrajícího zdroje, jak si ji pamatuje rádio. */
    private fun level(): Int? {
        val (now, start) = LEVELS[radioProp("sys.current.vol.type")] ?: LEVELS.getValue("media_type")
        return (radioProp(now)?.toIntOrNull() ?: radioProp(start)?.toIntOrNull())?.coerceIn(0, MAX)
    }

    // ---- 1. cesta: třída firmwaru ----

    private var opened = false
    private var levelStuck = false

    private fun vendorState(context: Context): Any? = try {
        allowQfClasses()
        val cls = Class.forName("android.qf.os.VolumeManager")
        val manager = cls.getMethod("getInstance").invoke(null)
        cls.getMethod("initVolumeManager", Context::class.java).invoke(manager, context.applicationContext)
        cls.getMethod("getCurrentVolumeState").invoke(manager)
    } catch (e: Throwable) {
        Log.i(TAG, "třída hlasitosti QF není dostupná: $e")
        null
    }

    /** Android 10 skrývá před aplikacemi neveřejné třídy; výjimka platí jen pro třídy firmwaru (android.qf). */
    private fun allowQfClasses() {
        if (opened) return
        opened = true
        try {
            val find = Class::class.java.getDeclaredMethod("getDeclaredMethod", String::class.java, arrayOf<Class<*>>()::class.java)
            val vm = Class.forName("dalvik.system.VMRuntime")
            val runtime = (find.invoke(vm, "getRuntime", arrayOf<Class<*>>()) as java.lang.reflect.Method).invoke(null)
            val exempt = find.invoke(vm, "setHiddenApiExemptions", arrayOf<Class<*>>(Array<String>::class.java)) as java.lang.reflect.Method
            exempt.invoke(runtime, arrayOf("Landroid/qf/") as Any)
        } catch (e: Throwable) {
            Log.i(TAG, "výjimka pro třídy QF nejde nastavit: $e")
        }
    }

    // ---- 2. cesta: služba MCU ----

    private fun service(): IBinder? = try {
        (Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, SERVICE) as? IBinder)
            ?.takeIf { it.interfaceDescriptor == IFACE }
    } catch (e: Throwable) {
        null
    }

    private fun getVolume(b: IBinder): Int? = call(b, CALL_GET_VOLUME, {}) { it.readInt().coerceIn(0, MAX) }

    private fun setVolume(b: IBinder, level: Int): Boolean = call(b, CALL_SET_VOLUME, { it.writeByte(level.toByte()) }) { true } ?: false

    private fun <T> call(b: IBinder, code: Int, write: (Parcel) -> Unit, read: (Parcel) -> T): T? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(IFACE)
            write(data)
            if (!b.transact(code, data, reply, 0)) return null
            reply.readException()
            read(reply)
        } catch (e: Throwable) {
            Log.w(TAG, "příkaz hlasitosti $code selhal", e)
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
