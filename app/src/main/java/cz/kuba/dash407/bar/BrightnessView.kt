package cz.kuba.dash407.bar

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import cz.kuba.dash407.data.Brightness
import kotlin.math.abs

/**
 * 6.0.9: panel jasu, který vyjede po tahu prstem dolů z horní lišty Dash 407 – nad jakoukoli aplikací.
 * Posuvník, − a + po 5 %. Zavře se tahem nahoru, klepnutím mimo nebo sám po chvíli bez doteku.
 */
@SuppressLint("ViewConstructor")
class BrightnessView(context: Context, private val onClose: () -> Unit) : View(context) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val box = RectF()
    private var allowed = Brightness.canWrite(context)
    private var percent = Brightness.percent(context)
    private var failed = false

    private enum class Zone { MINUS, PLUS, SLIDER, ALLOW, NONE }
    private var zone = Zone.NONE
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var openedAt = 0L
    private val close = Runnable { onClose() }

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) } // software kvůli stínům, stejně jako lišty

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        openedAt = SystemClock.uptimeMillis()
        rest()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(close)
        super.onDetachedFromWindow()
    }

    /** Odpočet do samočinného zavření běží znovu od posledního doteku. */
    private fun rest() {
        removeCallbacks(close)
        postDelayed(close, if (allowed) IDLE_MS else 2 * IDLE_MS)
    }

    private fun minusX() = (SIDE + 14 + R) * d
    private fun plusX() = width - minusX()
    private fun trackLeft() = minusX() + (R + 34) * d
    private fun trackRight() = plusX() - (R + 34) * d
    private fun mid() = (4 + (HEIGHT - 14) / 2f) * d
    private fun trackY() = mid() + 24 * d

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (HEIGHT * d).toInt())

    override fun onDraw(c: Canvas) {
        val t = ((SystemClock.uptimeMillis() - openedAt) / SLIDE_MS).coerceIn(0f, 1f)
        c.save()
        c.translate(0f, -height * (1 - t) * (1 - t))
        box.set(SIDE * d, 4 * d, width - SIDE * d, height - 10 * d)
        val round = 26 * d
        p.style = Paint.Style.FILL
        p.color = Color.rgb(0x14, 0x17, 0x1B)
        p.setShadowLayer(8 * d, 0f, 4 * d, Color.argb(200, 0, 0, 0))
        c.drawRoundRect(box, round, round, p); p.clearShadowLayer()
        p.shader = LinearGradient(0f, box.top, 0f, box.bottom, Color.rgb(0x2C, 0x31, 0x38), Color.rgb(0x10, 0x12, 0x15), Shader.TileMode.CLAMP)
        c.drawRoundRect(box, round, round, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d; p.color = Color.rgb(0x8B, 0x92, 0x9B)
        c.drawRoundRect(box, round, round, p)
        if (allowed) slider(c) else permission(c)
        c.restore()
        if (t < 1f) postInvalidateOnAnimation()
    }

    private fun slider(c: Canvas) {
        button(c, minusX(), Zone.MINUS); button(c, plusX(), Zone.PLUS)
        val l = trackLeft(); val r = trackRight(); val y = trackY()
        text.textSize = 26 * d; text.color = if (failed) YELLOW else Color.rgb(0xD0, 0xD5, 0xDB); text.textAlign = Paint.Align.LEFT
        c.drawText(if (failed) "Jas se nepodařilo změnit" else "Jas obrazovky", l, mid() - 18 * d, text)
        text.textSize = 32 * d; text.color = Color.WHITE; text.textAlign = Paint.Align.RIGHT
        c.drawText("$percent %", r, mid() - 18 * d, text)

        val h = 9 * d; val x = l + (r - l) * percent / 100f
        p.style = Paint.Style.FILL; p.color = Color.rgb(0x07, 0x08, 0x0A)
        c.drawRoundRect(l - h, y - h, r + h, y + h, h, h, p)
        p.shader = LinearGradient(l, 0f, r, 0f, Color.rgb(0x7A, 0x66, 0x2A), YELLOW, Shader.TileMode.CLAMP)
        c.drawRoundRect(l - h, y - h, x + h, y + h, h, h, p); p.shader = null
        disc(c, x, y, (if (dragging) 25 else 22) * d, false)
        p.color = YELLOW; c.drawCircle(x, y, 7 * d, p)
    }

    private fun permission(c: Canvas) {
        val l = 34 * d; val m = mid()
        text.textAlign = Paint.Align.LEFT
        text.textSize = 28 * d; text.color = Color.WHITE
        c.drawText("Jas zatím není povolený", l, m - 8 * d, text)
        text.textSize = 21 * d; text.color = Color.rgb(0xD0, 0xD5, 0xDB)
        c.drawText("V Androidu jednou zapni „Změna nastavení“", l, m + 26 * d, text)
        val b = allowBox()
        p.style = Paint.Style.FILL; p.color = if (zone == Zone.ALLOW) Color.rgb(0xC9, 0xAE, 0x55) else YELLOW
        c.drawRoundRect(b, b.height() / 2, b.height() / 2, p)
        text.textSize = 26 * d; text.color = Color.rgb(0x14, 0x17, 0x1B); text.textAlign = Paint.Align.CENTER
        c.drawText("Povolit", b.centerX(), b.centerY() - (text.ascent() + text.descent()) / 2, text)
    }

    private fun allowBox() = RectF(width - 190 * d, mid() - 36 * d, width - 30 * d, mid() + 36 * d)

    /** Sluníčko: malé = ubrat, velké = přidat. */
    private fun button(c: Canvas, x: Float, z: Zone) {
        val y = mid()
        disc(c, x, y, R * d * (if (zone == z) 0.94f else 1f), zone == z)
        val k = (if (z == Zone.PLUS) 1f else 0.68f) * d
        p.style = Paint.Style.FILL; p.color = YELLOW
        c.drawCircle(x, y, 9 * k, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3.6f * k; p.strokeCap = Paint.Cap.ROUND
        for (a in 0 until 8) {
            val t = Math.toRadians(a * 45.0); val cs = Math.cos(t).toFloat(); val sn = Math.sin(t).toFloat()
            c.drawLine(x + cs * 15 * k, y + sn * 15 * k, x + cs * 21 * k, y + sn * 21 * k, p)
        }
    }

    /** Lesklé kolečko se stříbrným prstencem jako tlačítka lišt. */
    private fun disc(c: Canvas, x: Float, y: Float, r: Float, on: Boolean) {
        p.style = Paint.Style.FILL
        p.shader = SweepGradient(x, y, SILVER, null)
        c.drawCircle(x, y, r, p)
        p.shader = RadialGradient(x, y - r * 0.5f, r * 1.4f, if (on) Color.rgb(0x40, 0x46, 0x4E) else Color.rgb(0x30, 0x35, 0x3C), Color.rgb(0x0A, 0x0B, 0x0D), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r - 4 * d, p)
        p.shader = null
    }

    private fun hit(x: Float, y: Float): Zone = when {
        !allowed -> if (allowBox().contains(x, y)) Zone.ALLOW else Zone.NONE
        x < minusX() + (R + 10) * d -> Zone.MINUS
        x > plusX() - (R + 10) * d -> Zone.PLUS
        else -> Zone.SLIDER
    }

    private fun apply(v: Int) {
        val want = v.coerceIn(0, 100)
        if (want != percent || failed) {
            failed = !Brightness.set(context, want)
            if (failed) allowed = Brightness.canWrite(context) else percent = want
        }
        invalidate()
    }

    private fun follow(x: Float) = apply(Math.round((x - trackLeft()) / (trackRight() - trackLeft()) * 100))

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> { onClose(); return true }
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; dragging = false; zone = hit(e.x, e.y)
                removeCallbacks(close); invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - downX; val dy = e.y - downY
                if (!dragging && dy < -40 * d && -dy > abs(dx)) { onClose(); return true }
                if (zone == Zone.SLIDER && !dragging && abs(dx) > 10 * d && abs(dx) > abs(dy)) dragging = true
                if (dragging) follow(e.x)
            }
            MotionEvent.ACTION_UP -> {
                val z = zone
                val same = hit(e.x, e.y) == z
                val wasDrag = dragging
                zone = Zone.NONE; dragging = false
                when {
                    z == Zone.SLIDER && (wasDrag || same) -> follow(e.x)
                    same && z == Zone.MINUS -> apply(percent - STEP)
                    same && z == Zone.PLUS -> apply(percent + STEP)
                    same && z == Zone.ALLOW -> { Brightness.askPermission(context); onClose(); return true }
                }
                if (allowed && z != Zone.NONE) Brightness.note(context, percent)
                invalidate(); rest()
            }
            MotionEvent.ACTION_CANCEL -> { zone = Zone.NONE; dragging = false; invalidate(); rest() }
        }
        return true
    }

    companion object {
        /** Výška okna v dp (rádio: 1 dp = 1 px). */
        const val HEIGHT = 150
        private const val SIDE = 10f
        private const val R = 41f
        private const val STEP = 5
        private const val IDLE_MS = 6_000L
        private const val SLIDE_MS = 180f
        private val YELLOW = Color.rgb(0xF3, 0xD4, 0x6B)
        private val SILVER = intArrayOf(0xFFF7F8FA.toInt(), 0xFF8B929B.toInt(), 0xFFE6E9ED.toInt(), 0xFF5F656D.toInt(), 0xFFEEF0F3.toInt(), 0xFF7C838C.toInt(), 0xFFF7F8FA.toInt())
    }
}
