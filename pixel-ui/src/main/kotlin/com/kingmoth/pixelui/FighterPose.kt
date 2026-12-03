package com.kingmoth.pixelui

import com.kingmoth.core.combat.AttackKind

/**
 * A Fighter's animation strips. [file] is the strip's name in `fighter_<id>_<file>.png`. Every Fighter has the
 * [required] strips. The others are the fluid-movement set (walking back, crouch-walking, directional jumps and
 * dashes, crouching block) that newer art adds; a Fighter whose art predates them keeps its base poses for those
 * moves. Strips name directions as drawn: the art faces right, so "right" is forward and "left" is back.
 */
enum class Anim(
    val file: String,
    val required: Boolean,
) {
    IDLE("idle", true),
    WALK("walk", true),
    CROUCH("crouch", true),
    JUMP("jump", true),
    LIGHT("light", true),
    HEAVY("heavy", true),
    SPECIAL("special", true),
    BLOCK("block", true),
    HIT("hit", true),
    KNOCKDOWN("knockdown", true),
    VICTORY("victory", true),
    WALK_BACK("walk_back", false),
    CROUCH_FORWARD("crouch_right", false),
    CROUCH_BACK("crouch_left", false),
    JUMP_FORWARD("jump_right", false),
    JUMP_BACK("jump_left", false),
    DASH_FORWARD("dash_right", false),
    DASH_BACK("dash_left", false),
    CROUCH_BLOCK("crouch_block", false),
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
    private var dashClock = 0
    private var forward = true
    private var airForward: Boolean? = null

    /**
     * The pose for [view] this tick. [frames] gives the frame count of each strip, 0 for a strip this Fighter's art
     * does not have.
     */
    fun next(
        view: FighterView,
        won: Boolean,
        tick: Long,
        frames: (Anim) -> Int,
    ): Pose {
        val moved = observe(view, won)
        fun has(anim: Anim) = frames(anim) > 0
        return when {
            view.health == 0 -> held(Anim.KNOCKDOWN, endTicks / KNOCKDOWN_TICKS_PER_FRAME, frames)
            won -> held(Anim.VICTORY, endTicks / VICTORY_TICKS_PER_FRAME, frames)
            view.attack != null -> attack(view.attack, frames)
            // The guard shows in the air too, so a block during a jump is visible.
            view.blocking && view.crouching && has(Anim.CROUCH_BLOCK) -> last(Anim.CROUCH_BLOCK, frames)
            view.blocking -> last(Anim.BLOCK, frames)
            view.airTick != null -> scaled(jumpAnim(::has), view.airTick, airTicks, frames)
            hurtTicks > 0 -> held(Anim.HIT, (HURT_TICKS - hurtTicks) / HIT_TICKS_PER_FRAME, frames)
            view.dashing && has(dashAnim()) -> held(dashAnim(), dashClock / DASH_TICKS_PER_FRAME, frames)
            view.crouching && moved && has(crouchWalkAnim()) -> looped(crouchWalkAnim(), walkClock, frames)
            view.crouching -> last(Anim.CROUCH, frames)
            moved -> looped(if (!forward && has(Anim.WALK_BACK)) Anim.WALK_BACK else Anim.WALK, walkClock, frames)
            else -> Pose(Anim.IDLE, ((tick / IDLE_TICKS_PER_FRAME) % frames(Anim.IDLE)).toInt())
        }
    }

    // A diagonal jump keeps the direction it took off in for the whole arc.
    private fun jumpAnim(has: (Anim) -> Boolean): Anim =
        when (airForward) {
            true -> Anim.JUMP_FORWARD.takeIf(has) ?: Anim.JUMP
            false -> Anim.JUMP_BACK.takeIf(has) ?: Anim.JUMP
            null -> Anim.JUMP
        }

    private fun dashAnim(): Anim = if (forward) Anim.DASH_FORWARD else Anim.DASH_BACK

    private fun crouchWalkAnim(): Anim = if (forward) Anim.CROUCH_FORWARD else Anim.CROUCH_BACK

    /** Updates what one frame cannot show and returns whether the Fighter moved since the last frame. */
    private fun observe(
        view: FighterView,
        won: Boolean,
    ): Boolean {
        val step = lastX?.let { view.x - it } ?: 0
        // Forward is the way the Fighter faces; the art is drawn facing right and mirrored when it faces left.
        if (step != 0) forward = (step > 0) == view.facingRight
        airForward =
            when {
                view.airTick == null -> null
                airForward == null && step != 0 -> forward
                else -> airForward
            }
        dashClock = if (view.dashing) dashClock + 1 else 0
        // Keep walking a few ticks after the last step, so stop-and-go movement does not flicker to idle. A dash
        // walks too on art without dash strips, even while an Arena edge or the opponent holds it in place.
        if (view.dashing || step != 0) {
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

    /** The last frame of [anim], held: a guard or a crouch. */
    private fun last(
        anim: Anim,
        frames: (Anim) -> Int,
    ): Pose = Pose(anim, frames(anim) - 1)

    /** A looping frame, advancing every [WALK_TICKS_PER_FRAME] ticks of [clock]. */
    private fun looped(
        anim: Anim,
        clock: Long,
        frames: (Anim) -> Int,
    ): Pose = Pose(anim, ((clock / WALK_TICKS_PER_FRAME) % frames(anim)).toInt())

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

        // A dash strip of 6 frames plays over a dash of about 8 ticks.
        const val DASH_TICKS_PER_FRAME = 2
        const val WALK_LINGER_TICKS = 4
        const val IDLE_TICKS_PER_FRAME = 6
    }
}
