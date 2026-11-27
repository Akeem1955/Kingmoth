package com.kingmoth.pixelui

import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import com.kingmoth.core.combat.Action
import com.kingmoth.core.combat.InputMapping
import com.kingmoth.core.combat.Press
import com.kingmoth.core.config.ControlAction
import com.kingmoth.core.display.PixelRect
import kotlin.math.hypot

/** One round touch control in screen pixels. */
data class TouchButton(
    val control: ControlAction,
    val label: String,
    val x: Float,
    val y: Float,
    val radius: Float,
)

/**
 * The Versus_Style touch overlay: a d-pad (move, jump, crouch) on the left and punch, kick, special and block on
 * the right. Every touch goes through [InputMapping], so touch and keys perform identically (Requirement 6.12).
 */
class VersusControls(
    private val mapping: InputMapping,
) {
    private var buttons: List<TouchButton> = emptyList()
    private val pointers = mutableMapOf<Int, ControlAction>()
    private val presses = mutableListOf<Pair<ControlAction, Press>>()
    private val fill = Paint().apply { isAntiAlias = true }
    private val label =
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }

    /** Places the controls for a view of [width] by [height] around the game [image]. */
    fun layout(
        width: Int,
        height: Int,
        image: PixelRect,
    ) {
        val side = image.left.toFloat()
        val roomy = side >= width * MIN_SIDE_FRACTION
        val r = (if (roomy) side else width * OVERLAY_FRACTION) * BUTTON_FRACTION
        val padX = if (roomy) side / 2 else r * PAD_SPACING + r
        val padY = height - r * PAD_SPACING - r * EDGE_MARGIN
        val rightX = width - padX
        val gap = r * PAD_SPACING
        buttons =
            listOf(
                TouchButton(ControlAction.MOVE_LEFT, "◀", padX - gap, padY, r),
                TouchButton(ControlAction.MOVE_RIGHT, "▶", padX + gap, padY, r),
                TouchButton(ControlAction.JUMP, "▲", padX, padY - gap, r),
                TouchButton(ControlAction.CROUCH, "▼", padX, padY + gap, r),
                TouchButton(ControlAction.PUNCH, "P", rightX - gap / 2, padY - gap / 2, r),
                TouchButton(ControlAction.KICK, "K", rightX + gap / 2, padY - gap / 2, r),
                TouchButton(ControlAction.COMBO, "SP", rightX - gap / 2, padY + gap / 2, r),
                TouchButton(ControlAction.BLOCK, "B", rightX + gap / 2, padY + gap / 2, r),
            )
        label.textSize = r * LABEL_FRACTION
    }

    /** Tracks every finger. Returns true when the event was consumed. */
    fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                press(event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_MOVE ->
                for (i in 0 until event.pointerCount) slide(event.getPointerId(i), event.getX(i), event.getY(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> release(event.getPointerId(event.actionIndex))
            MotionEvent.ACTION_CANCEL -> pointers.keys.toList().forEach(::release)
            else -> return false
        }
        return true
    }

    /** This tick's actions: every press and release since the last tick, plus a move for each held direction. */
    fun drain(): List<Action> {
        val held = pointers.values.filter { it == ControlAction.MOVE_LEFT || it == ControlAction.MOVE_RIGHT }
        val events = presses.filterNot { (c, _) -> c == ControlAction.MOVE_LEFT || c == ControlAction.MOVE_RIGHT }
        presses.clear()
        return events.mapNotNull { (c, p) -> mapping.toAction(c, p) } +
            held.distinct().mapNotNull { mapping.toAction(it, Press.DOWN) }
    }

    /** Draws the controls over the whole view. */
    fun draw(canvas: Canvas) {
        val down = pointers.values.toSet()
        buttons.forEach { b ->
            fill.color = if (b.control in down) PRESSED else IDLE
            canvas.drawCircle(b.x, b.y, b.radius, fill)
            label.color = LABEL
            canvas.drawText(b.label, b.x, b.y + label.textSize * LABEL_DROP, label)
        }
    }

    private fun hit(
        x: Float,
        y: Float,
    ) = buttons.firstOrNull { hypot(x - it.x, y - it.y) <= it.radius * TOUCH_SLOP }?.control

    private fun press(
        id: Int,
        x: Float,
        y: Float,
    ) {
        val control = hit(x, y) ?: return
        pointers[id] = control
        presses += control to Press.DOWN
    }

    /** A finger sliding across the d-pad switches direction without lifting. */
    private fun slide(
        id: Int,
        x: Float,
        y: Float,
    ) {
        val now = hit(x, y)
        val before = pointers[id]
        if (now == before) return
        if (before != null) release(id)
        if (now != null) press(id, x, y)
    }

    private fun release(id: Int) {
        val control = pointers.remove(id) ?: return
        presses += control to Press.UP
    }

    private companion object {
        const val MIN_SIDE_FRACTION = 0.12f
        const val OVERLAY_FRACTION = 0.16f
        const val BUTTON_FRACTION = 0.17f
        const val PAD_SPACING = 1.25f
        const val EDGE_MARGIN = 1.4f
        const val LABEL_FRACTION = 0.8f
        const val LABEL_DROP = 0.33f
        const val TOUCH_SLOP = 1.15f
        const val IDLE = 0x55FFFFFF
        const val PRESSED = 0xAAFFFFFF.toInt()
        const val LABEL = 0xDD000000.toInt()
    }
}
