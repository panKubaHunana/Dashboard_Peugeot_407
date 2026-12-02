package cz.kuba.dash407.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Offline mapa silnic ČR (soubor osm-cz.zip z GitHubu, vyrábí ho jednou měsíčně workflow osm-cz.yml).
 * Uvnitř jeden JSON na čtverec mřížky SpeedLimit – typ silnice se pak určuje bez internetu.
 */
object OfflineRoads {
    private const val BASE = "https://github.com/panKubaHunana/Dashboard_Peugeot_407/releases/download/osm-cz/"
    private const val META_URL = BASE + "osm-cz.json"
    private const val ZIP_URL = BASE + "osm-cz.zip"
    private const val KEY_DATE = "osm_cz_date"
    private const val KEY_CHECKED = "osm_cz_checked"

    data class State(
        val installedDate: String? = null,
        val sizeBytes: Long = 0,
        val remoteDate: String? = null,
        val remoteSize: Long = 0,
        /** 0..1 při stahování, null = nestahuje se. */
        val progress: Float? = null,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var file: File? = null
    @Volatile private var zip: ZipFile? = null
    private var ctx: Context? = null

    // Česko (s rezervou) – mimo něj se data berou ze serveru jako dřív.
    private const val MIN_LAT = 48.5
    private const val MAX_LAT = 51.1
    private const val MIN_LON = 12.0
    private const val MAX_LON = 18.9

    fun init(context: Context) {
        if (ctx != null) return
        ctx = context.applicationContext
        file = File(context.applicationContext.filesDir, "osm-cz.zip")
        scope.launch {
            open()
            // Jednou denně zjistit, jestli na GitHubu nejsou novější data; na Wi-Fi rovnou stáhnout.
            val last = try { Prefs.shared().getLong(KEY_CHECKED, 0L) } catch (e: Exception) { 0L }
            if (System.currentTimeMillis() - last > 86_400_000L) {
                checkRemote()
                val s = _state.value
                val newer = s.remoteDate != null && (s.installedDate == null || s.remoteDate > s.installedDate)
                if (newer && s.installedDate != null && unmetered()) download()
            }
        }
    }

    @Synchronized
    private fun open() {
        val f = file ?: return
        try { zip?.close() } catch (e: Exception) { }
        zip = null
        if (!f.exists()) {
            _state.value = _state.value.copy(installedDate = null, sizeBytes = 0)
            return
        }
        try {
            val z = ZipFile(f)
            val meta = z.getEntry("meta.json")?.let { JSONObject(z.getInputStream(it).bufferedReader().readText()) }
            zip = z
            _state.value = _state.value.copy(installedDate = meta?.optString("date"), sizeBytes = f.length())
        } catch (e: Exception) {
            f.delete()
            _state.value = _state.value.copy(installedDate = null, sizeBytes = 0, error = "soubor byl poškozený – stáhni znovu")
        }
    }

    /** Je poloha pokrytá offline daty? (pak chybějící čtverec = žádná silnice, bez dotazu na server) */
    fun covers(lat: Double, lon: Double): Boolean =
        zip != null && lat in MIN_LAT..MAX_LAT && lon in MIN_LON..MAX_LON

    /** Obsah čtverce, nebo null, když v něm nic není. */
    fun cell(name: String): String? {
        val z = zip ?: return null
        return try {
            synchronized(this) {
                val e = z.getEntry("$name.json") ?: return null
                z.getInputStream(e).bufferedReader().use { it.readText() }
            }
        } catch (e: Exception) { null }
    }

    // Čerpací stanice z offline mapy (poslední čtverec v paměti).
    private var fuelKey: String? = null
    private var fuelList: List<Station> = emptyList()

    @Volatile private var fuelLoading: String? = null

    /**
     * Čerpací stanice ve čtverci polohy (s přesahem ~250 m); bez offline mapy prázdné.
     * Nový čtverec se načte na pozadí – do té doby vrací stanice předchozího (volá se z hlavního vlákna).
     */
    fun fuelStations(lat: Double, lon: Double): List<Station> {
        if (!covers(lat, lon)) return emptyList()
        val key = "${Math.floor(lat / 0.01).toLong()}_${Math.floor(lon / 0.015).toLong()}"
        synchronized(this) {
            if (key == fuelKey) return fuelList
            if (fuelLoading == key) return fuelList
            fuelLoading = key
        }
        scope.launch {
            val list = ArrayList<Station>()
            try {
                val a = cell(key)?.let { JSONObject(it).optJSONArray("fuel") }
                if (a != null) for (i in 0 until a.length()) {
                    val e = a.getJSONArray(i)
                    val la = e.getLong(0) / 1e6
                    val lo = e.getLong(1) / 1e6
                    list.add(Station("osm%.5f,%.5f".format(java.util.Locale.US, la, lo), e.optString(2, "Čerpací stanice"), la, lo))
                }
            } catch (e: Exception) { }
            synchronized(this@OfflineRoads) { fuelKey = key; fuelList = list; fuelLoading = null }
        }
        return fuelList
    }

    private fun unmetered(): Boolean {
        val cm = ctx?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun checkRemote() {
        try {
            val m = JSONObject(Net.getText(META_URL, 15_000))
            _state.value = _state.value.copy(remoteDate = m.optString("date").ifBlank { null }, remoteSize = m.optLong("size"), error = null)
            try { Prefs.shared().edit().putLong(KEY_CHECKED, System.currentTimeMillis()).apply() } catch (e: Exception) { }
        } catch (e: Exception) {
            _state.value = _state.value.copy(error = if (e is HttpError && e.code == 404) "data na GitHubu zatím nejsou" else "bez internetu")
        }
    }

    /** Stáhne (nebo obnoví) offline mapu. */
    fun startDownload() {
        if (_state.value.progress != null) return
        scope.launch { download() }
    }

    private fun download() {
        val f = file ?: return
        _state.value = _state.value.copy(progress = 0f, error = null)
        val tmp = File(f.path + ".tmp")
        try {
            val meta = try { JSONObject(Net.getText(META_URL, 15_000)) } catch (e: Exception) { null }
            fetch(ZIP_URL, tmp, meta?.optLong("size") ?: 0L)
            val want = meta?.optString("sha256").orEmpty()
            if (want.isNotBlank() && sha256(tmp) != want) throw IllegalStateException("kontrolní součet nesedí")
            synchronized(this) {
                try { zip?.close() } catch (e: Exception) { }
                zip = null
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            }
            open()
            SpeedLimit.clearCache()
            synchronized(this) { fuelKey = null; fuelList = emptyList() }
            _state.value = _state.value.copy(progress = null, remoteDate = meta?.optString("date") ?: _state.value.remoteDate)
        } catch (e: Exception) {
            tmp.delete()
            open()
            _state.value = _state.value.copy(progress = null, error = "stažení se nepovedlo (${e.message ?: "chyba"})")
        }
    }

    private fun fetch(start: String, target: File, expected: Long) {
        var url = start
        var c: HttpURLConnection
        var hops = 0
        // GitHub přesměruje na úložiště souborů; přesměrování sledujeme ručně.
        while (true) {
            c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 20_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "Dash407-OfflineRoads")
            val code = c.responseCode
            if (code in 300..399 && hops < 5) {
                url = c.getHeaderField("Location") ?: throw HttpError(code)
                c.disconnect()
                hops++
                continue
            }
            if (code !in 200..299) throw HttpError(code)
            break
        }
        try {
            val total = c.contentLengthLong.takeIf { it > 0 } ?: expected
            var done = 0L
            var shown = -1
            c.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else -1
                        if (pct != shown) {
                            shown = pct
                            _state.value = _state.value.copy(progress = if (total > 0) done.toFloat() / total else -1f)
                        }
                    }
                }
            }
            if (total > 0 && done < total) throw IllegalStateException("soubor není celý")
        } finally {
            c.disconnect()
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Smazat offline mapu (uvolní místo; typ silnice se pak bere zase ze serveru). */
    fun remove() {
        synchronized(this) {
            try { zip?.close() } catch (e: Exception) { }
            zip = null
            file?.delete()
        }
        SpeedLimit.clearCache()
        synchronized(this) { fuelKey = null; fuelList = emptyList() }
        _state.value = _state.value.copy(installedDate = null, sizeBytes = 0)
    }
}
