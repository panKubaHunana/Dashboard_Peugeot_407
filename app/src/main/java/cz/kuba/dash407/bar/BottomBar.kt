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
 * Auto a signály, Claude, Tankování); devět ukazatelů klimatizace je zatím jen obrázek.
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
        // 6.0.6: hlasitost je vpravo, ostatní tlačítka se posunula doleva.
        Key(688f, 39f, 66f, 66f, true), Key(688f, 118f, 66f, 66f, true),
        // 6.7: devět ukazatelů klimatizace – A/C, nohy, tělo + nohy, tělo, čelní sklo, zadní sklo,
        // vnitřní cirkulace, venkovní vzduch, ventilátor.
        Key(108f, 28f, 48f, 40f), Key(164.75f, 28f, 48f, 40f), Key(221.5f, 28f, 48f, 40f),
        Key(278.25f, 28f, 48f, 40f), Key(335f, 28f, 48f, 40f), Key(391.75f, 28f, 48f, 40f),
        Key(448.5f, 28f, 48f, 40f), Key(505.25f, 28f, 48f, 40f), Key(562f, 28f, 48f, 40f),
        Key(126f, 101f, 88f, 88f, true), Key(239f, 101f, 88f, 88f, true), Key(352f, 101f, 88f, 88f, true),
        Key(465f, 101f, 88f, 88f, true), Key(578f, 101f, 88f, 88f, true)
    )

    init { setLayerType(LAYER_TYPE_HARDWARE, null) }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        watch = MainScope().launch {
            launch { cz.kuba.dash407.car.ClimateLink.state.collect { invalidate() } }
            AppearanceStore.state.collect { invalidate() }
        }
    }

    override fun onDetachedFromWindow() {
        watch?.cancel(); watch = null
        removeCallbacks(repeat)
        super.onDetachedFromWindow()
    }

    private fun unit() = width / 768f

    override fun onDraw(c: Canvas) {
        BarBackground.draw(this, c, p)
        art?.let { c.drawBitmap(it, null, RectF(0f, 0f, width.toFloat(), 170f * unit()), p) }
        cz.kuba.dash407.car.ClimateLink.state.value?.let { drawClimate(c, it) }
        if (pressed >= 0) {
            val k = keys[pressed]; val u = unit()
            p.style = Paint.Style.FILL; p.color = Color.argb(46, 255, 255, 255)
            val r = RectF((k.cx - k.w / 2) * u, (k.cy - k.h / 2) * u, (k.cx + k.w / 2) * u, (k.cy + k.h / 2) * u)
            val rad = if (k.round) r.width() / 2 else 16f * u
            c.drawRoundRect(r, rad, rad, p)
        }
    }

    /**
     * 6.0.4: co je v autě zapnuté, má zelený rámeček, ventilátor k tomu číslo stupně.
     */
    private fun drawClimate(c: Canvas, s: cz.kuba.dash407.car.Climate) {
        val u = unit()
        fun light(i: Int, on: Boolean, label: String = "") {
            if (!on) return
            val k = keys[i]
            val r = RectF((k.cx - k.w / 2) * u, (k.cy - k.h / 2) * u, (k.cx + k.w / 2) * u, (k.cy + k.h / 2) * u)
            p.shader = null
            p.style = Paint.Style.FILL; p.color = Color.argb(50, 0x3D, 0xE0, 0x6A)
            c.drawRoundRect(r, 8f * u, 8f * u, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f * u; p.color = Color.rgb(0x3D, 0xE0, 0x6A)
            c.drawRoundRect(r, 8f * u, 8f * u, p)
            p.style = Paint.Style.FILL
            if (label.isNotEmpty()) {
                p.textSize = 12f * u; p.typeface = android.graphics.Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
                val w = maxOf(17f * u, p.measureText(label) + 8f * u)
                val tag = RectF(r.right + 6f * u - w, r.top - 5f * u, r.right + 6f * u, r.top + 12f * u)
                c.drawRoundRect(tag, 8.5f * u, 8.5f * u, p)
                p.color = Color.BLACK
                c.drawText(label, tag.centerX(), tag.centerY() + 4.3f * u, p)
            }
        }
        light(2, s.ac)
        light(3, s.airDown && !s.airFace)
        light(4, s.airDown && s.airFace)
        light(5, s.airFace && !s.airDown)
        light(6, s.frontDefrost)
        light(7, s.rearDefrost)
        light(8, s.inside)
        light(9, s.outside)
        light(10, s.fan > 0, s.fan.toString())
        // 6.0.5: nastavená teplota – vlevo vedle A/C, vpravo vedle ventilátoru.
        fun temperature(text: String?, cx: Float) {
            if (text == null) return
            p.shader = null; p.style = Paint.Style.FILL; p.color = Color.WHITE
            p.textSize = 22f * u; p.typeface = android.graphics.Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
            c.drawText(text, cx * u, 36.5f * u, p)
        }
        temperature(s.left, 46f)
        temperature(s.right, 620f)
    }

    /** 6.0.4: při držení se hlasitost mění dál, jako na tlačítkách rádia. */
    private val repeat = object : Runnable {
        override fun run() {
            if (pressed != 0 && pressed != 1) return
            svc.volume(pressed == 0)
            postDelayed(this, 200)
        }
    }

    private fun hit(x: Float, y: Float): Int {
        val u = unit()
        keys.forEachIndexed { i, k ->
            if (Math.abs(x / u - k.cx) <= k.w / 2 && Math.abs(y / u - k.cy) <= k.h / 2) return i
        }
        return -1
    }

    /** Funkce tlačítek (pořadí jako [keys]). Klimatizace (2–10) zatím nic nedělá. */
    private fun action(i: Int) {
        when (i) {
            0, 1 -> Unit // hlasitost reaguje už při stisku (viz repeat)
            // 6.0.3: klimatizace zatím nejde ovládat – aspoň říct proč, místo tichého klepnutí.
            in 2..10 -> android.widget.Toast.makeText(svc, "Klimatizaci Dash 407 neovládá, zeleně jen ukazuje, co je zapnuté", android.widget.Toast.LENGTH_SHORT).show()
            11 -> svc.app(cz.kuba.dash407.data.Prefs.YT_MUSIC, "YouTube Music")
            12 -> cz.kuba.dash407.nav.Mapy.openApp(svc)
            13 -> svc.dash("car")
            14 -> svc.app(CLAUDE, "Claude", "https://claude.ai/new")
            15 -> svc.dash("fuel")
        }
    }

    private companion object { const val CLAUDE = "com.anthropic.claude" }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = hit(e.x, e.y); invalidate()
                removeCallbacks(repeat)
                if (pressed == 0 || pressed == 1) {
                    svc.volume(pressed == 0)
                    postDelayed(repeat, 500)
                }
            }
            MotionEvent.ACTION_MOVE -> if ((pressed == 0 || pressed == 1) && hit(e.x, e.y) != pressed) {
                pressed = -1; removeCallbacks(repeat); invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val k = pressed; pressed = -1; removeCallbacks(repeat); invalidate()
                if (k >= 0 && hit(e.x, e.y) == k) action(k)
            }
            MotionEvent.ACTION_CANCEL -> { pressed = -1; removeCallbacks(repeat); invalidate() }
        }
        return true // dotyk nesmí projít na lištu rádia pod námi
    }
}
