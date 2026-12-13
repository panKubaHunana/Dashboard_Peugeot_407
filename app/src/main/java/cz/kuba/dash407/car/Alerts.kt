package cz.kuba.dash407.car

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import cz.kuba.dash407.data.GitHubExport
import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.data.Opts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * 4.0: zvukové výstrahy a upozornění (Nastavení › Chování aplikace a Diagnostika).
 * Pípne jednou při změně stavu: otevřené dveře za jízdy, přehřátý motor, nízké napětí, nový chybový kód.
 */
object Alerts {
    private var app: Context? = null
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false
    private var doorAlarm = false
    private var hotAlarm = false
    private var lowAlarm = false

    fun init(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        scope.launch {
            combine(CarRepo.state, Obd.live, Gps.speedKmh, Engine.state) { car, obd, speed, eng -> Quad(car, obd, speed, eng.running) }
                .collect { (car, obd, speed, running) ->
                    val doors = car.doors?.anyOpen == true && (speed ?: obd.speedKmh ?: 0) >= 10
                    if (doors && !doorAlarm) beep("Za jízdy jsou otevřené dveře")
                    doorAlarm = doors
                    val hot = (obd.coolantC ?: 0) >= 108
                    if (hot && !hotAlarm) beep("Vysoká teplota motoru: ${obd.coolantC} °C")
                    hotAlarm = hot
                    val v = car.volts ?: obd.volts
                    val low = running && v != null && v < 12.2
                    if (low && !lowAlarm) beep("Nízké napětí: %.1f V – alternátor nedobíjí".format(v))
                    lowAlarm = low
                }
        }
    }

    private data class Quad(val car: CarState, val obd: ObdLive, val speed: Int?, val running: Boolean)

    /** Motor nastartoval: za 10 s diagnostika, za minutu export knihy jízd. */
    fun onEngine(running: Boolean) {
        if (!running) return
        main.postDelayed({ if (Opts.diagAuto.value) Obd.requestDiag("read") }, 10_000)
        main.postDelayed({ app?.let { GitHubExport.afterStart(it) } }, 60_000)
        main.postDelayed({ checkService() }, 20_000)
    }

    /** Hlídání servisu a STK: upozorní po nastartování, když termín vyprší do 30 dní (nebo do 1 000 km). */
    private fun checkService() {
        if (!Opts.serviceWatch.value) return
        val msgs = mutableListOf<String>()
        val today = java.time.LocalDate.now()
        fun date(label: String, iso: String) {
            val d = try { if (iso.isBlank()) null else java.time.LocalDate.parse(iso) } catch (e: Exception) { null } ?: return
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, d)
            if (days < 0) msgs += "$label: termín uplynul" else if (days <= 30) msgs += "$label za $days dní"
        }
        date("STK", Opts.stkDate.value)
        date("Servis", Opts.serviceDate.value)
        val due = cz.kuba.dash407.data.ServiceBook.mostUrgent(cz.kuba.dash407.data.ServiceBook.currentKm(cz.kuba.dash407.data.FuelLog.entries.value))
        if (due != null && due.level == cz.kuba.dash407.data.Level.OVERDUE) msgs += "${due.kind.label}: po termínu"
        else if (due != null && due.level == cz.kuba.dash407.data.Level.SOON) msgs += "${due.kind.label}: blíží se termín"
        if (msgs.isNotEmpty()) notify(msgs.joinToString(" · "))
    }

    fun onCodes(old: List<String>?, now: List<String>) {
        val added = now - (old ?: emptyList()).toSet()
        if (old == null && now.isEmpty()) return
        if (added.isEmpty()) return
        main.post {
            if (Opts.diagNotify.value) app?.let { Toast.makeText(it, "Nový chybový kód: ${added.joinToString()} – ${Dtc.text(added.first())}", Toast.LENGTH_LONG).show() }
            if (Opts.soundAlerts.value) tone()
        }
    }

    /** Upozornění bez zvuku (spotřeba, servis). */
    fun notify(text: String) {
        main.post { app?.let { Toast.makeText(it, text, Toast.LENGTH_LONG).show() } }
    }

    /** Výstraha: hlášení na obrazovce vždy, pípnutí jen se zapnutými zvukovými výstrahami. */
    private fun beep(text: String) {
        main.post {
            if (Opts.soundAlerts.value) tone()
            app?.let { Toast.makeText(it, text, Toast.LENGTH_LONG).show() }
        }
    }

    private fun tone() {
        try {
            val t = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            t.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
            main.postDelayed({ t.release() }, 600)
        } catch (e: Exception) { }
    }
}
