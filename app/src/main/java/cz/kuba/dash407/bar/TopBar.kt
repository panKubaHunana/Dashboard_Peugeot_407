package cz.kuba.dash407.bar

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlinx.coroutines.launch
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import cz.kuba.dash407.MainActivity
import cz.kuba.dash407.R
import cz.kuba.dash407.data.NowPlaying
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 4.0: vlastní horní lišta Dash 407 místo lišty rádia (podle Meridianu, vyzkoušeno v rádiu 11. 12. 2026).
 *
 * Firmware rádia dává aplikacím jen pruh obrazovky pod lištou (asi 160 px od horního okraje).
 * Okno služby přístupnosti (TYPE_ACCESSIBILITY_OVERLAY) smí kreslit i nad ním. Lišta rádia
 * se schová systémovým nastavením policy_control (immersive.status=*), spodní lišta s klimatizací zůstane.
 *
 * Tlačítka zleva: Aplikace · Domů · Předchozí skladba · Další skladba · Nastavení Androidu · Zpět.
 * Pojistka: podržením Domů 3 s se lišta vypne a lišta rádia se vrátí.
 */
class TopBarService : AccessibilityService() {
    private var bar: TopBarView? = null
    private val wake = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { cz.kuba.dash407.data.AutoStart.launch(context, "probuzení") }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        // 4.5: systém tuto službu spouští po startu rádia – hned otevřeme Dash a po každém rozsvícení displeje taky.
        try {
            registerReceiver(wake, android.content.IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) })
        } catch (e: Exception) { }
        cz.kuba.dash407.data.AutoStart.launch(this, "služba")
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val v = TopBarView(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, HEIGHT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        try {
            wm.addView(v, lp)
            bar = v
            running.value = true
            TopBar.note(this, "")
        } catch (e: Exception) {
            TopBar.note(this, "lištu nejde zobrazit: ${e.message}")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        try { unregisterReceiver(wake) } catch (e: Exception) { }
        bar?.let { v -> try { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } catch (e: Exception) { } }
        bar = null
        running.value = false
        super.onDestroy()
    }

    /** Dash 407 dopředu; [go] = "home" (plocha Domů) nebo "apps" (seznam aplikací). */
    fun dash(go: String) {
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    .putExtra(MainActivity.EXTRA_GO, go)
            )
        } catch (e: Exception) { }
    }

    fun androidSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(this, "Nastavení Androidu se nepodařilo otevřít", Toast.LENGTH_SHORT).show()
        }
    }

    /** Předchozí / další skladba: přehrávač z oznámení (YouTube Music), jinak mediální klávesa pro všechny přehrávače. */
    fun track(next: Boolean) {
        if (NowPlaying.state.value.hasSession) {
            if (next) NowPlaying.next() else NowPlaying.previous()
            return
        }
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val code = if (next) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PREVIOUS
        val t = SystemClock.uptimeMillis()
        try {
            audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
            audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
        } catch (e: Exception) { }
    }

    fun back() {
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    fun switchOff() {
        TopBar.setWanted(this, false)
        Toast.makeText(this, "Lišta Dash 407 vypnutá, lišta rádia je zpět (zapneš ji v Nastavení)", Toast.LENGTH_LONG).show()
        disableSelf()
    }

    companion object {
        /** Výška lišty v pixelech (rádio 768 × 1024, 1 dp = 1 px). */
        const val HEIGHT = 160
        val running = MutableStateFlow(false)
    }
}

/** Zapnutí a vypnutí lišty. Potřebuje oprávnění WRITE_SECURE_SETTINGS (jednou přes ADB) a Android 10 nebo starší. */
object TopBar {
    private const val PREF = "dash_topbar"
    private const val MERIDIAN = "cz.kuba.meridian/"

    private val _wanted = MutableStateFlow(false)
    val wanted: StateFlow<Boolean> = _wanted
    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error

    @Volatile private var lastRebind = 0L

    fun init(c: Context) {
        val p = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        _wanted.value = p.getBoolean("wanted", false)
        _error.value = p.getString("err", "") ?: ""
    }

    private fun name(c: Context) = "${c.packageName}/${TopBarService::class.java.name}"

