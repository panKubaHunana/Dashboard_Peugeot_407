package cz.kuba.dash407.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Bezpečné ukládání datových souborů (kniha jízd, tankování, servisní knížka).
 *
 * Rádio může ztratit napájení uprostřed zápisu (vytažení klíčku). Proto se nejdřív zapíše
 * dočasný soubor, počká se, až je opravdu v paměti rádia (fsync), a teprve pak se přejmenuje
 * na skutečný – původní soubor tak zůstane celý, i když zápis nedoběhne. Poškozený soubor se
 * nikdy nepřepíše prázdným seznamem, jen se odloží stranou jako „….poskozeny“.
 */
object SafeFile {
    /** Během obnovy ze zálohy se nic nezapisuje (jinak by zápis na pozadí vrátil stará data). */
    @Volatile var frozen = false

    /** Zápisy jdou po jednom v pořadí, v jakém o ně kdo požádal, a nezdržují obrazovku. */
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "dash407-zapis").apply { isDaemon = true } }

    private fun tmpOf(file: File) = File(file.parentFile, file.name + ".tmp")
    private fun badOf(file: File) = File(file.parentFile, file.name + ".poskozeny")

    /** Zapíše text celý, nebo vůbec. */
    fun write(file: File, text: String) = write(file, text.toByteArray())

    @Synchronized
    fun write(file: File, bytes: ByteArray) {
        if (frozen) return
        val tmp = tmpOf(file)
        writeSynced(tmp, bytes)
        if (!tmp.renameTo(file)) {
            // Některá úložiště neumí přejmenovat přes existující soubor.
            file.delete()
            if (!tmp.renameTo(file)) {
                writeSynced(file, bytes)
                tmp.delete()
            }
        }
    }

    /** Zapíše soubor a počká, až je opravdu uložený (ne jen v mezipaměti systému). */
    fun writeSynced(file: File, bytes: ByteArray) {
        FileOutputStream(file).use {
            it.write(bytes)
            it.fd.sync()
        }
    }

    /**
     * Zápis na pozadí. [text] se vyhodnotí až při zápisu, takže se vždy uloží nejnovější stav,
     * i když se mezitím změnil.
     */
    fun writeLater(file: File, text: () -> String) {
        writer.execute {
            try {
                write(file, text())
            } catch (e: Exception) {
                Diag.log("Uložení ${file.name}", e)
            }
        }
    }

    /** Počká, až se doplní všechny zápisy na pozadí (před zálohou, před ukončením). */
    fun flush() {
        try { writer.submit { }.get(5, TimeUnit.SECONDS) } catch (e: Exception) { Diag.log("Dokončení zápisu", e) }
    }

    /**
     * Načte datový soubor. Nečitelný soubor odloží stranou jako „<název>.poskozeny“, aby ho další
     * zápis nepřepsal, a zkusí dočasný soubor z přerušeného zápisu. Null = není z čeho číst.
     */
    fun <T> load(file: File, parse: (String) -> T): T? {
        if (file.exists()) {
            try {
                return parse(file.readText())
            } catch (e: Exception) {
                Diag.log("Poškozený soubor ${file.name}", e)
                val bad = badOf(file)
                bad.delete()
                file.renameTo(bad)
            }
        }
        val tmp = tmpOf(file)
        if (!tmp.exists()) return null
        return try { parse(tmp.readText()) } catch (e: Exception) { null }
    }

    /**
     * Záznamy ze seznamu. Jeden vadný záznam nesmí zahodit celou knihu: přeskočí se a původní
     * soubor se pro jistotu uloží i jako „<název>.poskozeny“.
     */
    fun <T> records(file: File, array: JSONArray, read: (JSONObject) -> T): List<T> {
        val out = ArrayList<T>()
        var skipped = 0
        for (i in 0 until array.length()) {
            try { out.add(read(array.getJSONObject(i))) } catch (e: Exception) { skipped++ }
        }
        if (skipped > 0) {
            Diag.log("Soubor ${file.name}: přeskočeno vadných záznamů: $skipped")
            try { if (file.exists()) file.copyTo(badOf(file), overwrite = true) } catch (e: Exception) { }
        }
        return out
    }
}
