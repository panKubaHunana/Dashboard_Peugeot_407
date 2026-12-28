package cz.kuba.dash407

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import cz.kuba.dash407.data.CrashLog
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.home.Cell
import cz.kuba.dash407.home.LayoutStore
import cz.kuba.dash407.home.Panel
import cz.kuba.dash407.home.Slot
import cz.kuba.dash407.home.UiBus
import cz.kuba.dash407.home.WidgetType
import cz.kuba.dash407.ui.IntroState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Celá aplikace naběhne a ukáže každou plochu, panel i widget, aniž by spadla.
 * S proměnnou prostředí SNIMKY=složka navíc uloží obrázky k prohlédnutí.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29, 34], qualifiers = "w768dp-h1024dp-mdpi")
class AppStartTest {
    @get:Rule val rule = createEmptyComposeRule()

    private lateinit var app: ActivityScenario<MainActivity>

    /** Posune čas a okno opravdu vykreslí, aby se poznala i chyba při kreslení. */
    private fun show(name: String) {
        // Dva kroky: nejdřív se změna promítne do obrazovky, pak doběhne přechod mezi obrazovkami.
        Snapshot.sendApplyNotifications()
        repeat(2) { rule.mainClock.advanceTimeBy(500); rule.waitForIdle() }
        app.onActivity { a ->
            val v = a.window.decorView
            val image = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(image))
            val dir = System.getenv("SNIMKY") ?: return@onActivity
            File(dir).mkdirs()
            File(dir, "${Build.VERSION.SDK_INT}-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun `vse se ukaze`() {
        rule.mainClock.autoAdvance = false
        IntroState.playedThisProcess = true
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            this.app = app
            for (demo in listOf(false, true)) {
                app.onActivity { Prefs.setDemo(demo); if (demo) cz.kuba.dash407.car.Demo.start() }
                val mark = if (demo) "ukazka-" else ""
                for (s in Slot.values()) { app.onActivity { UiBus.home(); UiBus.slot = s }; show(mark + "plocha-$s") }
                for (p in Panel.values()) { app.onActivity { UiBus.home(); UiBus.open(p) }; show(mark + "panel-$p") }
                app.onActivity { UiBus.home() }
                // Každý widget sám, velký i nejmenší.
                for (w in WidgetType.values()) for (small in listOf(false, true)) {
                    val (cw, ch) = if (small) w.minW to w.minH else LayoutStore.COLS / 2 to LayoutStore.ROWS / 3
                    app.onActivity { LayoutStore.setCells(Slot.CENTER, listOf(Cell("t", w.name, 0, 0, cw, ch))) }
                    show(mark + "widget-$w${if (small) "-maly" else ""}")
                }
                app.onActivity { UiBus.editing = true; UiBus.selected = "t" }
                show(mark + "upravy")
                app.onActivity { LayoutStore.resetAll(); UiBus.home() }
            }
            app.moveToState(Lifecycle.State.CREATED)
            app.moveToState(Lifecycle.State.RESUMED)
            app.recreate()
            show("po-obnoveni")
            app.onActivity { assertEquals(null, CrashLog.offer.value) }
        }
    }
}
