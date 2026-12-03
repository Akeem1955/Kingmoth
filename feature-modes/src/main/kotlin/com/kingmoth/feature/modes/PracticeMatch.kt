package com.kingmoth.feature.modes

import com.kingmoth.core.combat.Action
import com.kingmoth.core.combat.CombatEngine
import com.kingmoth.core.combat.ComputerOpponent
import com.kingmoth.core.combat.FighterInit
import com.kingmoth.core.combat.MatchState
import com.kingmoth.core.combat.OpponentMemory
import com.kingmoth.core.combat.Side
import com.kingmoth.core.combat.SplitMix64
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.stats.FighterStats
import com.kingmoth.pixelui.FightDriver
import com.kingmoth.pixelui.VersusFrame

/** What a practice Match is played with. */
data class PracticeSetup(
    val playerFighter: String,
    val opponentFighter: String,
    val arena: String,
    val stats: FighterStats,
    val energy: Int,
    val seed: Long,
)

/**
 * A practice Match against the computer opponent, run on the device with the shared Combat_Engine. The opponent
 * mirrors the player's own server-derived stats and energy, with its attack scaled by `opponent.json`'s
 * attackPowerPct, so nothing in it is invented. Practice records no result.
 */
class PracticeMatch(
    private val config: GameConfig,
    setup: PracticeSetup,
) : FightDriver {
    private val engine = CombatEngine(config.combat, config.fighters)
    private val opponent = ComputerOpponent(config.combat, config.fighters, config.opponent)
    private var rng = SplitMix64(setup.seed)
    private var memory = OpponentMemory()
    private var state: MatchState =
        engine.newMatch(
            FighterInit.fresh(setup.stats, setup.energy, setup.playerFighter),
            FighterInit.fresh(
                setup.stats.copy(attack = setup.stats.attack * config.opponent.attackPowerPct / PERCENT),
                setup.energy,
                setup.opponentFighter,
            ),
        )

    override fun tick(player: List<Action>): VersusFrame {
        val move = opponent.decide(state, Side.B, rng, memory)
        rng = move.rng
        memory = move.memory
        state = engine.step(state, mapOf(Side.A to player, Side.B to move.actions))
        return VersusFrame.of(state, engine, config.combat)
    }

    private companion object {
        const val PERCENT = 100
    }
}
