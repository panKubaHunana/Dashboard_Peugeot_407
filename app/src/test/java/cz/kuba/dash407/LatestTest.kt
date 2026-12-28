package cz.kuba.dash407

import cz.kuba.dash407.nav.Latest
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Test

class LatestTest {
    @Test fun `plati jen posledni trasa a zrusena se nevrati`() {
        val done = CopyOnWriteArrayList<String>()
        val latest = Latest(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        latest.run { delay(100); done += "první" }
        latest.run { delay(100); done += "druhá" }
        Thread.sleep(300)
        assertEquals(listOf("druhá"), done)
        latest.run { delay(100); done += "zrušená" }
        latest.cancel()
        Thread.sleep(300)
        assertEquals(listOf("druhá"), done)
        latest.run { done += "další" }
        Thread.sleep(100)
        assertEquals(listOf("druhá", "další"), done)
    }
}
