package cz.kuba.dash407

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import cz.kuba.dash407.bar.BarMode
import cz.kuba.dash407.bar.BarModes
import cz.kuba.dash407.bar.ClimateIcons
import cz.kuba.dash407.bar.TopBarService
import cz.kuba.dash407.car.BodySignals
import cz.kuba.dash407.car.CarRepo
import cz.kuba.dash407.car.ClimateLink
import cz.kuba.dash407.car.McuLink
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** Celá cesta: zpráva rádia → stav auta → ukazatele na spodní liště. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "w768dp-h1024dp-mdpi")
class CarToScreenTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    private fun body(b2: Int = 0, b3: Int = 0, b6: Int = 0) = ByteArray(53).also {
        it[0] = 0x2E; it[1] = 2; it[2] = b2.toByte(); it[3] = b3.toByte(); it[6] = b6.toByte(); it[18] = 0x10
    }

    private fun climate(b2: Int, b3: Int = 0, b4: Int = 0) =
        byteArrayOf(0x2E, 1, b2.toByte(), b3.toByte(), b4.toByte(), 0, 0, 0x2C, 0x2F, 0, 0)

    private fun share(d: ByteArray) {
        app.sendBroadcast(Intent("com.qf.vehicle.action.DATA_SHARE").putExtra("extra_DATA_SHARE", d))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun mcu(vararg b: Int) {
        McuLink.javaClass.getDeclaredMethod("handle", ByteArray::class.java).apply { isAccessible = true }
            .invoke(McuLink, ByteArray(b.size) { b[it].toByte() })
    }

    @Test fun `z auta na widget a listu`() {
        // Vodiče rádia fungují jako dřív, dokud CAN box nic nepošle.
        mcu(34, 0); assertEquals(true, CarRepo.state.value.headlights)
        assertNull(CarRepo.state.value.handbrake)
        share(body(b6 = 0x10))
        assertEquals(true, CarRepo.state.value.handbrake)
        share(body(b2 = 0x40))
        assertEquals(false, CarRepo.state.value.handbrake)
        assertEquals(true, CarRepo.state.value.headlights)
        share(body()) // CAN box hlásí zhasnuto hned, vodič ještě ne
        assertEquals(false, CarRepo.state.value.headlights)
        assertTrue(BodySignals.diagnostics(app).first(), BodySignals.diagnostics(app).first().contains("CAN box ne"))
        assertTrue(CarRepo.raw.value.any { it.key == "QF 2" })

        // Ukázkový režim: skutečné zprávy do něj nesmí, po něm se stav vrátí.
        McuLink.setPaused(true); CarRepo.reset(); share(body(b2 = 0x40)); assertNull(CarRepo.state.value.headlights)
        McuLink.setPaused(false); BodySignals.publish(); assertEquals(false, CarRepo.state.value.headlights)

        share(climate(0x90, 0x80)); ClimateLink.state.value!!.let { assertTrue(it.inside && !it.outside && it.frontDefrost && !it.rearDefrost) }
        share(climate(0x00)); ClimateLink.state.value!!.let { assertTrue(!it.inside && !it.outside) }
        // Skutečná zpráva z auta 26. 12. 2026.
        ClimateLink.decode(byteArrayOf(0x2E, 1, 0x88.toByte(), 4, 0x60, 0, 0, 0, 0x2A, 0, 0))!!.let { assertTrue(it.outside && it.airFace && it.airDown) }

        BarModes.set(app, true, BarMode.DASH); BarModes.set(app, false, BarMode.DASH)
        val service = Robolectric.buildService(TopBarService::class.java).create().get()
        TopBarService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        shadowOf(Looper.getMainLooper()).idle()
        val v = service.javaClass.getDeclaredField("bottomBar").apply { isAccessible = true }.get(service) as View
        v.layout(0, 0, 768, 170)
        val weather = cz.kuba.dash407.data.Weather.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(cz.kuba.dash407.data.Weather)
        @Suppress("UNCHECKED_CAST")
        (weather as kotlinx.coroutines.flow.MutableStateFlow<cz.kuba.dash407.data.WeatherState>).value =
            cz.kuba.dash407.data.WeatherState(tempC = 7.0, code = 0, at = System.currentTimeMillis())
        for ((name, d) in listOf("vnitrni-celni" to climate(0xD0, 0x80, 0x24), "venkovni-zadni" to climate(0x80, 0x40, 0x67), "vse" to climate(0xD0, 0xC0, 0x64), "okno-nohy" to climate(0xC0, 0, 0xE7), "vypnuto" to climate(0))) {
            share(d)
            val image = Bitmap.createBitmap(1536, 340, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(image).apply { scale(2f, 2f) })
            System.getenv("SNIMKY")?.let { dir -> File(dir).mkdirs(); File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
        // 6.8: políčka obrázku podle stavu; skutečná zpráva z auta 26. 12. (tělo + nohy) je kombinace, svítí jen čtvrtá ikona.
        fun cells(b2: Int, b3: Int = 0, b4: Int = 0) = ClimateIcons.cells(ClimateLink.decode(climate(b2, b3, b4)))
        assertEquals(listOf(0 to 0, 8 to 0, 1 to 0, 2 to 0, 3 to 0, 4 to 0, 5 to 0, 6 to 0, 7 to 0), ClimateIcons.cells(null))
        assertEquals(listOf(1 to 0, 2 to 0, 3 to 0, 4 to 1), cells(0x88, 4, 0x60).subList(2, 6))
        assertEquals(listOf(1 to 0, 2 to 0, 3 to 0, 4 to 1), cells(0x80, 0, 0xA0).subList(2, 6))
        assertEquals(listOf(1 to 0, 2 to 0, 3 to 0, 4 to 1), cells(0x80, 0, 0xC0).subList(2, 6))
        assertEquals(listOf(1 to 0, 2 to 1, 3 to 0, 4 to 0), cells(0x80, 0, 0x40).subList(2, 6))
        assertEquals(listOf(1 to 0, 2 to 0, 3 to 1, 4 to 0), cells(0x80, 0, 0x20).subList(2, 6))
        assertEquals(listOf(1 to 0, 2 to 0, 3 to 0, 4 to 1), cells(0x80, 0, 0xE0).subList(2, 6))
        assertEquals(listOf(1 to 1, 2 to 0, 3 to 0, 4 to 0), cells(0x80, 0, 0x80).subList(2, 6))
        assertEquals(listOf(5 to 1, 6 to 0, 3 to 2), cells(0x90, 0x80).subList(6, 9))
        assertEquals(listOf(5 to 0, 6 to 1, 7 to 1), cells(0x80, 0x40).subList(6, 9))
        assertEquals(listOf(8 to 0, 8 to 1, 8 to 1, 0 to 2, 2 to 2, 2 to 2), listOf(0, 1, 2, 3, 7, 15).map { cells(0x80, 0, it)[1] })
        assertEquals(listOf(true, true, true, false, false, false), listOf("LO", "20°", "20,5°", "21°", "28°", "HI").map { ClimateIcons.cold(it) })

        // Hlasitost je po obou stranách, klepnutí na ukazatele jen vysvětlí, že klimatizaci neovládá.
        val action = v.javaClass.getDeclaredMethod("action", Int::class.java).apply { isAccessible = true }
        val hit = v.javaClass.getDeclaredMethod("hit", Float::class.java, Float::class.java).apply { isAccessible = true }
        assertEquals(listOf(0, 1, 2, 3), listOf(44f to 52f, 44f to 118f, 724f to 52f, 724f to 118f).map { hit.invoke(v, it.first, it.second) })
        assertEquals((4..12).toList(), listOf(144f, 202f, 297f, 355f, 413f, 471f, 537f, 595f, 653f).map { hit.invoke(v, it, 32f) })
        assertEquals(-1, hit.invoke(v, 384f, 100f))
        action.invoke(v, 10); assertTrue(ShadowToast.getTextOfLatestToast().contains("neovládá"))
    }
}
