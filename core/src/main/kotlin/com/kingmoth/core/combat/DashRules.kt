package com.kingmoth.core.combat

import com.kingmoth.core.config.CombatTable

/** Starting and advancing the general dash of Versus_Style Matches. Movement along the dash is resolved separately. */
internal class DashRules(
    private val table: CombatTable,
) {
    /**
     * Starts a dash in [dir]. A Fighter that is in the air, attacking, blocking, crouching or already dashing is
     * refused silently. A Fighter without the dash cost, or with no energy at all, is refused with the
     * insufficient-energy indicator. Otherwise the cost is charged once.
     */
    fun startDash(
        f: FighterState,
        dir: Dir,
        side: Side,
        events: MutableList<CombatEvent>,
    ): FighterState {
        val busy = f.airTick != null || f.action != null || f.blocking || f.crouching || f.dash != null
        if (busy) return f
        val cost = table.dash.energyCost
        // At zero energy the dash is refused like every other action, even if the table priced it at 0.
        return if (f.energy < cost || f.energy == 0) {
            events += CombatEvent.InsufficientEnergy(side)
            f.copy(indicatorTicks = table.insufficientEnergyIndicatorTicks)
        } else {
            events += CombatEvent.DashStarted(side, dir)
            f.copy(energy = f.energy - cost, dash = DashPhase(dir, 0))
        }
    }

    /** Advances a dash by one tick and ends it after the dash duration. */
    fun advanceDash(f: FighterState): FighterState {
        val dash = f.dash ?: return f
        val next = dash.elapsed + 1
        return f.copy(dash = if (next >= table.dash.durationTicks) null else dash.copy(elapsed = next))
    }
}
