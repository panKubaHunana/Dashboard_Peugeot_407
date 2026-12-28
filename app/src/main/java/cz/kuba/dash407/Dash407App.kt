package cz.kuba.dash407

import android.app.Application
import cz.kuba.dash407.data.Backup
import cz.kuba.dash407.data.CrashLog
import cz.kuba.dash407.data.NetQueue
import cz.kuba.dash407.data.Prefs

/**
 * Start procesu: nejdřív záznam pádů (aby zachytil i chyby při spuštění),
 * pak nastavení a hlídání internetu s frontou.
 */
class Dash407App : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        // Obnova ze zálohy přerušená vypnutím rádia se dokončí dřív, než se cokoli načte.
        Backup.finishRestore(this)
        Prefs.init(this)
        NetQueue.init(this)
        Backup.init()
        cz.kuba.dash407.data.CallState.init(this)
        cz.kuba.dash407.car.CallScreen.init(this)
        cz.kuba.dash407.car.ClimateLink.init(this)
        cz.kuba.dash407.data.SpeedLimit.init(this)
    }
}
