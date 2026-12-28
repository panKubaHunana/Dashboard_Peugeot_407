package cz.kuba.dash407.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class DialContact(val name: String, val number: String)

/**
 * Rychlá volba: pět vlastních kontaktů uložených jen v rádiu. Volá se přes mobil spárovaný s rádiem ([CallState]);
 * jen na zařízení bez telefonu rádia (tablet) přes Android.
 */
object QuickDial {
    const val SLOTS = 5
    private const val KEY = "quickdial_v1"

    private val _slots = MutableStateFlow<List<DialContact?>>(List(SLOTS) { null })
    val slots: StateFlow<List<DialContact?>> = _slots
    private var loaded = false

    fun init() {
        if (loaded) return
        loaded = true
        val raw = try { Prefs.shared().getString(KEY, null) } catch (e: Exception) { null } ?: return
        try {
            val o = JSONObject(raw)
            val a = o.optJSONArray("slots") ?: JSONArray()
            _slots.value = List(SLOTS) { i ->
                a.optJSONObject(i)?.let { c ->
                    val n = c.optString("number")
                    if (n.isBlank()) null else DialContact(c.optString("name").ifBlank { n }, n)
                }
            }
        } catch (e: Exception) {
            // Poškozené nastavení: prázdné sloty.
        }
    }

    private fun save() {
        val a = JSONArray()
        for (c in _slots.value) a.put(if (c == null) JSONObject() else JSONObject().put("name", c.name).put("number", c.number))
        try {
            Prefs.shared().edit().putString(KEY, JSONObject().put("slots", a).toString()).apply()
        } catch (e: Exception) {
            // Neuloženo.
        }
    }

    private const val KEY_PHONE_APP = "quickdial_phone_app"

    /** Balíček aplikace, která v rádiu obsluhuje telefon přes Bluetooth (seznam kontaktů z mobilu). */
    fun phoneApp(): String = try { Prefs.shared().getString(KEY_PHONE_APP, "") ?: "" } catch (e: Exception) { "" }

    fun setPhoneApp(pkg: String) {
        try { Prefs.shared().edit().putString(KEY_PHONE_APP, pkg).apply() } catch (e: Exception) { }
    }

    /** Aplikace, které vypadají jako telefon / Bluetooth (nabídnou se nahoře ve výběru). */
    fun phoneCandidates(apps: List<AppEntry>): List<AppEntry> {
        val keys = listOf("bt", "bluetooth", "phone", "dial", "telefon", "contact", "kontakt", "call", "hands")
        return apps.filter { a ->
            val p = a.packageName.lowercase()
            val l = a.label.lowercase()
            keys.any { k -> p.contains(k) || l.contains(k) }
        }
    }

    /** Všechny kontakty s číslem, které rádio dovolí přečíst (podle abecedy). Volat mimo hlavní vlákno. */
    fun allContacts(context: Context): List<DialContact> {
        if (!canRead(context)) return emptyList()
        val out = ArrayList<DialContact>()
        val seen = HashSet<String>()
        try {
            context.contentResolver.query(
                Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null,
                Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val number = c.getString(1) ?: continue
                    val name = c.getString(0) ?: number
                    if (seen.add(name + "|" + number.filter { it.isDigit() })) out.add(DialContact(name, number))
                }
            }
        } catch (e: Exception) {
            return emptyList()
        }
        return out
    }

    /** Která aplikace v rádiu obslouží volání (pro diagnostiku), nebo null. */
    fun callHandler(context: Context): String? = try {
        val i = Intent(Intent.ACTION_CALL, Uri.parse("tel:123"))
        val r = context.packageManager.resolveActivity(i, 0) ?: context.packageManager.resolveActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:123")), 0)
        r?.activityInfo?.let { it.loadLabel(context.packageManager).toString() + " (" + it.packageName + ")" }
    } catch (e: Exception) {
        null
    }

    fun setSlot(index: Int, contact: DialContact?) {
        if (index !in 0 until SLOTS) return
        _slots.value = _slots.value.toMutableList().also { it[index] = contact }
        save()
    }

    fun canRead(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun canCall(context: Context) =
        context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    /** Přečte jméno a číslo z výsledku výběru kontaktu (bez nutnosti oprávnění číst všechny kontakty). */
    fun fromPick(context: Context, uri: Uri): DialContact? = try {
        context.contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val number = c.getString(1)
                if (number.isNullOrBlank()) null else DialContact(c.getString(0) ?: number, number)
            } else null
        }
    } catch (e: Exception) {
        null
    }

    /**
     * Otevře kontakty: zvolenou aplikaci pro telefon (Bluetooth v rádiu), jinak aplikaci kontaktů.
     * Vrací false, když nic nešlo otevřít – pak se má nabídnout výběr aplikace.
     */
    fun openContacts(context: Context): Boolean {
        val pkg = phoneApp()
        if (pkg.isNotBlank()) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                try {
                    context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return true
                } catch (e: Exception) {
                    // Zkusí další způsob.
                }
            }
        }
        val tries = listOf(
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS),
            Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
        )
        for (i in tries) {
            try {
                context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: Exception) {
                // Zkusí další způsob.
            }
        }
        return false
    }

    /** Jméno vlastního kontaktu Rychlé volby podle čísla, nebo null. */
    fun nameFor(number: String): String? {
        init()
        return _slots.value.firstOrNull { it != null && CallSession.sameNumber(it.number, number) }?.name
    }

    /** Druhé klepnutí hned po prvním by vytočilo hovor dvakrát. */
    private const val AGAIN_MS = 2_000L
    private var calledAt = 0L

    fun call(context: Context, number: String, direct: Boolean) {
        val now = Clock.mono()
        if (calledAt > 0L && now - calledAt < AGAIN_MS) return
        if (!CallSession.canDial(CallState.state.value)) {
            Toast.makeText(context, "Už probíhá hovor, nejdřív ho ukonči", Toast.LENGTH_LONG).show()
            return
        }
        calledAt = now
        if (CallState.hasRadioPhone(context)) {
            CallState.dial(context, nameFor(number), number)
            return
        }
        val uri = Uri.parse("tel:" + Uri.encode(number))
        val action = if (direct && canCall(context)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        try {
            context.startActivity(Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            // 6.0.4: okno hovoru; ACTION_DIAL jen otevře číselník, tam se ještě nevolá.
            if (action == Intent.ACTION_CALL) CallState.dialed(nameFor(number), number)
        } catch (e: Exception) {
            Toast.makeText(context, "Rádio nemá aplikaci pro volání", Toast.LENGTH_LONG).show()
        }
    }
}
