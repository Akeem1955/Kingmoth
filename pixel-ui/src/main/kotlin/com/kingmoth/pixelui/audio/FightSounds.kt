package com.kingmoth.pixelui.audio

import com.kingmoth.core.combat.AttackKind
import com.kingmoth.core.combat.MatchOutcome
import com.kingmoth.core.combat.Side
import com.kingmoth.pixelui.FighterView
import com.kingmoth.pixelui.VersusFrame

/**
 * Plays the fight's sound effects by comparing each tick's frame with the one before, so a local Match and a
 * server-run online Match sound the same. The player is the left Fighter, side A.
 */
class FightSounds(
    private val audio: GameAudio,
) {
    private var last: VersusFrame? = null

    /** Plays whatever changed between the previous frame and [frame]. */
    fun onFrame(frame: VersusFrame) {
        val before = last
        last = frame
        if (before == null) {
            audio.play(Sfx.ROUND_START)
            return
        }
        fighter(before.left, frame.left, before.right, frame.right)
        fighter(before.right, frame.right, before.left, frame.left)
        match(before, frame)
    }

    /** The sounds one Fighter [now] makes, and the hits its opponent took from it. */
    private fun fighter(
        was: FighterView,
        now: FighterView,
        opponentWas: FighterView,
        opponentNow: FighterView,
    ) {
        val started = now.attack?.takeIf { it.elapsed < (was.attack?.elapsed ?: Int.MAX_VALUE) || was.attack == null }
        started?.let { audio.play(if (it.kind == AttackKind.COMBO) Sfx.SPECIAL_CHARGE else Sfx.WHIFF) }
        if (now.dashing && !was.dashing) audio.play(Sfx.DASH)
        if (now.airTick != null && was.airTick == null) audio.play(Sfx.JUMP)
        if (now.airTick == null && was.airTick != null) audio.play(Sfx.LAND)
        if (now.insufficientEnergy && !was.insufficientEnergy) audio.play(Sfx.NO_ENERGY)
        val hurt = opponentNow.health < opponentWas.health && opponentNow.health > 0
        if (hurt) audio.play(hitSound(opponentNow.blocking, was.attack?.kind ?: now.attack?.kind))
    }

    private fun match(
        before: VersusFrame,
        frame: VersusFrame,
    ) {
        val outcome = frame.outcome
        when {
            outcome != null && before.outcome == null -> {
                if (frame.left.health == 0 || frame.right.health == 0) audio.play(Sfx.KO)
                audio.play(resultSound(outcome))
            }
            frame.roundOver && !before.roundOver ->
                audio.play(if (frame.left.health == 0 || frame.right.health == 0) Sfx.KO else Sfx.ROUND_BELL)
            !frame.roundOver && before.roundOver -> audio.play(Sfx.ROUND_START)
        }
    }

    private fun hitSound(
        blocked: Boolean,
        kind: AttackKind?,
    ): Sfx =
        when {
            blocked -> Sfx.BLOCK
            kind == null -> Sfx.PUNCH_HIT
            else ->
                when (kind) {
                    AttackKind.PUNCH -> Sfx.PUNCH_HIT
                    AttackKind.KICK -> Sfx.KICK_HIT
                    AttackKind.COMBO -> Sfx.SPECIAL_HIT
                }
        }

    private fun resultSound(outcome: MatchOutcome): Sfx =
        when (outcome) {
            is MatchOutcome.Won ->
                when (outcome.side) {
                    Side.A -> Sfx.WIN
                    Side.B -> Sfx.LOSE
                }
            MatchOutcome.Draw -> Sfx.DRAW
        }
}
