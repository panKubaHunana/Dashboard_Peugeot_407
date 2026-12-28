package cz.kuba.dash407

import cz.kuba.dash407.data.Backup
import cz.kuba.dash407.data.Prefs
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupTest : AndroidTest() {
    private val root get() = context.filesDir
    private val stage get() = File(context.dataDir, "obnova")

    private fun put(name: String, text: String) = File(root, name).apply { parentFile!!.mkdirs(); writeText(text) }

    private fun backup(): ByteArray {
        put("tankovani.json", "[]"); put("trasy/1.txt", "50.000000,15.000000\n"); put("fotka.bin", "x")
        Prefs.shared().edit().putString("addr_home", "Doma").putInt("cislo", 5).putLong("dlouhe", 7L).putBoolean("ano", true)
            .putFloat("pul", 0.5f).putStringSet("mnozina", setOf("a", "b")).commit()
        return Backup.create(context)
    }

    private fun changed() {
        File(root, "trasy").deleteRecursively()
        put("tankovani.json", "[nové]"); put("navic.json", "1"); put("pady/1.txt", "pád")
        Prefs.shared().edit().clear().putString("addr_home", "Jinde").putString("navic", "1").commit()
    }

    private fun assertRestored() {
        assertEquals("[]", File(root, "tankovani.json").readText())
        assertTrue(File(root, "trasy/1.txt").exists())
        assertFalse("starý soubor zmizí", File(root, "navic.json").exists())
        assertTrue("záznam pádů zůstane", File(root, "pady/1.txt").exists())
        val p = Prefs.shared()
        assertEquals("Doma", p.getString("addr_home", null))
        assertEquals(5, p.getInt("cislo", 0)); assertEquals(7L, p.getLong("dlouhe", 0)); assertTrue(p.getBoolean("ano", false))
        assertEquals(0.5f, p.getFloat("pul", 0f)); assertEquals(setOf("a", "b"), p.getStringSet("mnozina", null))
        assertFalse(p.contains("navic"))
        assertFalse(stage.exists())
    }

    @Test fun `zaloha a obnova`() {
        val zip = backup(); changed()
        Backup.stage(ByteArrayInputStream(zip), stage)
        assertEquals("příprava nic nemění", "[nové]", File(root, "tankovani.json").readText())
        Backup.applyStage(stage, root, Prefs.shared())
        assertRestored()
    }

    @Test fun `vypnuti radia pri priprave necha stara data`() {
        val zip = backup(); changed()
        Backup.stage(ByteArrayInputStream(zip), stage)
        Backup.finishRestore(context) // značka „hotovo“ chybí
        assertEquals("[nové]", File(root, "tankovani.json").readText())
        assertEquals("Jinde", Prefs.shared().getString("addr_home", null))
        assertFalse(stage.exists())
    }

    @Test fun `vypnuti radia uprostred presunu se dokonci po startu`() {
        val zip = backup(); changed()
        Backup.stage(ByteArrayInputStream(zip), stage)
        File(stage, "hotovo").writeText("hotovo")
        // Seznam zapsaný, jeden soubor už přesunutý, pak rádio zhaslo.
        val files = File(stage, "soubory")
        File(stage, "seznam.json").writeText(org.json.JSONArray(files.walkTopDown().filter { it.isFile }.map { it.relativeTo(files).path }.toList()).toString())
        File(files, "tankovani.json").copyTo(File(root, "tankovani.json"), overwrite = true)
        File(files, "tankovani.json").delete()
        Backup.finishRestore(context)
        assertRestored()
    }

    @Test fun `useknuty seznam obnovu nezablokuje`() {
        val zip = backup(); changed()
        Backup.stage(ByteArrayInputStream(zip), stage)
        File(stage, "hotovo").writeText("hotovo")
        File(stage, "seznam.json").writeText("[\"tankov")
        Backup.finishRestore(context)
        assertRestored()
    }

    @Test fun `vadna zaloha neprojde`() {
        val zip = backup(); changed()
        val before = File(root, "tankovani.json").readBytes()
        for (bad in listOf(zip.copyOf(zip.size / 2), ByteArray(100), ByteArray(0))) {
            try {
                Backup.stage(ByteArrayInputStream(bad), stage)
                fail("neúplná záloha prošla")
            } catch (e: Exception) { }
        }
        assertArrayEquals(before, File(root, "tankovani.json").readBytes())
    }
}
