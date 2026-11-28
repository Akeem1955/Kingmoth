package com.kingmoth.pixelui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import com.kingmoth.core.config.ControlAction

/** The PlayStation face-button symbols. */
enum class FaceSymbol(
    val color: Int,
) {
    TRIANGLE(0xFF3FD8B0.toInt()),
    CIRCLE(0xFFFF5A6A.toInt()),
    CROSS(0xFF6FA8FF.toInt()),
    SQUARE(0xFFFF8BD6.toInt()),
}

/** One action button: what it does, its symbol, its caption and where it sits, in screen pixels. */
data class FaceButton(
    val control: ControlAction,
    val symbol: FaceSymbol,
    val caption: String,
    val x: Float,
    val y: Float,
    val radius: Float,
)

/** Draws the controller overlay in the style of a DualSense pad: dark glossy buttons with colored symbols. */
class ControllerSkin {
    private val paint = Paint().apply { isAntiAlias = true }
    private val caption =
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
    private val path = Path()

    /** Draws [b], brighter while [pressed]. */
    fun button(
        canvas: Canvas,
        b: FaceButton,
        pressed: Boolean,
    ) {
        val r = b.radius
        paint.style = Paint.Style.FILL
        paint.shader =
            RadialGradient(
                b.x,
                b.y - r * HIGHLIGHT_LIFT,
                r * GLOSS_RADIUS,
                BUTTON_TOP,
                BUTTON_BOTTOM,
                Shader.TileMode.CLAMP,
            )
        canvas.drawCircle(b.x, b.y, r, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * RIM
        paint.color = if (pressed) b.symbol.color else RIM_COLOR
        canvas.drawCircle(b.x, b.y, r, paint)
        if (pressed) {
            paint.style = Paint.Style.FILL
            paint.color = (b.symbol.color and RGB) or GLOW_ALPHA
            canvas.drawCircle(b.x, b.y, r, paint)
        }
        symbol(canvas, b.symbol, b.x, b.y, r * SYMBOL)
        caption.textSize = r * CAPTION_SIZE
        caption.color = CAPTION_COLOR
        canvas.drawText(b.caption, b.x, b.y + r + caption.textSize * CAPTION_GAP, caption)
    }

    /** Draws the analog stick: base at ([baseX], [baseY]) with travel [radius], knob at ([knobX], [knobY]). */
    fun stick(
        canvas: Canvas,
        stick: AnalogStick,
        active: Boolean,
    ) {
        val r = stick.radius
        paint.style = Paint.Style.FILL
        paint.shader =
            RadialGradient(stick.baseX, stick.baseY, r, STICK_WELL_CENTER, STICK_WELL_EDGE, Shader.TileMode.CLAMP)
        canvas.drawCircle(stick.baseX, stick.baseY, r, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * STICK_RIM
        paint.color = RIM_COLOR
        canvas.drawCircle(stick.baseX, stick.baseY, r, paint)
        caption.textSize = r * HINT_SIZE
        caption.color = HINT_COLOR
        canvas.drawText("JUMP", stick.baseX, stick.baseY - r * HINT_OFFSET, caption)
        canvas.drawText("CROUCH", stick.baseX, stick.baseY + r * HINT_OFFSET + caption.textSize, caption)
        val k = r * KNOB
        paint.style = Paint.Style.FILL
        paint.shader =
            RadialGradient(
                stick.knobX,
                stick.knobY - k * HIGHLIGHT_LIFT,
                k * GLOSS_RADIUS,
                KNOB_TOP,
                KNOB_BOTTOM,
                Shader.TileMode.CLAMP,
            )
        canvas.drawCircle(stick.knobX, stick.knobY, k, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = k * KNOB_GRIP
        paint.color = if (active) ACTIVE_RIM else RIM_COLOR
        canvas.drawCircle(stick.knobX, stick.knobY, k * KNOB_RING, paint)
    }

    private fun symbol(
        canvas: Canvas,
        s: FaceSymbol,
        x: Float,
        y: Float,
        size: Float,
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * SYMBOL_STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = s.color
        when (s) {
            FaceSymbol.CIRCLE -> canvas.drawCircle(x, y, size * CIRCLE_SCALE, paint)
            FaceSymbol.CROSS -> {
                val d = size * CROSS_SCALE
                canvas.drawLine(x - d, y - d, x + d, y + d, paint)
                canvas.drawLine(x - d, y + d, x + d, y - d, paint)
            }
            FaceSymbol.SQUARE -> {
                val d = size * SQUARE_SCALE
                canvas.drawRect(x - d, y - d, x + d, y + d, paint)
            }
            FaceSymbol.TRIANGLE -> {
                val d = size * TRIANGLE_SCALE
                path.reset()
                path.moveTo(x, y - d)
                path.lineTo(x + d * TRIANGLE_WIDTH, y + d * TRIANGLE_BASE)
                path.lineTo(x - d * TRIANGLE_WIDTH, y + d * TRIANGLE_BASE)
                path.close()
                canvas.drawPath(path, paint)
            }
        }
    }

    private companion object {
        const val HIGHLIGHT_LIFT = 0.35f
        const val GLOSS_RADIUS = 1.2f
        const val RIM = 0.07f
        const val SYMBOL = 0.55f
        const val SYMBOL_STROKE = 0.16f
        const val CIRCLE_SCALE = 0.62f
        const val CROSS_SCALE = 0.55f
        const val SQUARE_SCALE = 0.55f
        const val TRIANGLE_SCALE = 0.7f
        const val TRIANGLE_WIDTH = 0.85f
        const val TRIANGLE_BASE = 0.55f
        const val CAPTION_SIZE = 0.3f
        const val CAPTION_GAP = 1.15f
        const val STICK_RIM = 0.04f
        const val HINT_SIZE = 0.17f
        const val HINT_OFFSET = 1.12f
        const val KNOB = 0.5f
        const val KNOB_GRIP = 0.1f
        const val KNOB_RING = 0.78f
        const val RGB = 0x00FFFFFF
        const val GLOW_ALPHA = 0x40000000
        const val BUTTON_TOP = 0xE0363A44.toInt()
        const val BUTTON_BOTTOM = 0xE014161B.toInt()
        const val RIM_COLOR = 0x66FFFFFF
        const val ACTIVE_RIM = 0xCCFFFFFF.toInt()
        const val CAPTION_COLOR = 0xCCFFFFFF.toInt()
        const val HINT_COLOR = 0x88FFFFFF.toInt()
        const val STICK_WELL_CENTER = 0x9014161B.toInt()
        const val STICK_WELL_EDGE = 0xB02A2E36.toInt()
        const val KNOB_TOP = 0xF0464B57.toInt()
        const val KNOB_BOTTOM = 0xF01A1C22.toInt()
    }
}
