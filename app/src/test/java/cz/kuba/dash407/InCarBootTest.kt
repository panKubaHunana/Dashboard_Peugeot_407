package cz.kuba.dash407

import android.content.Intent
import cz.kuba.dash407.data.AutoStart
import cz.kuba.dash407.data.BootReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Start po zapnutí rádia. */
class InCarBootTest : InCar() {
    @Test fun `po zapnuti radia se aplikace otevre sama`() {
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className)
        assertTrue(AutoStart.last().startsWith("BOOT_COMPLETED"))
    }
}
