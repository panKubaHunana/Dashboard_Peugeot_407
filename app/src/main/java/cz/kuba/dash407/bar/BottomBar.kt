package cz.kuba.dash407.bar

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import cz.kuba.dash407.R
import cz.kuba.dash407.data.AppearanceStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Pozadí lišt Dash 407 = pozadí aplikace počítané přes celou obrazovku (stejný výpočet jako
 * [cz.kuba.dash407.ui.screenBackground]), takže lišta a plocha na sebe navazují bez viditelného přechodu.
 */
object BarBackground {
    fun draw(v: View, c: Canvas, p: Paint) {
        val a = AppearanceStore.state.value
        val night = (v.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val light = cz.kuba.dash407.ui.isLightTheme(a, night)
        // 6.0.3: skutečná velikost displeje – displayMetrics služby je bez lišty rádia (o 170 px nižší),
        // kov pak končil nad spodní lištou a lišta byla průhledná (šedé pozadí okna pod ní).
        val (sw, sh) = cz.kuba.dash407.ui.realScreenSize(v.context)
        val loc = IntArray(2); v.getLocationOnScreen(loc)
        p.style = Paint.Style.FILL
        c.save()
        c.translate(-loc[0].toFloat(), -loc[1].toFloat())
        val metal = if (a.background == cz.kuba.dash407.data.METAL_BACKGROUND) cz.kuba.dash407.ui.MetalBackground.bitmap(v.resources) else null
        if (metal != null) {
            p.shader = null; p.alpha = 255
            c.drawBitmap(metal, null, android.graphics.RectF(0f, 0f, sw, sh), p)
            c.restore()
            return
        }
        val (cols, diagonal) = cz.kuba.dash407.ui.backgroundColors(a.background, a.accent, light)
        p.shader = if (diagonal) LinearGradient(0f, 0f, 900f, 1400f, cols, null, Shader.TileMode.CLAMP)
        else LinearGradient(0f, 0f, 0f, sh, cols, null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, sw, sh, p); p.shader = null
        c.restore()
    }
}

/**
 * 5.3: spodní lišta Dash 407 (768 × 170 px). Leží přesně na místě lišty rádia s klimatizací
 * a překrývá ji. 3.0.4: hlasitost +/− a pět velkých tlačítek mají funkci (YouTube Music, Mapy.com,
 * Auto a signály, Claude, Tankování); šest tlačítek klimatizace je zatím jen obrázek.
 * Dotyk se vždy zachytí, aby neprošel na lištu rádia pod ní.
 * Obrázek res/drawable-nodpi/spodni_lista.png je stejný jako v náhledu v Sandboxu.
 */
@SuppressLint("ViewConstructor")
class BottomBarView(private val svc: TopBarService) : View(svc) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var pressed = -1
    private var watch: Job? = null
    private val art: Bitmap? by lazy {
        try {
            BitmapFactory.decodeResource(resources, R.drawable.spodni_lista, BitmapFactory.Options().apply { inScaled = false })
        } catch (e: Throwable) { null }
    }

    /** Tlačítka v jednotkách lišty 768 × 170: střed x, střed y, šířka, výška, kulaté. */
    private class Key(val cx: Float, val cy: Float, val w: Float, val h: Float, val round: Boolean = false)

    private val keys = listOf(
        // 3.0.4: tlačítka jsou kulatá s chromovým rámečkem (spodni_lista.png podle Kubovy předlohy).
        Key(80f, 39f, 66f, 66f, true), Key(80f, 118f, 66f, 66f, true),
        Key(243f, 28f, 58f, 40f), Key(318.8f, 28f, 58f, 40f), Key(394.6f, 28f, 58f, 40f),
        Key(470.4f, 28f, 58f, 40f), Key(546.2f, 28f, 58f, 40f), Key(622f, 28f, 58f, 40f),
        Key(190f, 101f, 88f, 88f, true), Key(303f, 101f, 88f, 88f, true), Key(416f, 101f, 88f, 88f, true),
        Key(529f, 101f, 88f, 88f, true), Key(642f, 101f, 88f, 88f, true)
    )

    init { setLayerType(LAYER_TYPE_HARDWARE, null) }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        watch = MainScope().launch { AppearanceStore.state.collect { invalidate() } }
    }

    override fun onDetachedFromWindow() {
        watch?.cancel(); watch = null
        super.onDetachedFromWindow()
    }

    private fun unit() = width / 768f

    override fun onDraw(c: Canvas) {
        BarBackground.draw(this, c, p)
        art?.let { c.drawBitmap(it, null, RectF(0f, 0f, width.toFloat(), 170f * unit()), p) }
        if (pressed >= 0) {
            val k = keys[pressed]; val u = unit()
            p.style = Paint.Style.FILL; p.color = Color.argb(46, 255, 255, 255)
            val r = RectF((k.cx - k.w / 2) * u, (k.cy - k.h / 2) * u, (k.cx + k.w / 2) * u, (k.cy + k.h / 2) * u)
            val rad = if (k.round) r.width() / 2 else 16f * u
            c.drawRoundRect(r, rad, rad, p)
        }
    }

    private fun hit(x: Float, y: Float): Int {
        val u = unit()
        keys.forEachIndexed { i, k ->
            if (Math.abs(x / u - k.cx) <= k.w / 2 && Math.abs(y / u - k.cy) <= k.h / 2) return i
        }
        return -1
    }

    /** Funkce tlačítek (pořadí jako [keys]). Klimatizace (2–7) zatím nic nedělá. */
    private fun action(i: Int) {
        when (i) {
            0 -> svc.volume(true)
            1 -> svc.volume(false)
            // 6.0.3: klimatizace zatím nejde ovládat – aspoň říct proč, místo tichého klepnutí.
            in 2..7 -> android.widget.Toast.makeText(svc, "Klimatizaci zatím Dash 407 neovládá – zjišťujeme, co posílá CAN box", android.widget.Toast.LENGTH_SHORT).show()
            8 -> svc.app(cz.kuba.dash407.data.Prefs.YT_MUSIC, "YouTube Music")
            9 -> cz.kuba.dash407.nav.Mapy.openApp(svc)
            10 -> svc.dash("car")
            11 -> svc.app(CLAUDE, "Claude", "https://claude.ai/new")
            12 -> svc.dash("fuel")
        }
    }

    private companion object { const val CLAUDE = "com.anthropic.claude" }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressed = hit(e.x, e.y); invalidate() }
            MotionEvent.ACTION_UP -> {
                val k = pressed; pressed = -1; invalidate()
                if (k >= 0 && hit(e.x, e.y) == k) action(k)
            }
            MotionEvent.ACTION_CANCEL -> { pressed = -1; invalidate() }
        }
        return true // dotyk nesmí projít na lištu rádia pod námi
    }
}
