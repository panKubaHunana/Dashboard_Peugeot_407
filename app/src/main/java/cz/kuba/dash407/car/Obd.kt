package cz.kuba.dash407.car

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import cz.kuba.dash407.data.Clock
import cz.kuba.dash407.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

/** Nastavení OBD adaptéru ELM327 (Bluetooth nebo Wi-Fi). */
data class ObdConfig(
    /** "bt" nebo "wifi" */
    val mode: String = "bt",
    val btAddress: String = "",
    val btName: String = "",
    val host: String = "192.168.0.10",
    val port: Int = 35000,
    val autoConnect: Boolean = false,
    val intervalMs: Int = 500
)

/** Spárované zařízení Bluetooth. [notAdapter] = podle třídy zařízení jde o telefon, počítač nebo audio, ne o OBD adaptér. */
data class BtDevice(val name: String, val address: String, val notAdapter: String?)

/** Poslední známé hodnoty z auta přes OBD; null = adaptér je neposlal. */
data class ObdLive(
    val connected: Boolean = false,
    val busy: Boolean = false,
    val status: String = "Odpojeno",
    val adapter: String? = null,
    val rpm: Int? = null,
    val speedKmh: Int? = null,
    val coolantC: Int? = null,
    val intakeC: Int? = null,
    val mapKpa: Int? = null,
    val loadPct: Int? = null,
    val throttlePct: Int? = null,
    val volts: Double? = null,
    /** 4.0: venkovní teplota (PID 46), průtok vzduchu g/s (10), tlak v railu bar (23), atmosférický tlak kPa (33). */
    val ambientC: Int? = null,
    val mafGs: Double? = null,
    val railBar: Int? = null,
    val baroKpa: Int? = null,
    /** 3.0.4: stav tachometru z OBD (PID A6, km) – jen u aut, jejichž řídicí jednotka ho posílá. */
    val odoKm: Int? = null,
    val updatedAt: Long = 0L
)

/**
 * Klient adaptéru ELM327. Posílá standardní dotazy OBD-II (režim 01), proto vidí jen
 * to, co motor vystavuje běžně: otáčky, rychlost, teplotu chladicí kapaliny a sání,
 * tlak v sání, zatížení a škrticí klapku. Hodnoty z FAP, tlaku paliva a podobně jsou u PSA
 * v rozšířeném režimu a tímto adaptérem se nečtou.
 */
object Obd {
    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val KEY = "obd_v1"

    private val _config = MutableStateFlow(ObdConfig())
    val config: StateFlow<ObdConfig> = _config
    private val _live = MutableStateFlow(ObdLive())
    val live: StateFlow<ObdLive> = _live
    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log

    private val scope = CoroutineScope(Dispatchers.IO)
    private var job: Job? = null
    private var loaded = false
    /** Spojení má běžet (připojeno ručně nebo automaticky); po výpadku se zkusí znovu. */
    @Volatile private var wanted = false
    private var appContext: Context? = null
    private var retries = 0
    private var reconnect: Job? = null
    /** Kolik kol po sobě adaptér nic neodpověděl ani na vlastní dotaz napětí. */
    private const val SILENT_ROUNDS = 3
    /** 6.0.12: jak dlouho platí poslední hodnota, když na další dotaz auto neodpoví; pak se ukáže pomlčka. */
    private const val KEEP_MS = 10_000L
    /** Totéž u hodnot, na které se ptá jen každé páté kolo. */
    private const val SLOW_KEEP_MS = 60_000L
    /** Teploty, tlak v railu a okolní vzduch se čtou jednou za tolik kol. */
    private const val SLOW_ROUNDS = 5
    private val RETRY_S = intArrayOf(10, 30, 60)

