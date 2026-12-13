package cz.kuba.dash407.data

import android.content.Context
import android.util.Base64
import cz.kuba.dash407.car.Alerts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/**
 * 4.0: automatický export Knihy jízd po nastartování.
 * - do Stažené/Dash407 podle zvoleného intervalu (denně, týdně, měsíčně),
 * - do Kubova SOUKROMÉHO repozitáře na GitHubu (soubor kniha-jizd/Kniha_jizd.xlsx, historie = commity).
 * Token (fine-grained, jen Contents read/write pro jedno repo) je uložený jen v rádiu.
 */
object GitHubExport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val PATH = "kniha-jizd/Kniha_jizd.xlsx"
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status

    fun afterStart(context: Context) {
        scope.launch {
            val app = context.applicationContext
            try { periodic(app) } catch (e: Exception) { _status.value = "Export do Excelu: ${e.message}" }
            if (Opts.ghExport.value) {
                val r = upload()
                _status.value = r
                if (!r.startsWith("Nahráno")) Alerts.notify("Export na GitHub: $r")
            }
        }
    }

    /** Ruční odeslání z Nastavení. */
    fun now(context: Context, done: (String) -> Unit) {
        scope.launch {
            val r = upload()
            _status.value = r
            kotlinx.coroutines.withContext(Dispatchers.Main) { done(r) }
        }
    }

    /**
     * 4.7: hlášení problému z doku (píše ho třeba spolujezdec) – nový Issue v tom samém SOUKROMÉM repozitáři
     * s popiskem „hlášení“. Do veřejného repozitáře Dash 407 se nikdy neposílá.
     */
    fun report(text: String, done: (String) -> Unit) {
        scope.launch {
            val r = sendReport(text)
            kotlinx.coroutines.withContext(Dispatchers.Main) { done(r) }
        }
    }

    private fun sendReport(text: String): String {
        val repo = Opts.ghRepo.value.trim().removePrefix("https://github.com/").trim('/')
        val token = Opts.ghToken.value.trim()
        if (!repo.contains('/') || token.isEmpty()) return "Chybí repozitář nebo token (Nastavení › Kniha jízd)"
        return try {
            val info = call("GET", "https://api.github.com/repos/$repo", token, null)
            if (info.first == 401 || info.first == 403) return "Token neplatí nebo nemá přístup"
            if (info.first == 404) return "Repozitář nenalezen"
            if (info.first == 200 && !JSONObject(info.second).optBoolean("private", false)) return "Repozitář není soukromý – hlášení zrušeno"
            val title = "Hlášení: " + text.trim().lineSequence().first().take(70)
            val body = text.trim() + "\n\n---\nVerze Dash 407: ${cz.kuba.dash407.BuildConfig.VERSION_NAME}\nOdesláno z rádia: ${java.text.SimpleDateFormat("d. M. yyyy H:mm", java.util.Locale("cs")).format(java.util.Date())}"
            val r = call("POST", "https://api.github.com/repos/$repo/issues", token, JSONObject().put("title", title).put("body", body).put("labels", org.json.JSONArray().put("hlášení")).toString())
            if (r.first == 201) "Odesláno" else "GitHub odmítl hlášení (HTTP ${r.first}) – token potřebuje oprávnění Issues: Read and write"
        } catch (e: Exception) {
            "Bez internetu (${e.javaClass.simpleName})"
        }
    }

    private fun periodic(context: Context) {
        val every = Opts.exportEvery.value
        if (every == "off") return
        val today = LocalDate.now().toEpochDay().toInt()
        val days = when (every) { "day" -> 1; "week" -> 7; else -> 30 }
        if (today - Opts.lastExport.value < days) return
        val list = DriveLog.entries.value
        if (list.isEmpty()) return
        DriveLog.exportXlsx(context, list, FuelLog.entries.value, "Kniha_jizd_${LocalDate.now()}.xlsx")
        Opts.lastExport.set(today)
    }

    private fun upload(): String {
        val repo = Opts.ghRepo.value.trim().removePrefix("https://github.com/").trim('/')
        val token = Opts.ghToken.value.trim()
        if (!repo.contains('/') || token.isEmpty()) return "chybí repozitář nebo token"
        val list = DriveLog.entries.value
        if (list.isEmpty()) return "kniha jízd je prázdná"
        val out = ByteArrayOutputStream()
        DriveLog.writeXlsx(out, list.sortedBy { it.start }, FuelLog.entries.value.sortedBy { it.at })
        val url = "https://api.github.com/repos/$repo/contents/$PATH"
        return try {
            // Soukromé repo: veřejné repozitáře Dashe nesmí obsahovat polohy jízd.
            val info = call("GET", "https://api.github.com/repos/$repo", token, null)
            if (info.first == 200 && !JSONObject(info.second).optBoolean("private", false)) return "repozitář není soukromý – export zrušen"
            if (info.first == 401 || info.first == 403) return "token neplatí nebo nemá přístup"
            if (info.first == 404) return "repozitář nenalezen"
            val old = call("GET", url, token, null)
            val sha = if (old.first == 200) JSONObject(old.second).optString("sha", "") else ""
            val body = JSONObject()
                .put("message", "Kniha jízd ${LocalDate.now()}")
                .put("content", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
            if (sha.isNotEmpty()) body.put("sha", sha)
            val r = call("PUT", url, token, body.toString())
            if (r.first == 200 || r.first == 201) "Nahráno ${java.text.SimpleDateFormat("d. M. H:mm", java.util.Locale("cs")).format(java.util.Date())}"
            else "GitHub odmítl nahrání (HTTP ${r.first})"
        } catch (e: Exception) {
            "bez internetu (${e.javaClass.simpleName})"
        }
    }

    private fun call(method: String, url: String, token: String, body: String?): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "Dash407")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val text = try { (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "" } catch (e: Exception) { "" }
        c.disconnect()
        return code to text
    }
}
