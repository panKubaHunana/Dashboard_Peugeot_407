package cz.kuba.dash407.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.MediaStore
import cz.kuba.dash407.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Záloha a obnova všech dat Dash 407 v jednom souboru .zip:
 * kniha jízd a trasy, tankování, servisní knížka, rozložení ploch, vzhled a všechna nastavení
 * (včetně OBD, rychlé volby a vlastních API klíčů).
 *
 * Kam se ukládá:
 * - **Stažené soubory/Dash407** v rádiu (ručně i automaticky jednou denně, drží se 5 posledních),
 * - **libovolné místo** přes výběr souboru Androidu – i **Google Disk**, když je v rádiu jeho aplikace;
 *   takový soubor se pak dá jednou denně automaticky přepisovat aktuální zálohou.
 */
object Backup {
    private const val MANIFEST = "dash407-zaloha.json"
    private const val FILES = "soubory/"
    private const val FORMAT = 1
    private const val KEEP_LOCAL = 5
    private const val DAY_MS = 24 * 3_600_000L
    private const val KEY_LAST_AUTO = "backup_last_auto"
    private const val KEY_AUTO = "backup_auto"
    private const val KEY_TARGET = "backup_drive_uri"
    private const val KEY_TARGET_NAME = "backup_drive_name"
    private const val KEY_LAST_RESULT = "backup_last_result"
    const val MIME = "application/zip"

    /** Klíče nastavení, které se nezálohují (patří jen k této instalaci). */
    private val SKIP_PREFS = setOf(KEY_LAST_AUTO, KEY_TARGET, KEY_TARGET_NAME, KEY_LAST_RESULT, "update_pending_notes")
    /** Soubory, které se nezálohují. */
    private fun skip(f: File) = f.name == "net_fronta.json" || f.name.endsWith(".tmp")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow<String?>(null)
    /** Poslední výsledek (pro Nastavení). */
    val status: StateFlow<String?> = _status

    private val autoRunning = java.util.concurrent.atomic.AtomicBoolean(false)

    private val _auto = MutableStateFlow(true)
    val auto: StateFlow<Boolean> = _auto
    private val _target = MutableStateFlow<String?>(null)
    /** Název souboru pro automatickou zálohu jinam (např. na Google Disk), nebo null. */
    val targetName: StateFlow<String?> = _target

    fun init() {
        val p = try { Prefs.shared() } catch (e: Exception) { return }
        _auto.value = p.getBoolean(KEY_AUTO, true)
        _target.value = if (p.getString(KEY_TARGET, null) != null) p.getString(KEY_TARGET_NAME, "vybraný soubor") else null
        _status.value = p.getString(KEY_LAST_RESULT, null)
    }

    fun setAuto(on: Boolean) {
        _auto.value = on
        Prefs.shared().edit().putBoolean(KEY_AUTO, on).apply()
    }