    fun init() {
        if (loaded) return
        loaded = true
        val raw = try { Prefs.shared().getString(KEY, null) } catch (e: Exception) { null } ?: return
        try {
            val o = JSONObject(raw)
            val d = ObdConfig()
            _config.value = ObdConfig(
                mode = o.optString("mode", d.mode),
                btAddress = o.optString("btAddress", d.btAddress),
                btName = o.optString("btName", d.btName),
                host = o.optString("host", d.host),
                port = o.optInt("port", d.port),
                autoConnect = o.optBoolean("autoConnect", d.autoConnect),
                intervalMs = o.optInt("intervalMs", d.intervalMs)
            )
        } catch (e: Exception) {
            // Poškozené nastavení: výchozí hodnoty.
        }
    }

    fun update(change: (ObdConfig) -> ObdConfig) {
        val c = change(_config.value)
        _config.value = c
        val o = JSONObject().put("mode", c.mode).put("btAddress", c.btAddress).put("btName", c.btName)
            .put("host", c.host).put("port", c.port).put("autoConnect", c.autoConnect).put("intervalMs", c.intervalMs)
        try { Prefs.shared().edit().putString(KEY, o.toString()).apply() } catch (e: Exception) { }
    }

    private fun log(line: String) {
        _log.value = (_log.value + line).takeLast(14)
    }

