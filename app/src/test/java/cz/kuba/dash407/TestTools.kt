package cz.kuba.dash407

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import cz.kuba.dash407.data.Clock
import cz.kuba.dash407.data.Prefs
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Čas od zapnutí rádia řízený testem. */
class FakeClock(@Volatile var now: Long = 1_000_000L) {
    init { Clock.source = { now } }
    fun add(ms: Long) { now += ms }
}

/** Test, který potřebuje Android (soubory, nastavení, JSON), ale ne celou aplikaci. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
abstract class AndroidTest {
    protected val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun prepare() {
        // Každý test má vlastní úložiště nastavení, stejně jako nově spuštěná aplikace.
        Prefs.javaClass.getDeclaredField("store").apply { isAccessible = true }.set(Prefs, null)
        Prefs.init(context)
        Prefs.shared().edit().clear().commit()
        context.filesDir.deleteRecursively()
        context.filesDir.mkdirs()
    }

    @After fun realClock() { Clock.source = { android.os.SystemClock.elapsedRealtime() } }

    /** Objekt se bude tvářit jako po novém spuštění aplikace: příští init() načte uložená data. */
    protected fun forget(o: Any, vararg fields: Pair<String, Any?>) {
        for ((name, value) in fields) o.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(o, value)
    }
}

/** Čeká na výsledek z jiného vlákna; vrací, jestli se dočkal. */
fun waitFor(ms: Long, done: () -> Boolean): Boolean {
    val end = System.nanoTime() + ms * 1_000_000
    while (System.nanoTime() < end) { if (done()) return true; Thread.sleep(20) }
    return done()
}