    fun fileName(): String = "Dash407-zaloha-" + SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.ROOT).format(Date()) + ".zip"

    // --- Vytvoření zálohy -------------------------------------------------------------------

    /** Celá záloha jako bajty .zip. */
    fun create(context: Context): ByteArray {
        val app = context.applicationContext
        Trip.save()
        SafeFile.flush()
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val prefs = JSONObject()
            for ((k, v) in Prefs.shared().all) {
                if (k in SKIP_PREFS || v == null) continue
                val o = JSONObject()
                when (v) {
                    is Boolean -> o.put("t", "b").put("v", v)
                    is Int -> o.put("t", "i").put("v", v)
                    is Long -> o.put("t", "l").put("v", v)
                    is Float -> o.put("t", "f").put("v", v.toDouble())
                    is String -> o.put("t", "s").put("v", v)
                    is Set<*> -> o.put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                    else -> continue
                }
                prefs.put(k, o)
            }
            val root = app.filesDir
            val files = root.walkTopDown().filter { it.isFile && !skip(it) }.toList()
            val manifest = JSONObject()
                .put("format", FORMAT)
                .put("app", "Dash 407")
                .put("version", BuildConfig.VERSION_NAME)
                .put("created", System.currentTimeMillis())
                .put("drives", DriveLog.entries.value.size)
                .put("refuels", FuelLog.entries.value.size)
                .put("files", files.size)
                .put("prefs", prefs)
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest.toString(1).toByteArray())
            zip.closeEntry()
            for (f in files) {
                val rel = f.relativeTo(root).invariantSeparatorsPath
                zip.putNextEntry(ZipEntry(FILES + rel))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun summary(bytes: ByteArray): String =
        "${DriveLog.entries.value.size} jízd, ${FuelLog.entries.value.size} tankování, ${bytes.size / 1024} kB"

    /** Uloží zálohu do Stažené soubory/Dash407. */
    fun saveToDownloads(context: Context, auto: Boolean = false): String = result {
        val bytes = create(context)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName())
            put(MediaStore.Downloads.MIME_TYPE, MIME)
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/Dash407")
        }
        val r = context.contentResolver
        val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("úložiště není dostupné")
        try {
            r.openOutputStream(uri)?.use { it.write(bytes) } ?: error("soubor nejde otevřít")
        } catch (e: Exception) {
            // Nedopsaný soubor by se tvářil jako záloha a vytlačil by starší dobrou.
            try { r.delete(uri, null, null) } catch (x: Exception) { }
            throw e
        }
        pruneLocal(context)
        (if (auto) "Automatická záloha" else "Záloha") + " uložena do Stažené soubory/Dash407 (${summary(bytes)})."
    }

    /** Uloží zálohu do souboru vybraného přes Android (třeba na Google Disk). */
    fun saveTo(context: Context, uri: Uri): String = result {
        val bytes = create(context)
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("soubor nejde otevřít")
        "Záloha uložena (${summary(bytes)})."
    }

    private const val FAILED = "Záloha se nepovedla: "

    private fun result(save: () -> String): String =
        done(try { save() } catch (e: Exception) { FAILED + (e.message ?: e.javaClass.simpleName) })

    /** Vybraný soubor (např. na Google Disku) se bude jednou denně přepisovat aktuální zálohou. */
    fun setTarget(context: Context, uri: Uri?) {
        val e = Prefs.shared().edit()
        if (uri == null) {
            e.remove(KEY_TARGET).remove(KEY_TARGET_NAME)
            _target.value = null
        } else {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (x: Exception) {
                // Některá úložiště trvalé oprávnění nedávají – pak to platí jen do restartu.
            }
            val name = displayName(context, uri) ?: "vybraný soubor"
            e.putString(KEY_TARGET, uri.toString()).putString(KEY_TARGET_NAME, name)
            _target.value = name
        }
        e.apply()
    }

    /** Jednou denně: záloha do Stažených souborů a (když je vybraný) do souboru na Google Disku. */
    fun autoIfDue(context: Context) {
        if (!_auto.value) return
        val p = Prefs.shared()
        // Čas v budoucnosti (rádio mělo po startu špatné hodiny) by zálohu zastavil napořád.
        if (System.currentTimeMillis() - p.getLong(KEY_LAST_AUTO, 0L) in 0 until DAY_MS) return
        // Prázdná nová instalace se nezálohuje – nepřepsala by dobrou zálohu prázdnou.
        if (DriveLog.entries.value.isEmpty() && FuelLog.entries.value.isEmpty()) return
        if (!autoRunning.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            try {
                // Den se počítá až od povedené zálohy; po chybě se to zkusí při dalším návratu do aplikace.
                if (saveToDownloads(app, auto = true).startsWith(FAILED)) return@launch
                p.edit().putLong(KEY_LAST_AUTO, System.currentTimeMillis()).apply()
                val target = p.getString(KEY_TARGET, null) ?: return@launch
                if (!NetQueue.online.value) return@launch
                if (!saveTo(app, Uri.parse(target)).startsWith(FAILED)) done("Automatická záloha uložena i do „${_target.value}“.")
            } finally {
                autoRunning.set(false)
            }
        }
    }

    private fun pruneLocal(context: Context) {
        try {
            val r = context.contentResolver
            val ids = ArrayList<Long>()
            r.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME),
                "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?", arrayOf("Dash407-zaloha-%"),
                "${MediaStore.Downloads.DATE_ADDED} DESC"
            )?.use { c -> while (c.moveToNext()) ids.add(c.getLong(0)) }
            for (id in ids.drop(KEEP_LOCAL)) {
                r.delete(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id), null, null)
            }
        } catch (e: Exception) { }
    }

    // --- Obnova -----------------------------------------------------------------------------

    /** Co záloha obsahuje (pro potvrzovací okno), nebo null, když to není záloha Dash 407. */
    data class Info(val version: String, val created: Long, val drives: Int, val refuels: Int, val files: Int)

    fun inspect(context: Context, uri: Uri): Info? = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                var e = zip.nextEntry
                var info: Info? = null
                while (e != null && info == null) {
                    if (e.name == MANIFEST) {
                        val o = JSONObject(String(zip.readBytes()))
                        info = Info(o.optString("version"), o.optLong("created"), o.optInt("drives"), o.optInt("refuels"), o.optInt("files"))
                    }
                    e = zip.nextEntry
                }
                info
            }
        }
    } catch (e: Exception) {
        null
    }

    // Obnova probíhá ve dvou krocích, aby ji nepokazilo vypnutí rádia uprostřed:
    // 1. celá záloha se připraví stranou do složky „obnova“ (současná data zůstávají beze změny),
    // 2. teprve po značce „hotovo“ se připravené soubory přesunou na místo. Když se rádio vypne
    //    při kroku 1, zůstanou stará data; při kroku 2 se přesun dokončí při dalším startu.
    private const val STAGE_READY = "hotovo"
    private const val STAGE_PREFS = "nastaveni.json"
    private const val STAGE_LIST = "seznam.json"
    private const val STAGE_FILES = "soubory"

    private fun stageDir(app: Context) = File(app.dataDir, "obnova")

    /** Obnoví data ze zálohy a restartuje aplikaci, aby všechno načetla znovu. Volat mimo hlavní vlákno. */
    fun restore(context: Context, uri: Uri): String {
        val app = context.applicationContext
        val m = try {
            val input = app.contentResolver.openInputStream(uri) ?: return "Soubor nejde otevřít."
            input.use { stage(it, stageDir(app)) }
        } catch (e: Exception) {
            stageDir(app).deleteRecursively()
            return "Obnova se nepovedla, současná data zůstala beze změny: ${e.message ?: e.javaClass.simpleName}"
        }

        // Před přepsáním si aktuální stav uložíme stranou (Stažené soubory/Dash407).
        saveToDownloads(app)

        // Od teď nic nezapisovat (kniha jízd, jízda, trasa, tankování): zápis na pozadí by jinak
        // mohl obnovená data přepsat starými, než se aplikace restartuje.
        SafeFile.flush()
        SafeFile.frozen = true
        Gps.stop("service")
        Gps.stop()
        try {
            File(stageDir(app), STAGE_READY).let { SafeFile.writeSynced(it, STAGE_READY.toByteArray()) }
            applyStage(stageDir(app), app.filesDir, Prefs.shared())
            done("Obnoveno ze zálohy z ${SimpleDateFormat("d. M. yyyy HH:mm", Locale.ROOT).format(Date(m.optLong("created")))}.")
        } catch (e: Exception) {
            // Připravená data zůstala stranou, přesun se dokončí po restartu.
            Diag.log("Obnova ze zálohy", e)
        }
        restart(app)
        return "Obnoveno. Dash 407 se restartuje."
    }

    /** Start aplikace, dřív než se cokoli načte: dokončí obnovu, kterou přerušilo vypnutí rádia. */
    fun finishRestore(context: Context) {
        val stage = stageDir(context)
        if (!stage.exists()) return
        try {
            if (File(stage, STAGE_READY).exists()) {
                applyStage(stage, context.filesDir, context.getSharedPreferences(Prefs.STORE, Context.MODE_PRIVATE))
            } else {
                stage.deleteRecursively()
            }
        } catch (e: Exception) {
            Diag.log("Dokončení obnovy", e)
        }
    }

    /** Přečte a zkontroluje celou zálohu a připraví ji do složky [stage]. Při chybě výjimka. */
    internal fun stage(input: InputStream, stage: File): JSONObject {
        stage.deleteRecursively()
        val dir = File(stage, STAGE_FILES)
        if (!dir.mkdirs()) error("není místo na přípravu dat")
        var manifest: JSONObject? = null
        var count = 0
        ZipInputStream(input).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                if (!e.isDirectory) {
                    if (e.name == MANIFEST) manifest = JSONObject(String(zip.readBytes()))
                    else if (e.name.startsWith(FILES)) {
                        val f = File(dir, e.name.removePrefix(FILES))
                        // Ochrana: žádné cesty mimo složku aplikace.
                        if (!f.canonicalPath.startsWith(dir.canonicalPath + File.separator)) error("neplatný název souboru v záloze")
                        f.parentFile?.mkdirs()
                        SafeFile.writeSynced(f, zip.readBytes())
                        count++
                    }
                }
                e = zip.nextEntry
            }
        }
        val m = manifest ?: error("tohle není záloha Dash 407")
        if (m.optInt("format") > FORMAT) error("záloha je z novější verze Dash 407, nejdřív aplikaci aktualizuj")
        if (count < m.optInt("files")) error("záloha je neúplná ($count z ${m.optInt("files")} souborů)")
        val prefs = m.optJSONObject("prefs") ?: JSONObject()
        readPrefs(prefs)
        SafeFile.writeSynced(File(stage, STAGE_PREFS), prefs.toString().toByteArray())
        return m
    }

    /** Nastavení ze zálohy. Vadná položka = výjimka dřív, než se cokoli přepíše. */
    private fun readPrefs(prefs: JSONObject): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        for (k in prefs.keys()) {
            val o = prefs.optJSONObject(k) ?: continue
            when (o.optString("t")) {
                "b" -> out[k] = o.getBoolean("v")
                "i" -> out[k] = o.getInt("v")
                "l" -> out[k] = o.getLong("v")
                "f" -> out[k] = o.getDouble("v").toFloat()
                "s" -> out[k] = o.getString("v")
                "set" -> o.getJSONArray("v").let { a -> out[k] = (0 until a.length()).map { a.getString(it) }.toSet() }
            }
        }
        return out
    }

    /** Přesune připravená data na místo. Smí se spustit znovu, když ho minule něco přerušilo. */
    internal fun applyStage(stage: File, root: File, store: SharedPreferences) {
        val dir = File(stage, STAGE_FILES)
        val moved = File(stage, STAGE_LIST)
        // Seznam obnovených souborů: podle něj se poznají staré soubory, i když se přesun přerušil.
        // Přesouvá se až po dopsání seznamu, takže nečitelný seznam = nic se ještě nepřesunulo a vyrobí se znovu.
        fun read(): Set<String> = JSONArray(moved.readText()).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
        val names = try { read() } catch (e: Exception) {
            val found = dir.walkTopDown().filter { it.isFile }.map { it.relativeTo(dir).invariantSeparatorsPath }.toList()
            SafeFile.writeSynced(moved, JSONArray(found).toString().toByteArray())
            read()
        }
        for (name in names) {
            val from = File(dir, name)
            if (!from.exists()) continue
            val to = File(root, name)
            if (to.isDirectory) to.deleteRecursively()
            to.parentFile?.mkdirs()
            if (!from.renameTo(to)) {
                from.copyTo(to, overwrite = true)
                from.delete()
            }
        }
        // Staré soubory, které v záloze nejsou, pryč (kromě záznamu pádů).
        root.walkBottomUp().filter { it.isFile }.forEach { f ->
            val name = f.relativeTo(root).invariantSeparatorsPath
            if (name !in names && !name.startsWith("pady/")) f.delete()
        }

        val keep = store.all.filterKeys { it in SKIP_PREFS }
        val edit = store.edit().clear()
        for ((k, v) in readPrefs(JSONObject(File(stage, STAGE_PREFS).readText())) + keep) when (v) {
            is Boolean -> edit.putBoolean(k, v)
            is Int -> edit.putInt(k, v)
            is Long -> edit.putLong(k, v)
            is Float -> edit.putFloat(k, v)
            is String -> edit.putString(k, v)
            is Set<*> -> edit.putStringSet(k, v.map { it.toString() }.toSet())
        }
        // Ať se po obnově hned nepřepíše automatickou zálohou.
        edit.putLong(KEY_LAST_AUTO, System.currentTimeMillis())
        if (!edit.commit()) error("nastavení se neuložilo")
        // Značka pryč jako první: smazání složky se pak smí kdykoli přerušit.
        File(stage, STAGE_READY).delete()
        stage.deleteRecursively()
    }

    private fun restart(context: Context) {
        try {
            val i = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (i != null) context.startActivity(Intent.makeRestartActivityTask(i.component))
        } catch (e: Exception) { }
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun displayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    }

    private fun done(text: String): String {
        val stamped = SimpleDateFormat("d. M. HH:mm", Locale.ROOT).format(Date()) + " · " + text
        _status.value = stamped
        try { Prefs.shared().edit().putString(KEY_LAST_RESULT, stamped).apply() } catch (e: Exception) { }
        return text
    }
}
