package cz.kuba.dash407

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import cz.kuba.dash407.car.Demo
import cz.kuba.dash407.car.McuLink
import cz.kuba.dash407.data.AppearanceStore
import cz.kuba.dash407.data.AppsRepo
import cz.kuba.dash407.data.FuelLog
import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.data.NowPlaying
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.data.Trip
import cz.kuba.dash407.home.HomeRoot
import cz.kuba.dash407.home.LayoutStore
import cz.kuba.dash407.home.PanelHost
import cz.kuba.dash407.home.UiBus
import cz.kuba.dash407.nav.MapyLogo
import cz.kuba.dash407.nav.Recent
import cz.kuba.dash407.service.DriveService
import cz.kuba.dash407.ui.Dash407Theme
import cz.kuba.dash407.ui.IntroOverlay
import cz.kuba.dash407.ui.IntroState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import cz.kuba.dash407.ui.screenBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Domovská aplikace. Okno se schválně neroztahuje přes systémové lišty:
 * horní lišta s ikonami a spodní lišta klimatizace a hlasitosti rádia zůstávají vidět.
 */
class MainActivity : ComponentActivity() {
    companion object {
        /** Co ukázat po klepnutí na horní liště Dash 407: "home" nebo "apps". */
        const val EXTRA_GO = "cz.kuba.dash407.GO"
        /** Jak dlouho podržet prst na ploše pro vstup do úprav (jako Sandbox). */
        const val EDIT_HOLD_MS = 2000L
    }

