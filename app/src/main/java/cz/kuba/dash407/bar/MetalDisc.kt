package cz.kuba.dash407.bar

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient

/** Lesklé kolečko se stříbrným prstencem, společné pro lišty, okno hovoru a panel jasu. */
object MetalDisc {
    /** Barvy kartáčovaného prstence dokola. */
    val RING = intArrayOf(0xFFF7F8FA.toInt(), 0xFF8B929B.toInt(), 0xFFE6E9ED.toInt(), 0xFF5F656D.toInt(), 0xFFEEF0F3.toInt(), 0xFF7C838C.toInt(), 0xFFF7F8FA.toInt())

    /** [rim] = šířka prstence v pixelech, [top] a [bottom] = barvy středu shora dolů. */
    fun draw(c: Canvas, p: Paint, x: Float, y: Float, r: Float, rim: Float, top: Int, bottom: Int) {
        p.style = Paint.Style.FILL
        p.shader = SweepGradient(x, y, RING, null)
        c.drawCircle(x, y, r, p)
        p.shader = RadialGradient(x, y - r * 0.5f, r * 1.4f, top, bottom, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r - rim, p)
        p.shader = null
    }
}
