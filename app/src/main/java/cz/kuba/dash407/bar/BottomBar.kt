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
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import cz.kuba.dash407.R
import cz.kuba.dash407.data.AppearanceStore
import cz.kuba.dash407.data.Weather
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
 * a překrývá ji. 6.8 podle Kubovy předlohy: hlasitost po obou stranách, uprostřed hodiny a počasí,
 * nahoře devět ukazatelů klimatizace, pod krajními skupinami nastavené teploty.
 * Dotyk se vždy zachytí, aby neprošel na lištu rádia pod ní.
 * Obrázky spodni_lista.png a spodni_lista_ikony.png jsou stejné jako v náhledu v Sandboxu,
 * vyrábí je tools/spodni-lista.js v jeho repozitáři.
 */
@SuppressLint("ViewConstructor")
class BottomBarView(private val svc: TopBarService) : View(svc) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var pressed = -1
    private var watch: Job? = null
    private val art: Bitmap? by lazy { image(R.drawable.spodni_lista) }
    private val icons: Bitmap? by lazy { image(R.drawable.spodni_lista_ikony) }
    private val bold by lazy { font(R.font.carlito_bold, Typeface.DEFAULT_BOLD) }
    private val regular by lazy { font(R.font.carlito_regular, Typeface.DEFAULT) }
    private var shownTime = ""

    private fun image(id: Int): Bitmap? = try {
        BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })
    } catch (e: Throwable) { null }

    private fun font(id: Int, spare: Typeface): Typeface = try { resources.getFont(id) } catch (e: Exception) { spare }

    /** Tlačítka v jednotkách lišty 768 × 170: střed x, střed y, šířka a výška dotyku, kulaté. */
    private class Key(val cx: Float, val cy: Float, val w: Float, val h: Float, val round: Boolean = false)

    // Osy: skupiny ukazatelů a teploty 173 / 384 / 595, mezera ve skupině 6, hlasitost zrcadlově u krajů.
    private val keys = listOf(
        // Hlasitost + a − vlevo, + a − vpravo (sudé = zesílit). Dotyk je větší než obrázek, ať se dá trefit za jízdy.
        Key(44f, 43f, 88f, 84f, true), Key(44f, 127f, 88f, 84f, true),
        Key(724f, 43f, 88f, 84f, true), Key(724f, 127f, 88f, 84f, true)
    ) + listOf(144f, 202f, 297f, 355f, 413f, 471f, 537f, 595f, 653f).map { Key(it, 32f, 52f, 38f) }

    init { setLayerType(LAYER_TYPE_HARDWARE, null) }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        watch = MainScope().launch {
            launch { cz.kuba.dash407.car.ClimateLink.state.collect { invalidate() } }
            launch { Weather.state.collect { invalidate() } }
            AppearanceStore.state.collect { invalidate() }
        }
        Weather.acquire()
        post(clock)
    }

    /** Překreslí lištu, jen když se změní minuta (i když si rádio čas po startu srovná). */
    private val clock = object : Runnable {
        override fun run() {
            if (timeNow() != shownTime) invalidate()
            postDelayed(this, 1000)
        }
    }

    private fun timeNow(): String = java.time.LocalTime.now().let { String.format(java.util.Locale.US, "%d:%02d", it.hour, it.minute) }

    override fun onDetachedFromWindow() {
        watch?.cancel(); watch = null
        removeCallbacks(repeat); removeCallbacks(clock)
        Weather.release()
        super.onDetachedFromWindow()
    }

    private fun unit() = width / 768f

    override fun onDraw(c: Canvas) {
        BarBackground.draw(this, c, p)
        art?.let { c.drawBitmap(it, null, RectF(0f, 0f, width.toFloat(), 170f * unit()), p) }
        drawClimate(c, cz.kuba.dash407.car.ClimateLink.state.value)
        drawClock(c)
        if (pressed >= 0) {
            val k = keys[pressed]; val u = unit()
            p.shader = null; p.style = Paint.Style.FILL; p.color = Color.argb(46, 255, 255, 255)
            // Obrázky hlasitosti mají střed 52 a 118.
            if (k.round) c.drawCircle(k.cx * u, (if (volumeUp(pressed)) 52f else 118f) * u, 27.4f * u, p)
            else c.drawRoundRect(RectF((k.cx - k.w / 2) * u, (k.cy - k.h / 2) * u, (k.cx + k.w / 2) * u, (k.cy + k.h / 2) * u), 6f * u, 6f * u, p)
        }
    }

    /** Políčko [col], [row] z mřížky 52 × 38 (obrázek je 3×) se středem v [cx], [cy]. */
    private fun icon(c: Canvas, col: Int, row: Int, cx: Float, cy: Float) {
        val u = unit(); val b = icons ?: return
        p.shader = null; p.alpha = 255
        c.drawBitmap(
            b, Rect(col * 156, row * 114, (col + 1) * 156, (row + 1) * 114),
            RectF((cx - 26) * u, (cy - 19) * u, (cx + 26) * u, (cy + 19) * u), p
        )
    }

    /** 6.8: vypnutý ukazatel je bílý, zapnutý má zelené části podle předlohy. Bez údajů z auta je vše bílé a teploty chybí. */
    private fun drawClimate(c: Canvas, s: cz.kuba.dash407.car.Climate?) {
        ClimateIcons.cells(s).forEachIndexed { i, (col, row) -> keys[FIRST_ICON + i].let { icon(c, col, row, it.cx, it.cy) } }
        temperature(c, s?.left, 173f)
        temperature(c, s?.right, 595f)
    }

    private fun temperature(c: Canvas, text: String?, cx: Float) {
        if (text == null) return
        val u = unit()
        p.shader = null; p.typeface = bold; p.textAlign = Paint.Align.CENTER
        // Půlstupně („23,5°“) jsou delší, proto o něco menší, aby nesahaly k hodinám.
        p.textSize = (if (text.length > 4) 44f else 52f) * u
        val y = 107f * u
        p.style = Paint.Style.STROKE; p.strokeJoin = Paint.Join.ROUND; p.strokeWidth = 2f * u; p.color = Color.rgb(0xC4, 0xC4, 0xCA)
        c.drawText(text, cx * u, y, p)
        p.style = Paint.Style.FILL; p.color = if (ClimateIcons.cold(text)) Color.rgb(0x0D, 0x66, 0x98) else Color.rgb(0x88, 0x0F, 0x10)
        c.drawText(text, cx * u, y, p)
    }

    private fun drawClock(c: Canvas) {
        val u = unit()
        shownTime = timeNow()
        p.shader = null; p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 68f * u; p.color = Color.rgb(0xE9, 0xEA, 0xEE)
        c.drawText(shownTime, 384f * u, 113f * u, p)
        // Počasí na jednom řádku, celé vystředěné pod hodinami.
        val w = Weather.state.value
        val t = w.tempC ?: return
        val degrees = "${Math.round(t)}°"
        val words = if (w.code == 0 && w.isDay) "slunečno" else Weather.describe(w.code).lowercase()
        p.typeface = regular; p.textAlign = Paint.Align.LEFT; p.color = Color.WHITE
        p.textSize = 34f * u; val dw = p.measureText(degrees)
        p.textSize = 19f * u; val ww = p.measureText(words)
        val sign = 36f * u; val gap = 6f * u
        var x = 384f * u - (dw + ww + sign + 2 * gap) / 2
        p.textSize = 34f * u; c.drawText(degrees, x, 152f * u, p)
        x += dw + gap
        icon(c, ClimateIcons.weather(w.code, w.isDay), 3, (x + sign / 2) / u, 141f)
        p.color = Color.WHITE; p.textSize = 19f * u; c.drawText(words, x + sign + gap, 147f * u, p)
    }

    /** 6.0.4: při držení se hlasitost mění dál, jako na tlačítkách rádia. */
    private val repeat = object : Runnable {
        override fun run() {
            if (pressed !in 0 until FIRST_ICON) return
            svc.volume(volumeUp(pressed))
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

    private fun volumeUp(i: Int) = i % 2 == 0

    /** Hlasitost reaguje už při stisku (viz [repeat]); klimatizace jen ukazuje stav, tak aspoň říct proč. */
    private fun action(i: Int) {
        if (i >= FIRST_ICON) android.widget.Toast.makeText(svc, "Klimatizaci Dash 407 neovládá, jen ukazuje, co je zapnuté", android.widget.Toast.LENGTH_SHORT).show()
    }

    private companion object { const val FIRST_ICON = 4 }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = hit(e.x, e.y); invalidate()
                removeCallbacks(repeat)
                if (pressed in 0 until FIRST_ICON) {
                    svc.volume(volumeUp(pressed))
                    postDelayed(repeat, 500)
                }
            }
            MotionEvent.ACTION_MOVE -> if (pressed in 0 until FIRST_ICON && hit(e.x, e.y) != pressed) {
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

/** Které políčko obrázku spodni_lista_ikony.png patří ke kterému stavu (stejně jako v Sandboxu, js/lista.js). */
internal object ClimateIcons {
    /** Devět ukazatelů zleva: A/C, ventilátor, okno, hlava + tělo, nohy, kombinace, okno P, okno Z, cirkulace. */
    fun cells(s: cz.kuba.dash407.car.Climate?): List<Pair<Int, Int>> {
        fun on(v: Boolean?) = if (v == true) 1 else 0
        val up = s?.airUp == true; val face = s?.airFace == true; val down = s?.airDown == true
        // Jakákoli kombinace směrů (i tělo + nohy) = jen čtvrtá ikona, tak to chce Kuba.
        val mix = listOf(up, face, down).count { it } > 1
        // Rádio hlásí 0–15, auta mívají 7 nebo 8 stupňů; ikona má čtyři dílky.
        val fan = (((s?.fan ?: 0) + 1) / 2).coerceAtMost(4)
        return listOf(
            0 to on(s?.ac),
            if (fan >= 2) fan - 2 to 2 else 8 to fan,
            1 to on(up && !mix), 2 to on(face && !mix), 3 to on(down && !mix), 4 to on(mix),
            5 to on(s?.frontDefrost), 6 to on(s?.rearDefrost),
            if (s?.inside == true) 3 to 2 else 7 to on(s?.outside)
        )
    }

    /** Do 20,5° a LO modře, od 21° a HI červeně. */
    fun cold(text: String): Boolean =
        text == "LO" || (text.removeSuffix("°").replace(',', '.').toFloatOrNull()?.let { it < 21f } ?: false)

    /** Sloupec v řádku počasí. */
    fun weather(code: Int?, day: Boolean): Int = when (code) {
        0, 1 -> if (day) 0 else 1
        2 -> if (day) 2 else 3
        45, 48 -> 5
        71, 73, 75, 77, 85, 86 -> 7
        95, 96, 99 -> 8
        in 51..82 -> 6
        else -> 4
    }
}
