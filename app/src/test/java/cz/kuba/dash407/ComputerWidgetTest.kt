package cz.kuba.dash407

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import cz.kuba.dash407.car.CarRepo
import cz.kuba.dash407.car.TripPage
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.home.ComputerWidget
import cz.kuba.dash407.ui.Dash407Theme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 6.8: Trip 1 a Trip 2 v Počítači ukazují každý své tři hodnoty. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "w384dp-h324dp-mdpi")
class ComputerWidgetTest {
    private fun texts(v: View): List<String> {
        val found = ArrayList<String>()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { found.add(it.text) }
            n.children.forEach(::walk)
        }
        fun find(x: View): androidx.compose.ui.node.RootForTest? =
            x as? androidx.compose.ui.node.RootForTest ?: (x as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        walk(find(v)!!.semanticsOwner.unmergedRootSemanticsNode)
        return found
    }

    private fun show(trip: Int): List<String> {
        val app = RuntimeEnvironment.getApplication() as Application
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        Prefs.shared().edit().putInt("computer_trip", trip).apply()
        CarRepo.update {
            it.copy(linked = true, instantL100 = 11.8f, rangeKm = 1053, trip1 = TripPage(5.4f, 41, 801), trip2 = TripPage(5.6f, 87, 12485))
        }
        cz.kuba.dash407.data.Gps.demoSpeed(0)
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        a.setContent { Dash407Theme { Box(Modifier.fillMaxSize().background(Color(0xFF2B323B))) { ComputerWidget(Modifier.fillMaxSize(), false) } } }
        repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }
        val v = a.window.decorView
        val image = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(image))
        System.getenv("SNIMKY")?.let { dir -> File(dir).mkdirs(); File(dir, "pocitac-$trip.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return texts(v)
    }

    private fun values(all: List<String>) = all.takeLast(6).map { it.replace('\u00A0', ' ').replace('\n', ' ') }

    @Test fun `Trip 1`() = values(show(1)).let {
        assertTrue(it.toString(), it == listOf("Aktuální spotřeba", "11,8 l/100km", "Dojezd", "1053 km", "Průměrná spotřeba", "5,4 l/100km"))
    }

    @Test fun `Trip 2`() = values(show(2)).let {
        assertTrue(it.toString(), it == listOf("Průměrná spotřeba", "5,6 l/100km", "Vzdálenost Trip 2", "12 485 km", "Průměrná rychlost", "87 km/h"))
    }
}