    private val scope = CoroutineScope(Dispatchers.Main)
    private var poll: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        cz.kuba.dash407.nav.Mapy.freeformOff(this)
        cz.kuba.dash407.bar.TopBar.init(this)
        AppearanceStore.init()
        LayoutStore.init()
        Trip.init(this)
        // Start a stop motoru (OBD / zapnuté rádio) zakládá a uzavírá jízdy v Knize jízd.
        cz.kuba.dash407.car.Engine.init(this)
        Recent.init()
        MapyLogo.init(this)
        cz.kuba.dash407.nav.Tiles.init(this)
        cz.kuba.dash407.nav.NavEngine.init(this)
        FuelLog.init(this)
        cz.kuba.dash407.data.ServiceBook.init(this)
        cz.kuba.dash407.car.Obd.init()
        cz.kuba.dash407.data.QuickDial.init()
        cz.kuba.dash407.data.CarApps.init()
        McuLink.start(packageName)
        AppsRepo.reload(this)
        if (Prefs.demo.value) Demo.start()
        // Tlačítko lišty (Aplikace, Auto, Tankování) mohlo aplikaci teprve spustit.
        if (savedInstanceState == null) handleGo(intent)
        setContent {
            Dash407Theme {
                AppRoot()
            }
        }
    }

    // 6.0.3: podržení prstu 2 s na ploše (i na widgetu) otevře úpravy plochy. Hlídá se tady, dřív než
    // dotyk dostanou widgety – v 6.0.2 to v rádiu nefungovalo (gesto v Compose se rušilo, tolerance 8 px).
    private val holdHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var holdX = 0f
    private var holdY = 0f
    private var holdFired = false
    private var holdCancelSent = false
    private val holdRunnable = Runnable {
        if (UiBus.canHoldEdit()) {
            UiBus.selected = null
            UiBus.editing = true
            holdFired = true
            window?.decorView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        }
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        val slop = 30f * resources.displayMetrics.density
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                holdFired = false; holdCancelSent = false
                holdX = ev.rawX; holdY = ev.rawY
                holdHandler.removeCallbacks(holdRunnable)
                if (UiBus.canHoldEdit()) holdHandler.postDelayed(holdRunnable, EDIT_HOLD_MS)
            }
            android.view.MotionEvent.ACTION_MOVE ->
                if (Math.hypot((ev.rawX - holdX).toDouble(), (ev.rawY - holdY).toDouble()) > slop) holdHandler.removeCallbacks(holdRunnable)
            android.view.MotionEvent.ACTION_POINTER_DOWN, android.view.MotionEvent.ACTION_UP,
            android.view.MotionEvent.ACTION_CANCEL -> holdHandler.removeCallbacks(holdRunnable)
        }
        if (holdFired) {
            // Zbytek gesta spolknout, aby se po puštění nespustilo klepnutí na widget.
            if (!holdCancelSent) {
                holdCancelSent = true
                val c = android.view.MotionEvent.obtain(ev)
                c.action = android.view.MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(c)
                c.recycle()
            }
            if (ev.actionMasked == android.view.MotionEvent.ACTION_UP || ev.actionMasked == android.view.MotionEvent.ACTION_CANCEL) holdFired = false
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    /** Tlačítko Domů, když už je aplikace vpředu: zavřít panely a zpět na střední plochu. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) UiBus.home()
        handleGo(intent)
    }

    /** Tlačítka lišty Dash 407: Domů a Aplikace. */
    private fun handleGo(intent: Intent?) {
        when (intent?.getStringExtra(EXTRA_GO)) {
            "home" -> UiBus.home()
            "apps" -> {
                UiBus.home()
                UiBus.open(cz.kuba.dash407.home.Panel.APPS)
            }
            // 3.0.4: tlačítka spodní lišty
            "car" -> { UiBus.home(); UiBus.open(cz.kuba.dash407.home.Panel.CAR) }
            "fuel" -> { UiBus.home(); UiBus.open(cz.kuba.dash407.home.Panel.FUEL) }
        }
        intent?.removeExtra(EXTRA_GO)
    }

    override fun onResume() {
        super.onResume()
        cz.kuba.dash407.car.Engine.onAcc(true)
        // Lišty Dash 407: rádio službu po startu maže, zapíše se znovu.
        cz.kuba.dash407.bar.TopBar.ensure(this)
        Gps.start(this)
        DriveService.start(this)
        NowPlaying.refresh(this)
        cz.kuba.dash407.car.Obd.autoStart(this)
        AppsRepo.reload(this)
        // Jednou denně automatická záloha (Stažené soubory, případně Google Disk).
        cz.kuba.dash407.data.Backup.autoIfDue(this)
        // Palubní počítač odpovídá jen na dotaz: ptáme se, dokud je aplikace vidět.
        poll = scope.launch {
            while (isActive) {
                McuLink.askTripPages()
                delay(30_000)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        Gps.stop()
        Trip.save()
        poll?.cancel()
        poll = null
    }
}

@Composable
private fun AppRoot() {
    val look by AppearanceStore.state.collectAsState()
    var intro by remember { mutableStateOf(look.intro && !IntroState.playedThisProcess) }
    androidx.compose.runtime.SideEffect { UiBus.introShowing = intro || IntroState.preview }
    // Jako spouštěč nemá aplikace kam „zpět“: zavře panel nebo úpravy.
    BackHandler(enabled = true) {
        when {
            intro || IntroState.preview -> {
                IntroState.playedThisProcess = true
                IntroState.preview = false
                intro = false
            }
            UiBus.panel != null -> UiBus.close()
            UiBus.editing -> {
                UiBus.editing = false
                UiBus.selected = null
            }
            else -> UiBus.home()
        }
    }
    // Zkušebně skryté lišty rádia. Když je jednotka kreslí jako systémové lišty Androidu, zmizí;
    // tahem od okraje obrazovky se na chvíli ukážou.
    val topMode by cz.kuba.dash407.bar.BarModes.top.collectAsState()
    val bottomMode by cz.kuba.dash407.bar.BarModes.bottom.collectAsState()
    val hideTop = topMode == cz.kuba.dash407.bar.BarMode.HIDDEN
    val hideBottom = bottomMode == cz.kuba.dash407.bar.BarMode.HIDDEN
    val topBar = topMode == cz.kuba.dash407.bar.BarMode.DASH
    val bottomBarOn = bottomMode == cz.kuba.dash407.bar.BarMode.DASH
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    androidx.compose.runtime.LaunchedEffect(hideTop, hideBottom, topBar, bottomBarOn) {
        val w = activity?.window ?: return@LaunchedEffect
        val c = androidx.core.view.WindowCompat.getInsetsController(w, w.decorView)
        c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val top = androidx.core.view.WindowInsetsCompat.Type.statusBars()
        val bottom = androidx.core.view.WindowInsetsCompat.Type.navigationBars()
        if (hideTop) c.hide(top) else c.show(top)
        if (hideBottom) c.hide(bottom) else c.show(bottom)
        // Starší způsob (příznaky okna) – některé jednotky reagují jen na něj.
        @Suppress("DEPRECATION")
        run {
            var flags = android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            if (hideTop) flags = flags or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
            if (hideBottom) flags = flags or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            if (hideTop || hideBottom) flags = flags or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            w.decorView.systemUiVisibility = flags
            if (hideTop) w.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
            else w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }
        // Systémový způsob (jako aplikace „Fullscreen Immersive“): jen s oprávněním přiděleným přes ADB.
        cz.kuba.dash407.data.Bars.applySystem(activity, hideTop, hideBottom, topBar, bottomBarOn)
    }
    // 6.0.2: lišty Dash 407 se kreslí přes obrazovku. Když pod nimi leží i obsah aplikace (lišta rádia
    // je schovaná), odsadí se plocha o tolik, kolik by lišta zakryla – jinak lišta překrývala obsah.
    val bottomBar = bottomMode == cz.kuba.dash407.bar.BarMode.DASH
    val view = androidx.compose.ui.platform.LocalView.current
    var coverTop by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var coverBottom by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val lookNow = cz.kuba.dash407.ui.LocalLook.current
    Box(
        // 6.0.3: i pruh odsazený pod lištami Dash 407 má pozadí aplikace (dřív tam bylo šedé pozadí okna).
        Modifier.fillMaxSize().then(
            if (topBar || bottomBar) Modifier.screenBackground(lookNow.background, lookNow.accent) else Modifier
        ).onGloballyPositioned { c ->
            val loc = IntArray(2); view.getLocationOnScreen(loc)
            val y = loc[1] + c.positionInRoot().y.toInt()
            @Suppress("DEPRECATION")
            val real = android.util.DisplayMetrics().also { view.display?.getRealMetrics(it) }
            val realH = if (real.heightPixels > 0) real.heightPixels else view.rootView.height
            coverTop = (cz.kuba.dash407.bar.TopBarService.HEIGHT - y).coerceAtLeast(0)
            coverBottom = (cz.kuba.dash407.bar.TopBarService.BOTTOM_HEIGHT - (realH - (y + c.size.height))).coerceAtLeast(0)
        }
    ) {
      Box(
        Modifier.fillMaxSize().padding(
            top = with(dens) { (if (topBar) coverTop else 0).toDp() },
            bottom = with(dens) { (if (bottomBar) coverBottom else 0).toDp() }
        )
      ) {
        HomeRoot()
        PanelHost()
        // 6.0.4: okno hovoru, když ho nad aplikacemi neukazuje služba lišt (ta je vypnutá nebo neběží).
        val call by cz.kuba.dash407.data.CallState.state.collectAsState()
        val callShown by cz.kuba.dash407.bar.TopBarService.callShown.collectAsState()
        if (call.visible && !callShown) androidx.compose.ui.viewinterop.AndroidView(
            factory = { cz.kuba.dash407.bar.CallBarView(it) },
            modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter).fillMaxWidth()
        )
      }
        // Aktualizace z GitHubu a novinky po aktualizaci – až po úvodní animaci.
        if (!intro && !IntroState.preview) cz.kuba.dash407.ui.UpdateDialogs()
        // Automatické tankování: nabídka zápisu, když auto stojí u pumpy.
        if (!intro && !IntroState.preview) cz.kuba.dash407.ui.FuelPromptDialog()
        // Minule aplikace spadla: nabídka odeslání hlášení.
        if (!intro && !IntroState.preview) cz.kuba.dash407.ui.CrashDialog()
        if (intro || IntroState.preview) {
            IntroOverlay {
                IntroState.playedThisProcess = true
                IntroState.preview = false
                intro = false
            }
        }
    }
}

