package com.kingmoth.pixelui

import android.graphics.Canvas
import android.view.MotionEvent
import com.kingmoth.core.combat.Action
import com.kingmoth.core.combat.InputMapping
import com.kingmoth.core.combat.Press
import com.kingmoth.core.config.ControlAction
import com.kingmoth.core.display.PixelRect
import kotlin.math.hypot

/**
 * The Versus_Style touch overlay, styled as a DualSense pad: an analog stick on the left half (move, jump,
 * crouch) and the four face buttons on the right: □ punch, ✕ kick, △ special and ○ block. Every touch goes through
 * [InputMapping], so touch and keys perform identically (Requirement 6.12).
 */
class VersusControls(
    private val mapping: InputMapping,
) {
    private val stick = AnalogStick()
    private val skin = ControllerSkin()
    private var stickHeld: Set<ControlAction> = emptySet()
    private var buttons: List<FaceButton> = emptyList()
    private val pointers = mutableMapOf<Int, ControlAction>()
    private val presses = mutableListOf<Pair<ControlAction, Press>>()
    private var width = 0

    /** Places the controls for a view of [width] by [height]. [image] is unused space-wise: controls float on top. */
    fun layout(
        width: Int,
        height: Int,
        image: PixelRect,
    ) {
        this.width = width
        val unit = minOf(height.toFloat(), image.height.toFloat())
        val r = unit * BUTTON_FRACTION
        val spread = r * DIAMOND_SPREAD
        val cy = height - spread - r * EDGE_MARGIN
        val cx = width - spread - r * EDGE_MARGIN
        buttons =
            listOf(
                FaceButton(ControlAction.COMBO, FaceSymbol.TRIANGLE, "SPECIAL", cx, cy - spread, r),
                FaceButton(ControlAction.BLOCK, FaceSymbol.CIRCLE, "BLOCK", cx + spread, cy, r),
                FaceButton(ControlAction.KICK, FaceSymbol.CROSS, "KICK", cx, cy + spread, r),
                FaceButton(ControlAction.PUNCH, FaceSymbol.SQUARE, "PUNCH", cx - spread, cy, r),
            )
        val stickRadius = unit * STICK_FRACTION
        stick.place(stickRadius * STICK_EDGE, height - stickRadius * STICK_EDGE, stickRadius)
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

    /**
     * This tick's actions: every press and release since the last tick, then the held controls again. Moves,
     * block and crouch repeat every tick while held, so holding one takes effect as soon as the Fighter can.
     */
    fun drain(): List<Action> {
        val held = (stickHeld + pointers.values).filter { it in REPEATED }.toSet()
        val events = presses.filterNot { (c, p) -> c in MOVES || (c in REPEATED && p == Press.DOWN) }
        presses.clear()
        return events.mapNotNull { (c, p) -> mapping.toAction(c, p) } +
            held.mapNotNull { mapping.toAction(it, Press.DOWN) }
    }

    /** Draws the controls over the whole view. */
    fun draw(canvas: Canvas) {
        skin.stick(canvas, stick, stick.pointer != null)
        val down = pointers.values.toSet()
        buttons.forEach { skin.button(canvas, it, it.control in down) }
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
        val MOVES = setOf(ControlAction.MOVE_LEFT, ControlAction.MOVE_RIGHT)
        val REPEATED = MOVES + setOf(ControlAction.BLOCK, ControlAction.CROUCH)
        const val BUTTON_FRACTION = 0.085f
        const val DIAMOND_SPREAD = 1.7f
        const val EDGE_MARGIN = 1.6f
        const val STICK_FRACTION = 0.17f
        const val STICK_EDGE = 1.55f
        const val TOUCH_SLOP = 1.3f
    }
}
