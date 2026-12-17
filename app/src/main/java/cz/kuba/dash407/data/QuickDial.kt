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
 * Rychlá volba: pět vlastních kontaktů (uložených jen v rádiu), nebo oblíbené kontakty
 * z databáze kontaktů v rádiu (hvězdička). Číslo se volá přes systém, takže záleží, co v rádiu
 * volání obsluhuje (SIM, nebo aplikace pro Bluetooth telefon).
 */
object QuickDial {
    const val SLOTS = 5
    private const val KEY = "quickdial_v1"

    private val _mode = MutableStateFlow("mine")
    /** "mine" = pět vlastních kontaktů, "starred" = oblíbené kontakty. */
    val mode: StateFlow<String> = _mode
    private val _slots = MutableStateFlow<List<DialContact?>>(List(SLOTS) { null })
    val slots: StateFlow<List<DialContact?>> = _slots
    private var loaded = false
    private var lastDialAt = -1L
    private var lastHandler: String? = null

    fun init() {
        if (loaded) return
        loaded = true
        val raw = try { Prefs.shared().getString(KEY, null) } catch (e: Exception) { null } ?: return
        try {
            val o = JSONObject(raw)
            _mode.value = o.optString("mode", "mine").let { if (it == "starred") it else "mine" }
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
            Prefs.shared().edit().putString(KEY, JSONObject().put("mode", _mode.value).put("slots", a).toString()).apply()
        } catch (e: Exception) {
            // Neuloženo.
        }
    }

    fun setMode(m: String) { _mode.value = m; save() }

    private const val KEY_PHONE_APP = "quickdial_phone_app"

    /** Balíček aplikace, která v rádiu obsluhuje telefon přes Bluetooth (seznam kontaktů z mobilu). */
    fun phoneApp(): String = try { Prefs.shared().getString(KEY_PHONE_APP, "") ?: "" } catch (e: Exception) { "" }

    fun setPhoneApp(pkg: String) {
        try { Prefs.shared().edit().putString(KEY_PHONE_APP, pkg).apply() } catch (e: Exception) { }
        CallState.phoneAppChanged()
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

    /** Oblíbené kontakty (s hvězdičkou) a jejich hlavní číslo, podle abecedy. Volat mimo hlavní vlákno. */
    fun starred(context: Context): List<DialContact> {
        if (!canRead(context)) return emptyList()
        val byContact = LinkedHashMap<Long, Pair<DialContact, Boolean>>()
        try {
            context.contentResolver.query(
                Phone.CONTENT_URI,
                arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.IS_PRIMARY),
                ContactsContract.Contacts.STARRED + "=1", null,
                Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val number = c.getString(2) ?: continue
                    val primary = c.getInt(3) != 0
                    val old = byContact[id]
                    if (old == null || (primary && !old.second)) {
                        byContact[id] = DialContact(c.getString(1) ?: number, number) to primary
                    }
                }
            }
        } catch (e: Exception) {
            return emptyList()
        }
        return byContact.values.map { it.first }
    }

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

    /** Open only the configured phone app or the resolved handler, never generic Contacts. */
    fun openPhone(context: Context, preferred: String?): Boolean {
        val resolved = try {
            context.packageManager.resolveActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        } catch (e: Exception) { null }
        for (pkg in listOfNotNull(phoneApp().takeIf { it.isNotBlank() }, preferred, lastHandler, resolved).distinct()) {
            if (pkg == context.packageName || pkg == "android") continue
            try {
                val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: continue
                context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: Exception) {
                android.util.Log.w("Dash407Call", "Native phone open failed: ${e.javaClass.simpleName}")
            }
        }
        return false
    }

    /** Ruční návrat do nativního ovládání. Nikdy automaticky nevytáčí druhý hovor. */
    fun openNativePhone(context: Context) {
        if (!openPhone(context, null)) {
            Toast.makeText(context, "Vyber Bluetooth telefon rádia v Nastavení › Telefon a kontakty", Toast.LENGTH_LONG).show()
        }
    }

    fun call(context: Context, number: String, direct: Boolean) {
        if (number.isBlank()) return
        // Zabrání jen bezprostřednímu dvojkliku, nikoli novému hovoru po ukončení starého.
        val now = android.os.SystemClock.elapsedRealtime()
        if (!CallSession.shouldPassDial(lastDialAt, now)) return
        val uri = Uri.parse("tel:" + Uri.encode(number))
        val action = if (direct && canCall(context)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Keep the existing, working system call route. Do not select a SIM or issue a second call.
        val handler = try {
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        } catch (e: Exception) { null }
        try {
            android.util.Log.i("Dash407Diag", "Dial route: action=$action handler=${handler ?: "unknown"}")
            context.startActivity(intent)
        } catch (e: Exception) {
            android.util.Log.w("Dash407Call", "Dial launch failed: ${e.javaClass.simpleName}")
            Toast.makeText(context, "Rádio nemá dostupnou aplikaci pro volání", Toast.LENGTH_LONG).show()
            return
        }
        lastDialAt = now
        lastHandler = handler
        if (action == Intent.ACTION_CALL && CallState.observationEnabled.value) {
            CallState.dialed(_slots.value.firstOrNull { it?.number == number }?.name, number, handler)
        }
        // ACTION_DIAL only opens the dialer; never claim an active call from that alone.
    }
}
