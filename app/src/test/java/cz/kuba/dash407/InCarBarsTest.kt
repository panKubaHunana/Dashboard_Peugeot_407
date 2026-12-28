package cz.kuba.dash407

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import cz.kuba.dash407.bar.BarMode
import cz.kuba.dash407.bar.BarModes
import cz.kuba.dash407.bar.TopBarService
import cz.kuba.dash407.data.CallState
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Lišty Dash 407 a okno hovoru nad aplikacemi. */
class InCarBarsTest : InCar() {
    @Test fun `listy se ukazou a kazde misto snese klepnuti`() {
        BarModes.set(app, true, BarMode.DASH); BarModes.set(app, false, BarMode.DASH)
        val controller = Robolectric.buildService(TopBarService::class.java).create()
        val service = controller.get()
        TopBarService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(TopBarService.running.value)
        CallState.dialed("Zkouška", "601000001")
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("okno hovoru je nad aplikacemi", TopBarService.callShown.value)

        fun view(name: String) = service.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(service) as View?
        for ((name, h) in listOf("bar" to TopBarService.HEIGHT, "bottomBar" to TopBarService.BOTTOM_HEIGHT, "callBar" to 160)) {
            val v = view(name)!!
            assertTrue(v.layoutParams is WindowManager.LayoutParams)
            v.layout(0, 0, 768, h)
            val image = Bitmap.createBitmap(768, h, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(image))
            System.getenv("SNIMKY")?.let { d -> File(d).mkdirs(); File(d, "lista-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            for (x in 10..760 step 25) for (y in listOf(h / 4, h / 2, h * 3 / 4)) {
                val t = SystemClock.uptimeMillis()
                for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t + 50, a, x.toFloat(), y.toFloat(), 0).let { v.dispatchTouchEvent(it); it.recycle() }
                shadowOf(Looper.getMainLooper()).idle()
            }
        }
        controller.destroy()
        assertFalse(TopBarService.running.value)
        assertNull(view("bar")); assertNull(view("bottomBar"))
    }
}
