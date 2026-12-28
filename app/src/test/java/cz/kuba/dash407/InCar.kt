package cz.kuba.dash407

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.service.DriveService
import java.time.Duration
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Celá aplikace jako v rádiu, s polohou a časem řízenými testem. Objekty aplikace drží stav,
 * proto má každý scénář vlastní třídu (= vlastní proces).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "w768dp-h1024dp-mdpi")
abstract class InCar {
    protected val app: Application get() = ApplicationProvider.getApplicationContext()

    /** Čas v aplikaci i v Androidu běží podle testu. */
    protected fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    protected fun location(lat: Double, lon: Double, kmh: Float) {
        val l = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = lat; longitude = lon; speed = kmh / 3.6f; accuracy = 5f
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        shadowOf(app.getSystemService(LocationManager::class.java)).simulateLocation(l)
        shadowOf(Looper.getMainLooper()).idle()
    }

    protected fun startGps() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(app.getSystemService(LocationManager::class.java)).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        val service = Robolectric.buildService(DriveService::class.java).create().get()
        assertNotNull("služba Jízda běží na popředí", shadowOf(service).lastForegroundNotification)
        assertTrue(Gps.allowed.value)
    }
}
