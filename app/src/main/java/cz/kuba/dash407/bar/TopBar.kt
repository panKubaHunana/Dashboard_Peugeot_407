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

    override fun onServiceConnected() {
        super.onServiceConnected()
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
 * Lišta kreslená ručně (768 × 160 px): pozadí z kartáčovaného kovu a šest kulatých tlačítek
 * s barevným svítícím prstencem (fialová, šedá, růžová, růžová, tyrkysová, modrá).
 */
@SuppressLint("ViewConstructor")
class TopBarView(private val svc: TopBarService) : View(svc) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var pressed = -1
    private var downAt = 0L
    private val metal: Bitmap? = try { BitmapFactory.decodeResource(resources, R.drawable.brushed_metal) } catch (e: Throwable) { null }
    private val rings = intArrayOf(0xFFA86BFF.toInt(), 0xFFAAB2BC.toInt(), 0xFFFF3D6E.toInt(), 0xFFFF3D6E.toInt(), 0xFF21D1B0.toInt(), 0xFF3D8BFF.toInt())
    private val r = 48f

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) } // software kvůli záři (setShadowLayer)

    /** Středy tlačítek: 4 vlevo, 2 vpravo jako na Kubově obrázku. */
    private fun centers(w: Float): FloatArray {
        val step = 120f
        val left = 70f
        return floatArrayOf(left, left + step, left + 2 * step, left + 3 * step, w - 70f - step, w - 70f)
    }

    private fun drawBg(c: Canvas, w: Float, h: Float) {
        p.style = Paint.Style.FILL
        c.drawColor(Color.rgb(0x0B, 0x0E, 0x12))
        val panel = RectF(10f, 0f, w - 10f, h - 8f)
        val path = Path().apply { addRoundRect(panel, floatArrayOf(0f, 0f, 0f, 0f, 30f, 30f, 30f, 30f), Path.Direction.CW) }
        c.save()
        c.clipPath(path)
        val m = metal
        if (m != null) {
            // Horní část tapety přes celou šířku panelu.
            val srcH = (m.width * panel.height() / panel.width()).toInt().coerceAtMost(m.height)
            c.drawBitmap(m, Rect(0, 0, m.width, srcH), panel, p)
        } else {
            p.shader = LinearGradient(0f, 0f, 0f, h, Color.rgb(0x3A, 0x42, 0x4C), Color.rgb(0x1A, 0x1F, 0x25), Shader.TileMode.CLAMP)
            c.drawRect(panel, p); p.shader = null
        }
        // Ztmavení dolů a lesk nahoře.
        p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(Color.argb(40, 255, 255, 255), Color.argb(30, 0, 0, 0), Color.argb(120, 0, 0, 0)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(panel, p); p.shader = null
        c.restore()
        // Jemný světlý lem panelu.
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f; p.color = Color.argb(60, 255, 255, 255)
        c.drawPath(path, p)
        p.style = Paint.Style.FILL
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cy = (h - 8f) / 2f
        drawBg(c, w, h)
        centers(w).forEachIndexed { i, x ->
            val on = pressed == i
            val col = rings[i]
            // stín pod tlačítkem
            p.style = Paint.Style.FILL
            p.setShadowLayer(14f, 0f, 7f, Color.argb(200, 0, 0, 0))
            p.color = Color.rgb(0x0C, 0x0F, 0x13)
            c.drawCircle(x, cy, r + 4f, p); p.clearShadowLayer()
            // barevný prstenec se září
            p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = col
            p.setShadowLayer(if (on) 22f else 14f, 0f, 0f, (col and 0x00FFFFFF) or ((if (on) 230 else 160) shl 24))
            c.drawCircle(x, cy, r - 2f, p); p.clearShadowLayer()
            // tmavý lesklý střed
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(x, cy - r * 0.35f, r, intArrayOf(if (on) Color.rgb(0x3A, 0x41, 0x4B) else Color.rgb(0x2A, 0x30, 0x38), Color.rgb(0x11, 0x15, 0x1A), Color.rgb(0x07, 0x09, 0x0C)), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(x, cy, r - 6f, p); p.shader = null
            // barevná ikona
            p.style = Paint.Style.STROKE; p.strokeWidth = 3.6f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            p.color = col; p.setShadowLayer(6f, 0f, 0f, (col and 0x00FFFFFF) or (150 shl 24))
            c.drawPath(icon(i, x, cy), p); p.clearShadowLayer()
        }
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
