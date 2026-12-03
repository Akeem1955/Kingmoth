package com.kingmoth.pixelui

import com.kingmoth.core.combat.AttackKind
import com.kingmoth.core.combat.CombatEngine
import com.kingmoth.core.combat.Dir
import com.kingmoth.core.combat.FighterState
import com.kingmoth.core.combat.MatchOutcome
import com.kingmoth.core.combat.MatchPhase
import com.kingmoth.core.combat.MatchState
import com.kingmoth.core.combat.Side
import com.kingmoth.core.config.CombatTable

/** An attack in progress, as the renderer needs it: which one, how far in, and how long it lasts. */
data class AttackView(
    val kind: AttackKind,
    val elapsed: Int,
    val startupTicks: Int,
    val totalTicks: Int,
)

/** One Fighter as drawn this tick. Built from a local [MatchState] or from a server snapshot. */
data class FighterView(
    val fighterId: String,
    val x: Int,
    val facingRight: Boolean,
    val health: Int,
    val maxHealth: Int,
    val energy: Int,
    val startEnergy: Int,
    val attack: AttackView?,
    val blocking: Boolean,
    val crouching: Boolean,
    val height: Int,
    val airTick: Int?,
    val insufficientEnergy: Boolean,
    val dashing: Boolean,
    /** Where this Fighter's projectile is on the Arena floor while it flies, or null. */
    val projectileX: Int?,
    /** How far that projectile has flown, for its animation frame. */
    val projectileTravelled: Int,
)

/**
 * Everything the Versus_Style screen draws for one tick. [roundOver] is true during the pause after a round, and
 * [roundWinner] is the side that won the round that just ended (null for a tie or while a round is on); [outcome]
 * is set once the Match is over. Each Fighter's `energy` is its round energy.
 */
data class VersusFrame(
    val tick: Long,
    val round: Int,
    val roundsToWin: Int,
    val secondsLeft: Int?,
    val left: FighterView,
    val right: FighterView,
    val leftRoundWins: Int,
    val rightRoundWins: Int,
    val outcome: MatchOutcome?,
    val roundOver: Boolean,
    val roundWinner: Side?,
) {
    companion object {
        /** The frame for a local Match, with side A on the left. */
        fun of(
            state: MatchState,
            engine: CombatEngine,
            table: CombatTable,
        ): VersusFrame =
            VersusFrame(
                tick = state.tick,
                round = state.round,
                roundsToWin = state.roundsToWin,
                secondsLeft = state.roundTicksLeft?.let { (it + table.ticksPerSecond - 1) / table.ticksPerSecond },
                left = view(state.a, engine, table),
                right = view(state.b, engine, table),
                leftRoundWins = state.roundWinsA,
                rightRoundWins = state.roundWinsB,
                outcome = state.result?.outcome?.takeIf { state.phase == MatchPhase.MATCH_END },
                roundOver = state.phase == MatchPhase.ROUND_BREAK,
                // The engine's award, not a health comparison, so a round decided by the last hit shows its winner.
                roundWinner = state.roundWinner,
            )

        private fun view(
            f: FighterState,
            engine: CombatEngine,
            table: CombatTable,
        ): FighterView =
            FighterView(
                fighterId = checkNotNull(f.fighterId) { "a Versus Fighter always has a roster id" },
                x = f.x,
                facingRight = f.facing == Dir.RIGHT,
                health = f.health,
                maxHealth = f.maxHealth,
                energy = f.energy,
                startEnergy = f.startEnergy,
                attack =
                    f.action?.let { phase ->
                        val def = engine.attackDef(f, phase.kind)
                        AttackView(
                            phase.kind,
                            phase.elapsed,
                            def.startupTicks,
                            def.startupTicks + def.activeTicks + def.recoveryTicks,
                        )
                    },
                blocking = f.blocking,
                crouching = f.crouching,
                height = f.height(table),
                airTick = f.airTick,
                insufficientEnergy = f.indicatorTicks > 0,
                dashing = f.dash != null,
                projectileX = f.projectile?.x,
                projectileTravelled = f.projectile?.travelled ?: 0,
            )
    }
}