    fun hasPermission(c: Context) =
        c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    /** policy_control funguje do Androidu 10. */
    val supported: Boolean get() = Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q

    fun note(c: Context, m: String) {
        _error.value = m
        try { c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("err", m).apply() } catch (e: Exception) { }
    }

    fun setWanted(c: Context, on: Boolean) {
        _wanted.value = on
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("wanted", on).apply()
        if (on) {
            lastRebind = 0L
            enable(c, rebind = true)
        } else disable(c)
    }

    private fun services(c: Context): List<String> =
        (Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .split(':').filter { it.isNotBlank() && it != "null" }

    /**
     * Zapíše službu do seznamu služeb přístupnosti (rádio ho po startu maže) a schová lištu rádia.
     * [rebind]: služba je v seznamu, ale neběží → zapíše seznam znovu, Android ji pak spustí.
     * Lišta Meridianu se vyřadí, aby nebyly dvě lišty přes sebe.
     */
    fun enable(c: Context, rebind: Boolean = false) {
        if (!_wanted.value) return
        if (!supported) { note(c, "tato verze Androidu lištu nepodporuje"); return }
        if (!hasPermission(c)) { note(c, "chybí oprávnění WRITE_SECURE_SETTINGS (jednou přes ADB)"); return }
        try {
            val cr = c.contentResolver
            val me = name(c)
            val list = services(c).filterNot { it.startsWith(MERIDIAN) }
            val has = me in list
            val now = SystemClock.elapsedRealtime()
            if (has && rebind && !TopBarService.running.value && now - lastRebind > 20_000) {
                lastRebind = now
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.filter { it != me }.joinToString(":"))
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.joinToString(":"))
            } else if (!has) {
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (list + me).joinToString(":"))
            } else if (list.size != services(c).size) {
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.joinToString(":"))
            }
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            note(c, "")
        } catch (e: Throwable) {
            note(c, e.message ?: e.javaClass.simpleName)
        }
    }

    fun disable(c: Context) {
        if (!hasPermission(c)) return
        try {
            val me = name(c)
            Settings.Secure.putString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, services(c).filter { it != me }.joinToString(":"))
        } catch (e: Throwable) { }
    }

    /** Opakované zapnutí po startu Dashe: rádio může službu vypnout chvíli po zapnutí. */
    fun ensure(c: Context) {
        if (!_wanted.value) return
        enable(c, rebind = true)
        Handler(Looper.getMainLooper()).postDelayed({ enable(c, rebind = true) }, 8_000)
    }

    fun diagnostics(c: Context): String {
        val on = try { name(c) in services(c) } catch (e: Exception) { false }
        return "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
            (if (supported) "rádio lištu podporuje" else "tato verze Androidu lištu nemá") +
            " · oprávnění z ADB: " + (if (hasPermission(c)) "ano" else "ne") +
            " · služba: " + (if (TopBarService.running.value) "běží" else if (on) "zapsaná, neběží" else "vypnutá")
    }
}

/**
 * Lišta kreslená ručně (768 × 160 px): tmavý panel a šest stejně rozmístěných kulatých tlačítek
 * se stříbrným prstencem a bílou ikonou (připomínky 13. 12. 2026). Nastavení = ozubené kolo.
 */
