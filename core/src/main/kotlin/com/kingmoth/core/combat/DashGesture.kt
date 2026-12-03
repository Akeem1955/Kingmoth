package com.kingmoth.core.combat

/**
 * The double-press rule that turns move presses into a dash, shared by the analog stick and the keyboard. It holds
 * the direction and tick of the last move press, or [NONE] before any press and right after a dash. The caller
 * stamps each press with its tick, so the rule stays pure.
 */
public data class DashGesture(
    val lastDir: Dir?,
    val lastTick: Long,
) {
    /**
     * Records a press of the move control for [dir] at [tick]. It returns a dash in [dir], and the gesture resets to
     * [NONE], when the previous move press was in the same direction at most [windowTicks] ticks earlier. Otherwise
     * it returns no dash and remembers this press.
     */
    public fun press(
        dir: Dir,
        tick: Long,
        windowTicks: Int,
    ): Pair<DashGesture, Action.Dash?> =
        if (dir == lastDir && tick - lastTick in 0..windowTicks) {
            NONE to Action.Dash(dir)
        } else {
            DashGesture(dir, tick) to null
        }

    public companion object {
        /** No move press to pair with yet. */
        public val NONE: DashGesture = DashGesture(null, 0L)
    }
}
