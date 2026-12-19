package cz.kuba.dash407.bar

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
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
 * [cz.kuba.dash407.ui.ScreenBackgroundLayer]), takže lišta a plocha na sebe navazují bez viditelného přechodu.
 */
object BarBackground {
    fun draw(v: View, c: Canvas, p: Paint, metal: Bitmap?) {
        val a = AppearanceStore.state.value
        val night = (v.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val light = cz.kuba.dash407.ui.isLightTheme(a, night)
        val dm = v.resources.displayMetrics
        val sw = dm.widthPixels.toFloat(); val sh = dm.heightPixels.toFloat()
        val loc = IntArray(2); v.getLocationOnScreen(loc)
        p.style = Paint.Style.FILL
        c.save()
        c.translate(-loc[0].toFloat(), -loc[1].toFloat())
        if (a.background == cz.kuba.dash407.ui.BG_METAL && metal != null) {
            val (sc, dx, dy) = cz.kuba.dash407.ui.coverFit(metal.width.toFloat(), metal.height.toFloat(), sw, sh)
            c.drawBitmap(metal, Rect(0, 0, metal.width, metal.height), RectF(dx, dy, dx + metal.width * sc, dy + metal.height * sc), p)
            if (light) { p.color = Color.argb(140, 255, 255, 255); c.drawRect(0f, 0f, sw, sh, p) }
        } else {
            val (cols, diagonal) = cz.kuba.dash407.ui.backgroundColors(a.background, a.accent, light)
            p.shader = if (diagonal) LinearGradient(0f, 0f, 900f, 1400f, cols, null, Shader.TileMode.CLAMP)
            else LinearGradient(0f, 0f, 0f, sh, cols, null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, sw, sh, p); p.shader = null
        }
        c.restore()
    }
}

/**
 * 5.3: spodní lišta Dash 407 (768 × 170 px). Leží přesně na místě lišty rádia s klimatizací
 * a překrývá ji. Tlačítka (hlasitost, šest tlačítek klimatizace, pět velkých ikon) jsou zatím jen obrázek:
 * žádné z nich nemá přiřazenou funkci, dotyk se jen zachytí, aby neprošel na lištu rádia pod ní.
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

    private val metal: Bitmap? by lazy { try { BitmapFactory.decodeResource(resources, R.drawable.brushed_metal) } catch (e: Throwable) { null } }

    /** Tlačítka v jednotkách lišty 768 × 170: střed x, střed y, šířka, výška, kulaté. */
    private class Key(val cx: Float, val cy: Float, val w: Float, val h: Float, val round: Boolean = false)

    private val keys = listOf(
        Key(80f, 39f, 62f, 62f, true), Key(80f, 116f, 60f, 60f, true),
        Key(243f, 28f, 58f, 40f), Key(318.8f, 28f, 58f, 40f), Key(394.6f, 28f, 58f, 40f),
        Key(470.4f, 28f, 58f, 40f), Key(546.2f, 28f, 58f, 40f), Key(622f, 28f, 58f, 40f),
        Key(190f, 99f, 77f, 77f), Key(303f, 99f, 77f, 77f), Key(416f, 99f, 77f, 77f),
        Key(529f, 99f, 77f, 77f), Key(642f, 99f, 77f, 77f)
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
        BarBackground.draw(this, c, p, metal)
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

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressed = hit(e.x, e.y); invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { pressed = -1; invalidate() }
        }
        return true // dotyk nesmí projít na lištu rádia pod námi
    }
}