@SuppressLint("ViewConstructor")
class TopBarView(private val svc: TopBarService) : View(svc) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var pressed = -1
    private var downAt = 0L
    private val r = 43f

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) } // software kvůli stínům (setShadowLayer)

    /** Středy tlačítek: rovnoměrně přes celou šířku. */
    private fun centers(w: Float): FloatArray {
        val left = 30f + r
        val step = (w - 2 * left) / 5f
        return FloatArray(6) { left + it * step }
    }

    private fun drawBg(c: Canvas, w: Float, h: Float) {
        // Pozadí lišty = pozadí aplikace počítané přes celou obrazovku (ScreenBackgroundLayer),
        // takže lišta a plocha navazují bez viditelného přechodu. Mění se spolu se Vzhledem.
        val a = cz.kuba.dash407.data.AppearanceStore.state.value
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val light = cz.kuba.dash407.ui.isLightTheme(a, night)
        val dm = resources.displayMetrics
        val sw = dm.widthPixels.toFloat(); val sh = dm.heightPixels.toFloat()
        val loc = IntArray(2); getLocationOnScreen(loc)
        p.style = Paint.Style.FILL
        c.save()
        c.translate(-loc[0].toFloat(), -loc[1].toFloat())
        val m = if (a.background == cz.kuba.dash407.ui.BG_METAL) metal else null
        if (m != null) {
            val (sc, dx, dy) = cz.kuba.dash407.ui.coverFit(m.width.toFloat(), m.height.toFloat(), sw, sh)
            c.drawBitmap(m, Rect(0, 0, m.width, m.height), RectF(dx, dy, dx + m.width * sc, dy + m.height * sc), p)
            if (light) { p.color = Color.argb(140, 255, 255, 255); c.drawRect(0f, 0f, sw, sh, p) }
        } else {
            val (cols, diagonal) = cz.kuba.dash407.ui.backgroundColors(a.background, a.accent, light)
            p.shader = if (diagonal) LinearGradient(0f, 0f, 900f, 1400f, cols, null, Shader.TileMode.CLAMP)
            else LinearGradient(0f, 0f, 0f, sh, cols, null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, sw, sh, p); p.shader = null
        }
        c.restore()
    }

    private val metal: Bitmap? by lazy { try { BitmapFactory.decodeResource(resources, cz.kuba.dash407.R.drawable.brushed_metal) } catch (e: Throwable) { null } }
    private var watch: kotlinx.coroutines.Job? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // překreslit při změně pozadí nebo motivu
        watch = kotlinx.coroutines.MainScope().launch {
            cz.kuba.dash407.data.AppearanceStore.state.collect { invalidate() }
        }
    }

    override fun onDetachedFromWindow() {
        watch?.cancel(); watch = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cy = (h - 8f) / 2f
        drawBg(c, w, h)
        centers(w).forEachIndexed { i, x ->
            val on = pressed == i
            val s = if (on) 0.94f else 1f
            val rr = r * s
            // stín pod tlačítkem
            p.style = Paint.Style.FILL
            p.setShadowLayer(16f, 0f, 9f, Color.argb(210, 0, 0, 0))
            p.color = Color.rgb(0x10, 0x12, 0x15)
            c.drawCircle(x, cy, rr, p); p.clearShadowLayer()
            // stříbrný prstenec (kartáčovaný kov dokola)
            val silver = intArrayOf(0xFFF7F8FA.toInt(), 0xFF8B929B.toInt(), 0xFFE6E9ED.toInt(), 0xFF5F656D.toInt(), 0xFFEEF0F3.toInt(), 0xFF7C838C.toInt(), 0xFFF7F8FA.toInt())
            p.shader = android.graphics.SweepGradient(x, cy, silver, null)
            c.drawCircle(x, cy, rr, p); p.shader = null
            // tmavý lesklý střed
            p.shader = RadialGradient(x, cy - rr * 0.4f, rr, intArrayOf(if (on) Color.rgb(0x40, 0x46, 0x4E) else Color.rgb(0x30, 0x35, 0x3C), Color.rgb(0x12, 0x14, 0x17), Color.rgb(0x0A, 0x0B, 0x0D)), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(x, cy, rr - 6.5f, p); p.shader = null
            // Barevné piktogramy podle kovové předlohy.
            p.color = intArrayOf(0xFF9BDAC2.toInt(), 0xFFFFE9A0.toInt(), 0xFF9ACAE5.toInt(), 0xFF9ACAE5.toInt(), 0xFFF5B16E.toInt(), 0xFF77D88B.toInt())[i]
            p.setShadowLayer(3f, 0f, 1f, Color.argb(200, 0, 0, 0))
            if (i == 0) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 3.2f
                val colors = intArrayOf(0xFF81DCA7.toInt(), 0xFFFF9DA3.toInt(), 0xFF96C5E7.toInt(), 0xFFFFDD82.toInt())
                var index = 0
                for (dx in intArrayOf(-9, 9)) for (dy in intArrayOf(-9, 9)) {
                    p.color = colors[index++]
                    c.drawRoundRect(x + dx - 6, cy + dy - 6, x + dx + 6, cy + dy + 6, 3f, 3f, p)
                }
            } else if (i == 4) {
                p.style = Paint.Style.FILL
                c.drawPath(gear(x, cy), p)
            } else {
                p.style = Paint.Style.STROKE; p.strokeWidth = 3.4f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                c.drawPath(icon(i, x, cy), p)
            }
            p.clearShadowLayer()
        }
    }

    /** Ozubené kolo: 8 zubů a otvor uprostřed. */
    private fun gear(x: Float, cy: Float): Path {
        val g = Path()
        val teeth = 8
        val ro = 17f; val ri = 13f
        for (k in 0 until teeth * 4) {
            val a = Math.toRadians(k * 360.0 / (teeth * 4) - 90.0 + 360.0 / (teeth * 8))
            val rad = if (k % 4 == 0 || k % 4 == 1) ro else ri
            val px = x + (Math.cos(a) * rad).toFloat(); val py = cy + (Math.sin(a) * rad).toFloat()
            if (k == 0) g.moveTo(px, py) else g.lineTo(px, py)
        }
        g.close()
        g.addCircle(x, cy, 5.5f, Path.Direction.CCW)
        g.fillType = Path.FillType.EVEN_ODD
        return g
    }

    private fun icon(i: Int, x: Float, cy: Float): Path {
        val g = Path()
        when (i) {
            0 -> for (dx in intArrayOf(-9, 9)) for (dy in intArrayOf(-9, 9)) g.addRoundRect(x + dx - 6, cy + dy - 6, x + dx + 6, cy + dy + 6, 3f, 3f, Path.Direction.CW)
            1 -> { g.moveTo(x - 16, cy - 1); g.lineTo(x, cy - 15); g.lineTo(x + 16, cy - 1); g.moveTo(x - 11, cy - 5); g.lineTo(x - 11, cy + 14); g.lineTo(x + 11, cy + 14); g.lineTo(x + 11, cy - 5) }
            2 -> { g.moveTo(x - 12, cy - 13); g.lineTo(x - 12, cy + 13); g.moveTo(x + 13, cy - 13); g.lineTo(x - 5, cy); g.lineTo(x + 13, cy + 13); g.close() }
            3 -> { g.moveTo(x + 12, cy - 13); g.lineTo(x + 12, cy + 13); g.moveTo(x - 13, cy - 13); g.lineTo(x + 5, cy); g.lineTo(x - 13, cy + 13); g.close() }
            4 -> {
                g.addCircle(x, cy, 6f, Path.Direction.CW)
                for (a in 0 until 8) {
                    val t = Math.toRadians(a * 45.0); val cs = Math.cos(t).toFloat(); val sn = Math.sin(t).toFloat()
                    g.moveTo(x + cs * 11, cy + sn * 11); g.lineTo(x + cs * 16, cy + sn * 16)
                }
            }
            5 -> {
                g.moveTo(x - 4, cy - 14); g.lineTo(x - 15, cy - 4); g.lineTo(x - 4, cy + 6); g.moveTo(x - 15, cy - 4); g.lineTo(x + 6, cy - 4)
                g.cubicTo(x + 13, cy - 4, x + 16, cy + 2, x + 16, cy + 6); g.cubicTo(x + 16, cy + 11, x + 12, cy + 15, x + 6, cy + 15); g.lineTo(x - 2, cy + 15)
            }
        }
        return g
    }

    private fun hit(x: Float, y: Float): Int {
        val cy = (height - 8f) / 2f
        centers(width.toFloat()).forEachIndexed { i, bx ->
            val dx = x - bx; val dy = y - cy
            if (dx * dx + dy * dy <= (r + 10) * (r + 10)) return i
        }
        return -1
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressed = hit(e.x, e.y); downAt = e.eventTime; invalidate() }
            MotionEvent.ACTION_UP -> {
                val i = pressed
                pressed = -1
                invalidate()
                if (i >= 0 && i == hit(e.x, e.y)) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    when (i) {
                        0 -> svc.dash("apps")
                        1 -> if (e.eventTime - downAt > 3000) svc.switchOff() else svc.dash("home")
                        2 -> svc.track(false)
                        3 -> svc.track(true)
                        4 -> svc.androidSettings()
                        5 -> svc.back()
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> { pressed = -1; invalidate() }
        }
        return true
    }
}
