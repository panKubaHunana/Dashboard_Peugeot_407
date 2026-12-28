package cz.kuba.dash407

import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ActivityScenario
import cz.kuba.dash407.data.CrashLog
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.home.LayoutStore
import cz.kuba.dash407.home.Panel
import cz.kuba.dash407.home.Slot
import cz.kuba.dash407.home.UiBus
import cz.kuba.dash407.ui.IntroState
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Klepne na každé tlačítko každé plochy a panelu (i v oknech, která se tím otevřou). Nic nesmí spadnout. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "w768dp-h1024dp-mdpi")
class EveryButtonTest {
    @get:Rule val rule = createEmptyComposeRule()
    private lateinit var app: ActivityScenario<MainActivity>
    private var clicks = 0

    private fun settle() {
        Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeBy(400)
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(200)
    }

    private fun buttons(): List<SemanticsNode> = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes(atLeastOneRootRequired = false)

    private fun label(n: SemanticsNode): String {
        val c = n.config
        return (c.getOrNull(SemanticsProperties.Text)?.joinToString() ?: c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "?") +
            " @" + n.boundsInRoot.center
    }

    private fun click(n: SemanticsNode, where: String) {
        try {
            app.onActivity { n.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() }
            settle()
            clicks++
        } catch (e: Throwable) {
            throw AssertionError("$where: tlačítko „${label(n)}“", e)
        }
    }

    /** Do políček napíše číslo i nesmysl. */
    private fun type(text: String) {
        for (n in rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).fetchSemanticsNodes(atLeastOneRootRequired = false))
            app.onActivity { n.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(text)) }
        settle()
    }

    private fun explore(where: String, open: () -> Unit) {
        open(); settle()
        val first = buttons().map(::label)
        for (i in first.indices) {
            open(); settle()
            val b = buttons().getOrNull(i) ?: continue
            click(b, where)
            // Okno, které se otevřelo: vyplnit a projít i jeho tlačítka.
            val after = buttons().filter { label(it) !in first }
            if (after.isEmpty()) continue
            for (text in listOf("x", "-1", "99999999999", "123456")) type(text)
            for (n in after.take(12)) if (n.layoutInfo.isAttached) click(n, "$where › ${first[i]}")
        }
    }

    @Test fun `kazde tlacitko`() {
        rule.mainClock.autoAdvance = false
        IntroState.playedThisProcess = true
        ActivityScenario.launch(MainActivity::class.java).use { a ->
            app = a
            for (p in Panel.values()) explore("panel $p") { a.onActivity { UiBus.home(); IntroState.preview = false }; settle(); a.onActivity { UiBus.open(p) } }
            for (s in Slot.values()) explore("plocha $s") { a.onActivity { UiBus.home(); IntroState.preview = false; UiBus.slot = s } }
            a.onActivity { LayoutStore.resetAll() }
            explore("úpravy") { a.onActivity { UiBus.home(); UiBus.editing = true } }
            a.onActivity { Prefs.setDemo(false) }
            assertNull(CrashLog.offer.value)
        }
        println("Klepnutí: $clicks")
        assertTrue("moc málo tlačítek ($clicks)", clicks > 150)
    }
}
