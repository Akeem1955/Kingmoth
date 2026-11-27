package com.kingmoth.pixelui

import com.kingmoth.core.combat.AttackKind
import com.kingmoth.core.combat.CombatEngine
import com.kingmoth.core.combat.Dir
import com.kingmoth.core.combat.FighterState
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
)

/**
 * Everything the Versus_Style screen draws for one tick. [roundOver] is true during the pause after a round, with
 * [roundWinner] the side that took it (null for a tie); [winner] is set once the Match is over.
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
    val winner: Side?,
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
                winner = state.result?.winner?.takeIf { state.phase == MatchPhase.MATCH_END },
                roundOver = state.phase == MatchPhase.ROUND_BREAK,
                roundWinner =
                    when {
                        state.phase != MatchPhase.ROUND_BREAK || state.a.health == state.b.health -> null
                        state.a.health > state.b.health -> Side.A
                        else -> Side.B
                    },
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
            )
    }
}
