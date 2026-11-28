package com.kingmoth.pixelui

import com.kingmoth.core.combat.AttackKind

/** The animation strips every Fighter has. [file] is the strip's name in `fighter_<id>_<file>.png`. */
enum class Anim(
    val file: String,
) {
    IDLE("idle"),
    WALK("walk"),
    CROUCH("crouch"),
    JUMP("jump"),
    LIGHT("light"),
    HEAVY("heavy"),
    SPECIAL("special"),
    BLOCK("block"),
    HIT("hit"),
    KNOCKDOWN("knockdown"),
    VICTORY("victory"),
}

/** Which strip to draw and which frame of it. */
data class Pose(
    val anim: Anim,
    val frame: Int,
)

/**
 * Chooses each Fighter's animation frame from the frames it receives. It remembers only what a single frame
 * cannot show: whether the Fighter just moved, just lost health, or how long ago it was knocked out or won.
 */
class FighterPose(
    private val airTicks: Int,
) {
    private var lastX: Int? = null
    private var lastHealth: Int? = null
    private var hurtTicks = 0
    private var endTicks = 0
    private var walkTicks = 0
    private var walkClock = 0L

    /** The pose for [view] this tick. [frames] gives the frame count of each strip. */
    fun next(
        view: FighterView,
        won: Boolean,
        tick: Long,
        frames: (Anim) -> Int,
    ): Pose {
        val moved = observe(view, won)
        return when {
            view.health == 0 -> held(Anim.KNOCKDOWN, endTicks / KNOCKDOWN_TICKS_PER_FRAME, frames)
            won -> held(Anim.VICTORY, endTicks / VICTORY_TICKS_PER_FRAME, frames)
            view.attack != null -> attack(view.attack, frames)
            view.airTick != null -> scaled(Anim.JUMP, view.airTick, airTicks, frames)
            hurtTicks > 0 -> held(Anim.HIT, (HURT_TICKS - hurtTicks) / HIT_TICKS_PER_FRAME, frames)
            view.blocking -> Pose(Anim.BLOCK, frames(Anim.BLOCK) - 1)
            view.crouching -> Pose(Anim.CROUCH, frames(Anim.CROUCH) - 1)
            moved -> Pose(Anim.WALK, ((walkClock / WALK_TICKS_PER_FRAME) % frames(Anim.WALK)).toInt())
            else -> Pose(Anim.IDLE, ((tick / IDLE_TICKS_PER_FRAME) % frames(Anim.IDLE)).toInt())
        }
    }

    /** Updates what one frame cannot show and returns whether the Fighter moved since the last frame. */
    private fun observe(
        view: FighterView,
        won: Boolean,
    ): Boolean {
        // Keep walking a few ticks after the last step, so stop-and-go movement does not flicker to idle.
        if (lastX?.let { it != view.x } == true) {
            walkTicks = WALK_LINGER_TICKS
        } else if (walkTicks > 0) {
            walkTicks--
        }
        val moved = walkTicks > 0
        if (moved) walkClock++
        // A blocked hit is shown as the guard holding, not as a recoil.
        if ((lastHealth ?: view.health) > view.health && !view.blocking) hurtTicks = HURT_TICKS
        lastX = view.x
        lastHealth = view.health
        endTicks = if (won || view.health == 0) endTicks + 1 else 0
        if (hurtTicks > 0) hurtTicks--
        return moved
    }

    private fun attack(
        a: AttackView,
        frames: (Anim) -> Int,
    ): Pose {
        val anim =
            when (a.kind) {
                AttackKind.PUNCH -> Anim.LIGHT
                AttackKind.KICK -> Anim.HEAVY
                AttackKind.COMBO -> Anim.SPECIAL
            }
        return scaled(anim, a.elapsed, a.totalTicks, frames)
    }

    /** A frame spread evenly over [total] ticks. */
    private fun scaled(
        anim: Anim,
        elapsed: Int,
        total: Int,
        frames: (Anim) -> Int,
    ): Pose = Pose(anim, (elapsed * frames(anim) / total.coerceAtLeast(1)).coerceIn(0, frames(anim) - 1))

    /** A frame that stops on the last one. */
    private fun held(
        anim: Anim,
        frame: Int,
        frames: (Anim) -> Int,
    ): Pose = Pose(anim, frame.coerceAtMost(frames(anim) - 1))

    private companion object {
        const val HURT_TICKS = 9
        const val HIT_TICKS_PER_FRAME = 3
        const val KNOCKDOWN_TICKS_PER_FRAME = 4
        const val VICTORY_TICKS_PER_FRAME = 5
        const val WALK_TICKS_PER_FRAME = 3
        const val WALK_LINGER_TICKS = 4
        const val IDLE_TICKS_PER_FRAME = 6
    }
}
