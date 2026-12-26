package cz.kuba.dash407.bar

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import cz.kuba.dash407.data.CallInfo
import cz.kuba.dash407.data.CallPhase
import cz.kuba.dash407.data.CallSession
import cz.kuba.dash407.data.CallState
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * 6.0.4: okno probíhajícího hovoru – jméno, stav nebo délka hovoru, Zavěsit, u příchozího i Přijmout.
 * Křížek okno pro tento hovor schová. Kreslí se ručně ve stylu lišt Dash 407 (kovové prstence), aby ho mohla
 * ukázat služba lišt nad jakoukoli aplikací (Mapy.com) i sama aplikace, když služba neběží.
 */
@SuppressLint("ViewConstructor")
class CallBarView(context: Context) : View(context) {
    private enum class Btn(val label: String) {
        HIDE("Schovat okno"), PHONE("Otevřít telefon rádia"), ANSWER("Přijmout hovor"), END("Ukončit hovor")
    }

    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val box = RectF()
    private var call = CallInfo()
    private var control = false
    private var pressed: Btn? = null
    private var watch: Job? = null
    private val tick = object : Runnable {
        override fun run() { invalidate(); postDelayed(this, 1_000) }
    }

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) } // software kvůli stínům, stejně jako lišty

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val scope = MainScope()
        watch = scope.launch {
            combine(CallState.state, CallState.canControl) { c, k -> c to k }.collect { (c, k) -> show(c, k) }
        }
        watch?.invokeOnCompletion { scope.cancel() }
    }

    override fun onDetachedFromWindow() {
        watch?.cancel(); watch = null
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    fun show(c: CallInfo, canControl: Boolean) {
        call = c
        control = canControl
        contentDescription = c.title + ", " + CallSession.status(c, SystemClock.elapsedRealtime())
        removeCallbacks(tick)
        if (c.phase == CallPhase.ACTIVE) postDelayed(tick, 1_000)
        invalidate()
    }

    /** Tlačítka zprava doleva: velké akce u kraje, křížek nejdál od nich. */
    private fun buttons(): List<Btn> = when {
        !control -> listOf(Btn.PHONE, Btn.HIDE)
        // 6.0.10: když rádio příkaz neprovedlo, nabídnout i jeho vlastní telefon.
        call.failed -> listOf(Btn.END, Btn.PHONE, Btn.HIDE)
        call.phase == CallPhase.RINGING -> listOf(Btn.END, Btn.ANSWER, Btn.HIDE)
        else -> listOf(Btn.END, Btn.HIDE)
    }

    private fun radius(b: Btn) = (if (b == Btn.HIDE) 24f else 41f) * d

    private fun center(b: Btn): Float {
        var x = width - SIDE * d - 14f * d
        for (k in buttons()) {
            x -= radius(k)
            if (k == b) return x
            x -= radius(k) + 16f * d
        }
        return x
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (HEIGHT * d).toInt())

    override fun onDraw(c: Canvas) {
        if (!call.active) return
        val h = height.toFloat()
        box.set(SIDE * d, 4f * d, width - SIDE * d, h - 10f * d)
        val mid = box.centerY(); val round = 26f * d
        p.style = Paint.Style.FILL
        p.color = Color.rgb(0x14, 0x17, 0x1B)
        p.setShadowLayer(8f * d, 0f, 4f * d, Color.argb(200, 0, 0, 0))
        c.drawRoundRect(box, round, round, p); p.clearShadowLayer()
        p.shader = LinearGradient(0f, box.top, 0f, box.bottom, Color.rgb(0x2C, 0x31, 0x38), Color.rgb(0x10, 0x12, 0x15), Shader.TileMode.CLAMP)
        c.drawRoundRect(box, round, round, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d
        p.color = Color.rgb(0x8B, 0x92, 0x9B)
        c.drawRoundRect(box, round, round, p)

        // Kolečko s písmenem kontaktu, u neznámého čísla sluchátko.
        val ax = box.left + 14f * d + 36f * d
        val tint = if (call.phase == CallPhase.RINGING) GREEN else Color.rgb(0x7F, 0xB2, 0xF0)
        disc(c, ax, mid, 36f * d, Color.rgb(0x30, 0x35, 0x3C), Color.rgb(0x0E, 0x10, 0x12))
        val letter = call.name?.firstOrNull { it.isLetter() }?.uppercase()
        if (letter != null) {
            text.typeface = medium; text.textSize = 36f * d; text.color = tint; text.textAlign = Paint.Align.CENTER
            c.drawText(letter, ax, mid - (text.ascent() + text.descent()) / 2, text)
        } else handset(c, ax, mid, 1f, 0f, tint)

        val left = ax + 36f * d + 16f * d
        val last = buttons().last()
        val room = (center(last) - radius(last) - 12f * d - left).coerceAtLeast(0f)
        text.textAlign = Paint.Align.LEFT
        text.typeface = medium; text.textSize = 32f * d; text.color = Color.WHITE
        c.drawText(TextUtils.ellipsize(call.title, text, room, TextUtils.TruncateAt.END).toString(), left, mid - 5f * d, text)
        val now = SystemClock.elapsedRealtime()
        text.textSize = 24f * d
        text.color = if (call.failed) Color.rgb(0xF3, 0xD4, 0x6B) else Color.rgb(0xD0, 0xD5, 0xDB)
        c.drawText(TextUtils.ellipsize(CallSession.status(call, now), text, room, TextUtils.TruncateAt.END).toString(), left, mid + 29f * d, text)

        for (b in buttons()) {
            val x = center(b); val r = radius(b) * (if (pressed == b) 0.94f else 1f)
            val dim = call.pending && b != Btn.HIDE && b != Btn.PHONE
            when (b) {
                Btn.END -> { disc(c, x, mid, r, if (dim) Color.rgb(0x6B, 0x35, 0x33) else Color.rgb(0xF0, 0x50, 0x4A), if (dim) Color.rgb(0x3A, 0x1A, 0x1A) else Color.rgb(0x9C, 0x12, 0x12)); handset(c, x, mid, 1.15f, 135f, Color.WHITE) }
                Btn.ANSWER -> { disc(c, x, mid, r, if (dim) Color.rgb(0x2F, 0x5A, 0x3A) else GREEN, if (dim) Color.rgb(0x17, 0x30, 0x1E) else Color.rgb(0x0C, 0x6B, 0x28)); handset(c, x, mid, 1.15f, 0f, Color.WHITE) }
                Btn.PHONE -> { disc(c, x, mid, r, Color.rgb(0x30, 0x35, 0x3C), Color.rgb(0x0A, 0x0B, 0x0D)); handset(c, x, mid, 1.15f, 0f, Color.rgb(0x7F, 0xB2, 0xF0)) }
                Btn.HIDE -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = 3.4f * d; p.strokeCap = Paint.Cap.ROUND
                    p.color = Color.rgb(0xBE, 0xC1, 0xC6)
                    val k = 9f * d
                    c.drawLine(x - k, mid - k, x + k, mid + k, p); c.drawLine(x - k, mid + k, x + k, mid - k, p)
                }
            }
        }
    }

    /** Lesklé kolečko se stříbrným prstencem jako tlačítka lišt. */
    private fun disc(c: Canvas, x: Float, y: Float, r: Float, top: Int, bottom: Int) {
        p.style = Paint.Style.FILL
        p.shader = SweepGradient(x, y, SILVER, null)
        c.drawCircle(x, y, r, p)
        p.shader = RadialGradient(x, y - r * 0.5f, r * 1.4f, top, bottom, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r - 4f * d, p)
        p.shader = null
    }

    /** Sluchátko; [turn] 135° = zavěšené. */
    private fun handset(c: Canvas, x: Float, y: Float, scale: Float, turn: Float, color: Int) {
        c.save()
        c.translate(x, y); c.rotate(turn); c.scale(scale * d * 1.5f, scale * d * 1.5f); c.translate(-12f, -12f)
        p.style = Paint.Style.FILL; p.color = color
        c.drawPath(HANDSET, p)
        c.restore()
    }

    private fun hit(x: Float): Btn? = buttons().firstOrNull { kotlin.math.abs(x - center(it)) <= radius(it) + 8f * d }

    private fun press(b: Btn) {
        when (b) {
            Btn.HIDE -> CallState.hide()
            Btn.PHONE -> CallState.openPhone(context)
            Btn.ANSWER -> CallState.answer(context)
            Btn.END -> CallState.hangUp()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressed = hit(e.x); invalidate() }
            MotionEvent.ACTION_UP -> {
                val b = pressed
                pressed = null; invalidate()
                if (b != null && hit(e.x) == b && e.y in 0f..height.toFloat()) press(b)
            }
            MotionEvent.ACTION_CANCEL -> { pressed = null; invalidate() }
        }
        return true
    }

    companion object {
        /** Výška okna v dp (rádio: 1 dp = 1 px). */
        const val HEIGHT = 124
        private const val SIDE = 10f
        private val GREEN = Color.rgb(0x2F, 0xB4, 0x55)
        private val SILVER = intArrayOf(0xFFF7F8FA.toInt(), 0xFF8B929B.toInt(), 0xFFE6E9ED.toInt(), 0xFF5F656D.toInt(), 0xFFEEF0F3.toInt(), 0xFF7C838C.toInt(), 0xFFF7F8FA.toInt())
        /** Sluchátko v mřížce 24 × 24. */
        private val HANDSET: Path = Path().apply {
            moveTo(6.6f, 10.8f)
            cubicTo(8.1f, 13.6f, 10.4f, 15.9f, 13.2f, 17.4f)
            lineTo(15.4f, 15.2f)
            cubicTo(15.7f, 14.9f, 16.1f, 14.8f, 16.4f, 15f)
            cubicTo(17.5f, 15.4f, 18.7f, 15.6f, 20f, 15.6f)
            cubicTo(20.6f, 15.6f, 21f, 16f, 21f, 16.6f)
            lineTo(21f, 20f)
            cubicTo(21f, 20.6f, 20.6f, 21f, 20f, 21f)
            cubicTo(10.6f, 21f, 3f, 13.4f, 3f, 4f)
            cubicTo(3f, 3.4f, 3.4f, 3f, 4f, 3f)
            lineTo(7.5f, 3f)
            cubicTo(8.1f, 3f, 8.5f, 3.4f, 8.5f, 4f)
            cubicTo(8.5f, 5.3f, 8.7f, 6.5f, 9.1f, 7.6f)
            cubicTo(9.2f, 7.9f, 9.1f, 8.3f, 8.8f, 8.6f)
            close()
        }
    }
}
