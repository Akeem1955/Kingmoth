package com.kingmoth.pixelui

import com.kingmoth.core.config.ControlAction
import kotlin.math.hypot

/**
 * A floating analog stick. The base appears where the thumb lands; pushing sideways moves, pushing up jumps,
 * pushing up-left or up-right jumps diagonally and pulling down crouches. Positions are screen pixels; [radius] is
 * how far the knob travels.
 */
class AnalogStick {
    /** The resting center, shown while no thumb is on the stick. */
    var restX = 0f
        private set
    var restY = 0f
        private set

    /** How far the knob can travel from the base center. */
    var radius = 0f
        private set

    /** The current base and knob centers. */
    var baseX = 0f
        private set
    var baseY = 0f
        private set
    var knobX = 0f
        private set
    var knobY = 0f
        private set

    /** The finger on the stick, or null when it is free. */
    var pointer: Int? = null
        private set

    /** Places the stick at rest around ([x], [y]). */
    fun place(
        x: Float,
        y: Float,
        r: Float,
    ) {
        restX = x
        restY = y
        radius = r
        reset()
    }

    /** A thumb landed at ([x], [y]). */
    fun grab(
        id: Int,
        x: Float,
        y: Float,
    ) {
        pointer = id
        baseX = x
        baseY = y
        knobX = x
        knobY = y
    }

    /** The thumb moved. The knob stops at the rim. */
    fun drag(
        x: Float,
        y: Float,
    ) {
        val dx = x - baseX
        val dy = y - baseY
        val distance = hypot(dx, dy)
        val scale = if (distance > radius) radius / distance else 1f
        knobX = baseX + dx * scale
        knobY = baseY + dy * scale
    }

    /** The thumb lifted. */
    fun release() {
        pointer = null
        reset()
    }

    /** The controls the knob's position holds down right now. */
    fun held(): Set<ControlAction> {
        if (pointer == null || radius == 0f) return emptySet()
        val x = (knobX - baseX) / radius
        val y = (knobY - baseY) / radius
        // Crouch must outweigh the sideways push, so walking at a downward angle never crouches. Jump accepts the
        // up diagonals, which hold a move too and so give a diagonal jump, but not a shallow walking angle.
        val vertical = kotlin.math.abs(y) > kotlin.math.abs(x) * VERTICAL_DOMINANCE
        val upward = -y > kotlin.math.abs(x) * DIAGONAL_DOMINANCE
        return buildSet {
            if (x < -MOVE_THRESHOLD) add(ControlAction.MOVE_LEFT)
            if (x > MOVE_THRESHOLD) add(ControlAction.MOVE_RIGHT)
            if (upward && y < -JUMP_THRESHOLD) add(ControlAction.JUMP)
            if (vertical && y > VERTICAL_THRESHOLD) add(ControlAction.CROUCH)
        }
    }

    private fun reset() {
        baseX = restX
        baseY = restY
        knobX = restX
        knobY = restY
    }

    private companion object {
        // Sideways moves start early; jump and crouch need a deliberate push so walking never triggers them.
        const val MOVE_THRESHOLD = 0.3f
        const val VERTICAL_THRESHOLD = 0.6f
        const val VERTICAL_DOMINANCE = 0.75f

        // About 30 degrees above horizontal, so a full up-right or up-left push (45 degrees) jumps diagonally.
        const val DIAGONAL_DOMINANCE = 0.58f
        const val JUMP_THRESHOLD = 0.5f
    }
}
