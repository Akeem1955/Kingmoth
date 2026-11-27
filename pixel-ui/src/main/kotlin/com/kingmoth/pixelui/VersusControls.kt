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

/** One round action button in screen pixels. [ring] is its accent color. */
data class TouchButton(
    val control: ControlAction,
    val label: String,
    val x: Float,
    val y: Float,
    val radius: Float,
    val ring: Int,
)

/**
 * The Versus_Style touch overlay: a floating analog stick (move, jump, crouch) on the left half and a diamond of
 * punch, kick, special and block on the right. Every touch goes through [InputMapping], so touch and keys perform
 * identically (Requirement 6.12).
 */
class VersusControls(
    private val mapping: InputMapping,
) {
    private val stick = AnalogStick()
    private var stickHeld: Set<ControlAction> = emptySet()
    private var buttons: List<TouchButton> = emptyList()
    private val pointers = mutableMapOf<Int, ControlAction>()
    private val presses = mutableListOf<Pair<ControlAction, Press>>()
    private var width = 0
    private val paint = Paint().apply { isAntiAlias = true }
    private val label =
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }

    /** Places the controls for a view of [width] by [height] around the game [image]. */
    fun layout(
        width: Int,
        height: Int,
        image: PixelRect,
    ) {
        this.width = width
        val side = maxOf(image.left.toFloat(), width * MIN_SIDE_FRACTION)
        val r = side * BUTTON_FRACTION
        val spread = r * DIAMOND_SPREAD
        val cy = height - spread - r * EDGE_MARGIN
        val cx = width - side / 2
        buttons =
            listOf(
                TouchButton(ControlAction.PUNCH, "P", cx, cy + spread, r, PUNCH_RING),
                TouchButton(ControlAction.KICK, "K", cx + spread, cy, r, KICK_RING),
                TouchButton(ControlAction.COMBO, "SP", cx, cy - spread, r, SPECIAL_RING),
                TouchButton(ControlAction.BLOCK, "B", cx - spread, cy, r, BLOCK_RING),
            )
        stick.place(side / 2, cy, side * STICK_FRACTION)
        label.textSize = r * LABEL_FRACTION
    }

    /** Tracks every finger. Returns true when a new control was pressed, so the view can give haptic feedback. */
    fun onTouch(event: MotionEvent): Boolean {
        var pressed = false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                pressed = down(event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_MOVE ->
                for (i in 0 until event.pointerCount) {
                    if (event.getPointerId(i) == stick.pointer) stick.drag(event.getX(i), event.getY(i))
                }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(event.getPointerId(event.actionIndex))
            MotionEvent.ACTION_CANCEL -> (pointers.keys.toList() + listOfNotNull(stick.pointer)).forEach(::up)
            else -> Unit
        }
        return syncStick() || pressed
    }

    /** This tick's actions: every press and release since the last tick, plus a move for each held direction. */
    fun drain(): List<Action> {
        val moves = setOf(ControlAction.MOVE_LEFT, ControlAction.MOVE_RIGHT)
        val held = (stickHeld + pointers.values).filter { it in moves }.toSet()
        val events = presses.filterNot { (c, _) -> c in moves }
        presses.clear()
        return events.mapNotNull { (c, p) -> mapping.toAction(c, p) } +
            held.mapNotNull { mapping.toAction(it, Press.DOWN) }
    }

    /** Draws the controls over the whole view. */
    fun draw(canvas: Canvas) {
        drawStick(canvas)
        val down = pointers.values.toSet()
        buttons.forEach { b ->
            val active = b.control in down
            paint.style = Paint.Style.FILL
            paint.color = if (active) b.ring and PRESSED_ALPHA_MASK else BUTTON_FILL
            canvas.drawCircle(b.x, b.y, b.radius, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = b.radius * RING_WIDTH
            paint.color = b.ring
            canvas.drawCircle(b.x, b.y, b.radius * RING_INSET, paint)
            label.color = if (active) LABEL_DARK else LABEL_LIGHT
            canvas.drawText(b.label, b.x, b.y + label.textSize * LABEL_DROP, label)
        }
    }

    private fun drawStick(canvas: Canvas) {
        val r = stick.radius
        paint.style = Paint.Style.FILL
        paint.color = STICK_BASE
        canvas.drawCircle(stick.baseX, stick.baseY, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * RING_WIDTH / 2
        paint.color = STICK_RIM
        canvas.drawCircle(stick.baseX, stick.baseY, r, paint)
        paint.style = Paint.Style.FILL
        paint.color = if (stick.pointer != null) KNOB_ACTIVE else KNOB_IDLE
        canvas.drawCircle(stick.knobX, stick.knobY, r * KNOB_FRACTION, paint)
    }

    private fun down(
        id: Int,
        x: Float,
        y: Float,
    ): Boolean {
        val button = buttons.firstOrNull { hypot(x - it.x, y - it.y) <= it.radius * TOUCH_SLOP }
        return when {
            button != null -> {
                pointers[id] = button.control
                presses += button.control to Press.DOWN
                true
            }
            x < width / 2f && stick.pointer == null -> {
                stick.grab(id, x, y)
                false
            }
            else -> false
        }
    }

    private fun up(id: Int) {
        if (id == stick.pointer) {
            stick.release()
            return
        }
        val control = pointers.remove(id) ?: return
        presses += control to Press.UP
    }

    /** Turns stick direction changes into presses and releases. Returns true when jump or crouch began. */
    private fun syncStick(): Boolean {
        val now = stick.held()
        (now - stickHeld).forEach { presses += it to Press.DOWN }
        (stickHeld - now).forEach { presses += it to Press.UP }
        val began = (now - stickHeld).any { it == ControlAction.JUMP || it == ControlAction.CROUCH }
        stickHeld = now
        return began
    }

    private companion object {
        const val MIN_SIDE_FRACTION = 0.16f
        const val BUTTON_FRACTION = 0.19f
        const val DIAMOND_SPREAD = 1.55f
        const val STICK_FRACTION = 0.34f
        const val EDGE_MARGIN = 1.3f
        const val KNOB_FRACTION = 0.45f
        const val LABEL_FRACTION = 0.7f
        const val LABEL_DROP = 0.35f
        const val RING_WIDTH = 0.12f
        const val RING_INSET = 0.92f
        const val TOUCH_SLOP = 1.15f
        const val PRESSED_ALPHA_MASK = 0xDDFFFFFF.toInt()
        const val BUTTON_FILL = 0x33000000
        const val STICK_BASE = 0x30FFFFFF
        const val STICK_RIM = 0x66FFFFFF
        const val KNOB_IDLE = 0x77FFFFFF
        const val KNOB_ACTIVE = 0xCCFFFFFF.toInt()
        const val LABEL_LIGHT = 0xEEFFFFFF.toInt()
        const val LABEL_DARK = 0xEE101010.toInt()
        const val PUNCH_RING = 0xFFE0453A.toInt()
        const val KICK_RING = 0xFF3A8BE0.toInt()
        const val SPECIAL_RING = 0xFFE8B23A.toInt()
        const val BLOCK_RING = 0xFF4CC46A.toInt()
    }
}
