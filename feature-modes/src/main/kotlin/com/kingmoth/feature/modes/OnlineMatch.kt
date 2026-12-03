package com.kingmoth.feature.modes

import com.kingmoth.core.combat.Action
import com.kingmoth.core.combat.AttackKind
import com.kingmoth.core.combat.Dir
import com.kingmoth.core.combat.MatchOutcome
import com.kingmoth.core.combat.Side
import com.kingmoth.core.config.ActionDef
import com.kingmoth.core.config.GameConfig
import com.kingmoth.pixelui.AttackView
import com.kingmoth.pixelui.FightDriver
import com.kingmoth.pixelui.FighterView
import com.kingmoth.pixelui.VersusFrame
import com.kingmoth.protocol.FighterSnapshot
import com.kingmoth.protocol.InputAction
import com.kingmoth.protocol.MatchSnapshot
import com.kingmoth.protocol.RoundWinnerDto
import kotlinx.coroutines.channels.SendChannel

/**
 * An online ranked Match as the renderer sees it. The server runs the authoritative Combat_Engine: every tick this
 * sends the player's inputs and draws the latest snapshot the server returned. The player is always on the left.
 */
class OnlineMatch(
    private val config: GameConfig,
    first: MatchSnapshot,
    private val inputs: SendChannel<InputAction>,
) : FightDriver {
    private var latest: MatchSnapshot = first
    private var outcome: MatchOutcome? = null

    /** A newer authoritative state from the server. */
    fun update(snapshot: MatchSnapshot) {
        latest = snapshot
    }

    /** The server ended the Match: [result] is from the player's side, who is side A on screen. */
    fun end(result: MatchOutcome) {
        outcome = result
    }

    override fun tick(player: List<Action>): VersusFrame {
        // Inputs after the end would only be rejected by the server.
        if (outcome == null) player.forEach { inputs.trySend(toInput(it)) }
        return frame(latest)
    }

    private fun frame(s: MatchSnapshot): VersusFrame =
        VersusFrame(
            tick = s.tick,
            round = s.round,
            roundsToWin = s.roundsToWin,
            secondsLeft = s.secondsLeft,
            left = view(s.you),
            right = view(s.opponent),
            leftRoundWins = s.yourRoundWins,
            rightRoundWins = s.opponentRoundWins,
            outcome = outcome,
            roundOver = s.roundOver,
            roundWinner =
                when (s.roundWinner) {
                    RoundWinnerDto.YOU -> Side.A
                    RoundWinnerDto.OPPONENT -> Side.B
                    null -> null
                },
        )

    private fun view(f: FighterSnapshot): FighterView =
        FighterView(
            fighterId = f.fighterId,
            x = f.x,
            facingRight = f.facingRight,
            health = f.health,
            maxHealth = f.maxHealth,
            energy = f.energy,
            startEnergy = f.startEnergy,
            attack = attackView(f),
            blocking = f.blocking,
            crouching = f.crouching,
            height = f.height,
            airTick = f.airTick,
            insufficientEnergy = f.insufficientEnergy,
            dashing = f.dashing,
            projectileX = f.projectileX,
            projectileTravelled = f.projectileTravelled,
        )

    private fun attackView(f: FighterSnapshot): AttackView? {
        val kind = AttackKind.entries.firstOrNull { it.name.lowercase() == f.attacking } ?: return null
        val def = attackDef(f.fighterId, kind)
        return AttackView(
            kind,
            f.attackTicks ?: 0,
            def.startupTicks,
            def.startupTicks + def.activeTicks + def.recoveryTicks,
        )
    }

    /** The frame data of [kind] for roster Fighter [fighterId]: its special replaces the combo, as on the server. */
    private fun attackDef(
        fighterId: String,
        kind: AttackKind,
    ): ActionDef =
        when (kind) {
            AttackKind.PUNCH -> config.combat.punch
            AttackKind.KICK -> config.combat.kick
            AttackKind.COMBO ->
                config.fighters.byId[fighterId]
                    ?.special
                    ?.action ?: config.combat.combo
        }
}

/** The protocol input for one engine action. */
private fun toInput(action: Action): InputAction =
    when (action) {
        is Action.Move ->
            when (action.dir) {
                Dir.LEFT -> InputAction.MOVE_LEFT
                Dir.RIGHT -> InputAction.MOVE_RIGHT
            }
        is Action.Dash ->
            when (action.dir) {
                Dir.LEFT -> InputAction.DASH_LEFT
                Dir.RIGHT -> InputAction.DASH_RIGHT
            }
        is Action.Attack ->
            when (action.kind) {
                AttackKind.PUNCH -> InputAction.PUNCH
                AttackKind.KICK -> InputAction.KICK
                AttackKind.COMBO -> InputAction.COMBO
            }
        Action.BlockStart -> InputAction.BLOCK_START
        Action.BlockEnd -> InputAction.BLOCK_END
        Action.Jump -> InputAction.JUMP
        Action.CrouchStart -> InputAction.CROUCH_START
        Action.CrouchEnd -> InputAction.CROUCH_END
    }