    /** Spárovaná zařízení Bluetooth. Bez oprávnění nebo bez Bluetooth vrací prázdný seznam. */
    @SuppressLint("MissingPermission")
    fun pairedDevices(context: Context): List<BtDevice> = try {
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        adapter?.bondedDevices?.map { d ->
            val major = try { d.bluetoothClass?.majorDeviceClass } catch (e: Exception) { null }
            val kind = when (major) {
                BluetoothClass.Device.Major.PHONE -> "telefon"
                BluetoothClass.Device.Major.COMPUTER -> "počítač"
                BluetoothClass.Device.Major.AUDIO_VIDEO -> "sluchátka / audio"
                BluetoothClass.Device.Major.WEARABLE -> "hodinky"
                else -> null
            }
            BtDevice(d.name ?: d.address, d.address, kind)
        }?.sortedWith(compareBy({ it.notAdapter != null }, { it.name })) ?: emptyList()
    } catch (e: SecurityException) {
        emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * Otevře sériový kanál (SPP) k adaptéru. Levné klony ELM327 často nemají správný záznam služby,
     * proto se zkouší postupně: zabezpečené spojení, nezabezpečené a nakonec přímo kanál 1.
     */
    @SuppressLint("MissingPermission")
    private fun openRfcomm(device: BluetoothDevice): BluetoothSocket {
        var last: Exception? = null
        val attempts = listOf<Pair<String, () -> BluetoothSocket>>(
            "SPP" to { device.createRfcommSocketToServiceRecord(SPP) },
            "SPP bez zabezpečení" to { device.createInsecureRfcommSocketToServiceRecord(SPP) },
            "kanál 1" to {
                device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    .invoke(device, 1) as BluetoothSocket
            }
        )
        for ((label, make) in attempts) {
            var s: BluetoothSocket? = null
            try {
                s = make()
                s.connect()
                log("Spojeno ($label)")
                return s
            } catch (e: SecurityException) {
                try { s?.close() } catch (x: Exception) { }
                throw e
            } catch (e: Exception) {
                try { s?.close() } catch (x: Exception) { }
                log("$label: ${e.message ?: e.javaClass.simpleName}")
                last = e
            }
        }
        throw last ?: java.io.IOException("spojení selhalo")
    }

    /** Srozumitelný český text pro typické chyby Bluetooth. */
    private fun explain(e: Exception, cfg: ObdConfig): String {
        val m = (e.message ?: "").lowercase()
        return when {
            cfg.mode == "wifi" -> "Adaptér Wi-Fi neodpovídá na ${cfg.host}:${cfg.port}. Je rádio připojené k Wi-Fi síti adaptéru?"
            m.contains("read failed") || m.contains("socket might closed") || m.contains("timeout") ->
                "Zařízení „${cfg.btName.ifBlank { cfg.btAddress }}“ spojení odmítlo. Nejde o OBD adaptér ELM327, nebo není zapojený v zásuvce OBD a zapalování je vypnuté."
            m.contains("refused") || m.contains("discovery") -> "Adaptér je mimo dosah nebo právě spojený s jiným zařízením (telefonem)."
            else -> "Spojení selhalo: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun bluetoothAvailable(context: Context): Boolean =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter != null

    fun autoStart(context: Context) {
        if (_config.value.autoConnect && job?.isActive != true) connect(context)
    }

    fun disconnect() {
        wanted = false
        reconnect?.cancel()
        reconnect = null
        retries = 0
        // Úloha zůstává v [job], aby nové připojení počkalo, až se staré spojení opravdu zavře.
        job?.cancel()
        Engine.onObdDisconnected()
        _live.value = ObdLive(status = "Odpojeno")
    }

    @SuppressLint("MissingPermission")
    fun connect(context: Context) {
        val old = job
        if (old?.isActive == true) return
        wanted = true
        appContext = context.applicationContext
        reconnect?.cancel()
        reconnect = null
        val cfg = _config.value
        _log.value = emptyList()
        _live.value = ObdLive(busy = true, status = "Připojuji…")
        job = scope.launch {
            // Předchozí spojení se musí nejdřív úplně zavřít (adaptér unese jen jedno).
            old?.join()
            var socket: BluetoothSocket? = null
            var tcp: Socket? = null
            var retry = true
            try {
                val input: InputStream
                val output: OutputStream
                if (cfg.mode == "wifi") {
                    log("Wi-Fi ${cfg.host}:${cfg.port}")
                    tcp = Socket().also { it.connect(InetSocketAddress(cfg.host, cfg.port), 5000); it.soTimeout = 4000 }
                    input = tcp.getInputStream(); output = tcp.getOutputStream()
                } else {
                    if (cfg.btAddress.isBlank()) { retry = false; fail("Vyber adaptér v seznamu spárovaných zařízení."); return@launch }
                    val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
                    if (adapter == null || !adapter.isEnabled) { fail("Bluetooth je vypnutý."); return@launch }
                    log("Bluetooth ${cfg.btName.ifBlank { cfg.btAddress }}")
                    adapter.cancelDiscovery()
                    socket = openRfcomm(adapter.getRemoteDevice(cfg.btAddress))
                    input = socket.inputStream; output = socket.outputStream
                }
                val port = Port(input, output) { ensureActive() }
                val ver = port.ask("ATZ", 3500)
                log("ATZ → ${clean(ver)}")
                val adapterName = clean(ver).substringAfter("ELM", "").let { if (it.isNotEmpty()) "ELM$it" else clean(ver) }
                for (c in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")) log("$c → ${clean(port.ask(c, 1500))}")
                _live.value = ObdLive(connected = true, status = "Připojeno · hledám řídicí jednotku…", adapter = adapterName)
                var linked = false
                var known: Set<Int>? = null
                var silent = 0
                var round = 0
                val held = Held()
                odoSupported = null
                while (isActive) {
                    // Vyhledání řídicí jednotky, dokud neodpoví (třeba se zapalování zapne až později).
                    if (!linked) {
                        linked = findEcu(port)
                        if (linked) known = supported(port)
                    }
                    // Na hodnotu, kterou řídicí jednotka sama označila za neznámou, se neptá – jen by zdržovala.
                    fun ask(cmd: String, bytes: Int): IntArray? =
                        if (known?.contains(cmd.substring(2).toInt(16)) == false) null else pid(port, cmd, bytes)
                    var l = _live.value
                    var answered = false
                    if (linked) {
                        val rpmNow = pid(port, "010C", 2)?.let { (it[0] * 256 + it[1]) / 4 }
                        // Start a stop motoru pro Knihu jízd.
                        Engine.onObdRpm(rpmNow)
                        val speedNow = pid(port, "010D", 1)?.get(0)
                        // Otáčky a rychlost v každém kole, teploty se mění pomalu a stačí jednou za pět kol.
                        val slow = round % SLOW_ROUNDS == 0 || (rpmNow == null && speedNow == null)
                        val coolantNow = if (slow) pid(port, "0105", 1)?.let { it[0] - 40 } else null
                        answered = rpmNow != null || speedNow != null || coolantNow != null
                        l = l.copy(
                            rpm = held.keep("010C", rpmNow, l.rpm),
                            speedKmh = held.keep("010D", speedNow, l.speedKmh),
                            coolantC = held.keep("0105", coolantNow, l.coolantC, SLOW_KEEP_MS)
                        )
                        // Když auto mlčí, na zbytek se neptá: každý dotaz by čekal až 2,5 s.
                        if (answered) l = l.copy(
                            intakeC = held.keep("010F", if (slow) ask("010F", 1)?.let { it[0] - 40 } else null, l.intakeC, SLOW_KEEP_MS),
                            mapKpa = held.keep("010B", ask("010B", 1)?.get(0), l.mapKpa),
                            loadPct = held.keep("0104", ask("0104", 1)?.let { it[0] * 100 / 255 }, l.loadPct),
                            throttlePct = held.keep("0111", ask("0111", 1)?.let { it[0] * 100 / 255 }, l.throttlePct),
                            mafGs = held.keep("0110", ask("0110", 2)?.let { (it[0] * 256 + it[1]) / 100.0 }, l.mafGs),
                            updatedAt = System.currentTimeMillis()
                        )
                    } else {
                        Engine.onObdRpm(null)
                    }
                    // Napětí měří sám adaptér (bez řídicí jednotky): když neodpoví ani na to,
                    // spojení je mrtvé, i když Bluetooth tvrdí opak.
                    val rv = port.ask("ATRV", 1500)
                    if (clean(rv).isEmpty()) silent++ else { silent = 0; retries = 0 }
                    if (silent >= SILENT_ROUNDS) throw java.io.IOException("adaptér neodpovídá")
                    l = l.copy(volts = held.keep("ATRV", parseVolts(rv), l.volts))
                    // Pomalé hodnoty jen každé páté kolo (adaptér ELM327 je pomalý).
                    if (answered && round % SLOW_ROUNDS == 0) {
                        l = l.copy(
                            ambientC = held.keep("0146", ask("0146", 1)?.let { it[0] - 40 }, l.ambientC, SLOW_KEEP_MS),
                            railBar = held.keep("0123", ask("0123", 2)?.let { (it[0] * 256 + it[1]) * 10 / 100 }, l.railBar, SLOW_KEEP_MS),
                            baroKpa = held.keep("0133", ask("0133", 1)?.get(0), l.baroKpa, SLOW_KEEP_MS)
                        )
                    }
                    // 3.0.4: tachometr z OBD (PID A6). Starší řídicí jednotky ho neznají – po první
                    // odpovědi „NO DATA“ se už v tomto spojení nezkouší, aby nebrzdil ostatní hodnoty.
                    if (answered && odoSupported != false && round % 30 == 0) {
                        val b = pid(port, "01A6", 4)
                        if (b == null) { if (odoSupported == null) odoSupported = false }
                        else {
                            odoSupported = true
                            val km = ((b[0].toLong() shl 24) or (b[1].toLong() shl 16) or (b[2].toLong() shl 8) or b[3].toLong()) / 10
                            if (km in 1..2_000_000) { l = l.copy(odoKm = km.toInt()); odoAt = Clock.mono() }
                        }
                    }
                    if (answered) round++
                    // Auto neodpovědělo: starší hodnoty nesmí vypadat jako živé.
                    if (!linked) l = ObdLive(connected = true, adapter = l.adapter, volts = l.volts, odoKm = l.odoKm, updatedAt = l.updatedAt)
                    ensureActive()
                    _live.value = l.copy(status = if (answered) "Čtu data z auta" else "Adaptér odpovídá, ale auto ne. Zapni zapalování.")
                    if (answered) ObdHistory.add(_live.value)
                    linked = answered
                    // Diagnostika na požádání (widget Chybové kódy, Kontrola vozu, automaticky po nastartování).
                    val diag = diagRequest.getAndSet(null)
                    if (diag != null && !answered) Dtc.failed("Auto neodpovídá. Zapni zapalování.")
                    else when (diag) {
                        "read" -> readDiagnostics(port)
                        "clear" -> { val ok = clean(port.ask("04", 5000)).replace(" ", "").contains("44"); Dtc.cleared(ok); if (ok) readDiagnostics(port) }
                    }
                    delay(cfg.intervalMs.toLong())
                }
            } catch (e: SecurityException) {
                retry = false
                fail("Chybí oprávnění Bluetooth. Povol ho v nastavení aplikace.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Odpojeno ručně: nové připojení si řídí nová úloha, tahle už další pokus neplánuje.
                retry = false
                throw e
            } catch (e: Exception) {
                fail(explain(e, cfg))
            } finally {
                try { socket?.close() } catch (e: Exception) { }
                try { tcp?.close() } catch (e: Exception) { }
                Engine.onObdDisconnected()
                diagRequest.set(null)
                Dtc.failed("Spojení s OBD adaptérem se přerušilo")
                if (_live.value.connected) _live.value = ObdLive(status = "Spojení přerušeno")
                if (retry && wanted) scheduleReconnect()
            }
        }
    }

    /** Po výpadku spojení nový pokus za 10, 30 a pak každých 60 s, dokud ho Kuba sám neodpojí. */
    private fun scheduleReconnect() {
        val ctx = appContext ?: return
        val wait = RETRY_S[retries.coerceAtMost(RETRY_S.size - 1)]
        retries++
        _live.value = _live.value.copy(status = _live.value.status + " · nový pokus za $wait s")
        reconnect = scope.launch {
            delay(wait * 1000L)
            if (wanted && job?.isActive != true) connect(ctx)
        }
    }

    private fun fail(message: String) {
        log(message)
        _live.value = ObdLive(status = message)
    }

    @Volatile private var can = false
    /** null = ještě nezkoušeno, false = řídicí jednotka PID A6 (tachometr) nezná. */
    @Volatile private var odoSupported: Boolean? = null
    @Volatile private var odoAt = 0L

    /** Stav tachometru z OBD, pokud přišel v posledních 5 minutách. */
    fun freshOdoKm(): Int? = _live.value.odoKm?.takeIf { Clock.mono() - odoAt <= 300_000L }

    /** Zná řídicí jednotka tachometr (PID A6)? null = zatím nezjištěno. */
    fun odoSupported(): Boolean? = odoSupported
    private val diagRequest = java.util.concurrent.atomic.AtomicReference<String?>(null)

    /** Požádá o načtení ("read") nebo vymazání ("clear") chybových kódů; provede se v dalším kole čtení. */
    fun requestDiag(what: String): Boolean {
        if (!_live.value.connected) return false
        diagRequest.set(what)
        Dtc.busy(what)
        return true
    }

    /**
     * Dotaz 0100 spustí v adaptéru vyhledání protokolu. Trvá i několik sekund a každý další příkaz ho přeruší,
     * proto se na něj čeká déle.
     */
    private fun findEcu(port: Port): Boolean {
        val answer = clean(port.ask("0100", 10_000))
        val ok = answer.replace(" ", "").uppercase().contains("4100")
        log("0100 → $answer")
        if (ok) readProtocol(port)
        return ok
    }

    /**
     * Které hodnoty řídicí jednotka umí (dotazy 0100, 0120 a 0140 vracejí po 32 bitech).
     * Null = nezjištěno, pak se zkouší všechno jako dřív.
     */
    private fun supported(port: Port): Set<Int>? {
        val out = HashSet<Int>()
        for (base in intArrayOf(0x00, 0x20, 0x40)) {
            // Další stovku jednotka zná, jen když ji sama ohlásila posledním bitem předchozí.
            if (base > 0 && base !in out) break
            val found = supportedPids(port.ask(String.format("01%02X", base), 2500), base)
            if (found == null) { if (base == 0) return null else break }
            out.addAll(found)
        }
        log("Umí hodnot: ${out.size}")
        return out
    }

    /** Rozluští odpověď „41 00 BE 3E B8 11“; odpoví-li víc jednotek, platí všechno, co umí aspoň jedna. */
    internal fun supportedPids(raw: String, base: Int): Set<Int>? {
        val head = String.format("41%02X", base)
        val out = HashSet<Int>()
        var any = false
        for (line in raw.uppercase().split('\r', '\n', '>')) {
            val s = line.filter { !it.isWhitespace() }
            val i = s.indexOf(head)
            if (i < 0 || s.length < i + 12) continue
            val bits = s.substring(i + 4, i + 12).toLongOrNull(16) ?: continue
            any = true
            for (b in 0 until 32) if (bits shr (31 - b) and 1L == 1L) out.add(base + b + 1)
        }
        return if (any) out else null
    }

    /** Protokol: u CAN (ISO 15765, čísla 6–9) má odpověď režimu 03 navíc bajt s počtem kódů. */
    private fun readProtocol(port: Port) {
        clean(port.ask("ATDPN", 1500)).trimStart('A').firstOrNull()?.let { can = it in '6'..'9' }
    }

    /** Poslední hodnoty s časem odpovědi: bez nové odpovědi platí jen omezenou dobu. */
    private class Held {
        private val at = HashMap<String, Long>()
        fun <T : Any> keep(key: String, new: T?, old: T?, ms: Long = KEEP_MS): T? {
            val now = Clock.mono()
            if (new != null) { at[key] = now; return new }
            return old?.takeIf { now - (at[key] ?: 0L) <= ms }
        }
    }

    /** Režim 03 (uložené kódy) a režim 01 PID 01 (kontrolka a monitory emisí). */
    private fun readDiagnostics(port: Port) {
        readProtocol(port)
        val raw = port.ask("03", 6000)
        val mon = pid(port, "0101", 4)
        val codes = Dtc.codes(raw, can, mon)
        log("03 → ${clean(raw)}")
        Dtc.result(codes, mon)
    }

    private fun clean(s: String) = s.replace("\r", " ").replace("\n", " ").replace(">", "").trim().replace(Regex("\\s+"), " ")

    private fun parseVolts(s: String): Double? =
        Regex("([0-9]+(\\.[0-9])?)\\s*V").find(clean(s))?.groupValues?.get(1)?.toDoubleOrNull()

    /** Odpověď režimu 01: „41 0C 1A F8“ → datové bajty za hlavičkou. */
    private fun pid(port: Port, cmd: String, bytes: Int): IntArray? {
        val raw = clean(port.ask(cmd, 2500)).replace(" ", "").uppercase()
        val head = "41" + cmd.substring(2)
        val i = raw.indexOf(head)
        if (i < 0) return null
        val data = raw.substring(i + head.length)
        if (data.length < bytes * 2) return null
        return IntArray(bytes) { data.substring(it * 2, it * 2 + 2).toIntOrNull(16) ?: return null }
    }

    /** Textový dialog s ELM327: příkaz zakončený CR, odpověď končí znakem „>“. [check] přeruší čekání po odpojení. */
    private class Port(val input: InputStream, val output: OutputStream, val check: () -> Unit) {
        fun ask(cmd: String, timeoutMs: Int): String {
            while (input.available() > 0) input.read()
            output.write((cmd + "\r").toByteArray())
            output.flush()
            val sb = StringBuilder()
            val end = Clock.mono() + timeoutMs
            while (Clock.mono() < end) {
                if (input.available() > 0) {
                    val c = input.read()
                    if (c < 0) break
                    if (c.toChar() == '>') break
                    sb.append(c.toChar())
                } else {
                    check()
                    Thread.sleep(15)
                }
            }
            return sb.toString()
        }
    }
}
