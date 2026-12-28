package cz.kuba.dash407

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageInfo
import android.os.Binder
import android.os.Looper
import android.os.Parcel
import cz.kuba.dash407.data.CallPhase
import cz.kuba.dash407.data.CallState
import cz.kuba.dash407.data.DialContact
import cz.kuba.dash407.data.QuickDial
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

/** Hovor přes mobil spárovaný s rádiem. Čísla jsou smyšlená. */
class InCarCallTest : InCar() {
    /** Náhradní telefon rádia: zapisuje příkazy a chová se podle [connected]. */
    private class RadioPhone : Binder() {
        val commands = CopyOnWriteArrayList<String>()
        @Volatile var connected = true
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            data.enforceInterface("com.qf.bluetoothsdk.aidl.BluetoothBinder")
            commands += if (code == 4) { val name = data.readString(); "$code $name ${data.readString()}" } else "$code"
            reply!!.writeNoException()
            if (code == 6) reply.writeInt(if (connected) 1 else 0)
            return true
        }
    }

    private fun radioSays(state: Int, number: String? = null) {
        app.sendBroadcast(Intent(CallState.ACTION_STATE).putExtra("callState", state).putExtra("callNumber", number))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun `hovor z rychle volby az po zaveseni`() {
        val phone = RadioPhone()
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = CallState.PHONE_PACKAGE })
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(CallState.PHONE_PACKAGE, "s"), phone)
        QuickDial.init()
        QuickDial.setSlot(0, DialContact("Zkouška", "+420 601 000 001"))

        QuickDial.call(app, "+420 601 000 001", true)
        assertTrue(waitFor(3000) { shadowOf(Looper.getMainLooper()).idle(); "4 Zkouška +420601000001" in phone.commands })
        assertEquals(CallPhase.DIALING, CallState.state.value.phase)
        assertNull("hovor nejde přes SIM v rádiu", shadowOf(app).nextStartedActivity)

        // Druhý hovor během prvního ne.
        pass(3000)
        QuickDial.call(app, "602 000 002", true)
        assertEquals(1, phone.commands.count { it.startsWith("4 ") })
        assertTrue(ShadowToast.getTextOfLatestToast().contains("Už probíhá hovor"))

        radioSays(2, "601000001"); radioSays(3, "601000001")
        assertEquals(CallPhase.ACTIVE, CallState.state.value.phase)
        assertEquals("Zkouška", CallState.state.value.title)

        CallState.hangUp()
        assertTrue("zavěsit = příkaz 5", waitFor(2000) { "5" in phone.commands })
        radioSays(4)
        assertFalse(CallState.state.value.active)
        pass(10_000)
        assertFalse("po konci už se nic neposílá", "3" in phone.commands)

        // Příchozí: když první přijetí nezabere, zkusí se znovu, a pak se přizná neúspěch.
        radioSays(1, "602000002")
        assertEquals(CallPhase.RINGING, CallState.state.value.phase)
        CallState.answer(app)
        for (n in 1..3) { assertTrue(waitFor(2000) { phone.commands.count { it == "2" } == n }); pass(1300) }
        pass(3000)
        assertTrue(CallState.state.value.failed)
        radioSays(3, "602000002")
        assertFalse(CallState.state.value.failed)
        app.sendBroadcast(Intent(CallState.ACTION_SCREEN_END)); shadowOf(Looper.getMainLooper()).idle()
        assertFalse(CallState.state.value.active)

        // Mobil není připojený: řekne se to a nic se netváří jako hovor.
        phone.connected = false
        QuickDial.call(app, "601 000 001", true)
        assertTrue(waitFor(3000) { shadowOf(Looper.getMainLooper()).idle(); !CallState.state.value.active })
        assertTrue(ShadowToast.getTextOfLatestToast().contains("není přes Bluetooth připojený telefon"))

        // Rádio hovor nepotvrdí: okno zůstane s neznámým stavem, další hovor jde vytočit, a nakonec samo zmizí.
        phone.connected = true
        pass(3000)
        QuickDial.call(app, "601 000 001", true)
        pass(31_000)
        assertTrue(CallState.state.value.unknown && CallState.state.value.visible)
        pass(301_000)
        assertFalse(CallState.state.value.active)
    }
}
