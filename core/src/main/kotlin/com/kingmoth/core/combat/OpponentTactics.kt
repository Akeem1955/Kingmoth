package com.kingmoth.core.combat

import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.HitLevel
import com.kingmoth.core.config.OpponentConfig

/** The Match as the computer sees it on one tick. [reaction] is the reaction time rolled for the current attack. */
internal data class Situation(
    val me: FighterState,
    val them: FighterState,
    val tick: Long,
    val sinceAttack: Long,
    val sinceSpecial: Long,
    val reaction: Int,
    val band: Int,
    val state: MatchState,
    val side: Side,
) {
    val gap: Int get() = kotlin.math.abs(them.x - me.x)
    val toward: Dir get() = if (them.x >= me.x) Dir.RIGHT else Dir.LEFT
    val away: Dir get() = if (toward == Dir.RIGHT) Dir.LEFT else Dir.RIGHT
}

/** A tick's inputs, the generator after the rolls that chose them, and the new neutral plan if one was chosen. */
internal data class Plan(
    val actions: List<Action>,
    val rng: SplitMix64,
    val intent: OpponentIntent? = null,
)

/** The computer's decisions, in the priority order [ComputerOpponent] describes. */
internal class OpponentTactics(
    private val table: CombatTable,
    private val moves: MoveTable,
    private val config: OpponentConfig,
    private val planner: OpponentPlanner,
) {
    private val reading = OpponentReading(table, moves, config)

    fun plan(
        s: Situation,
        memory: OpponentMemory,
        rng: SplitMix64,
    ): Plan = dodgeShot(s, rng) ?: defend(s, rng) ?: punish(s, rng) ?: antiAir(s, rng) ?: neutral(s, memory, rng)

    /**
     * Answers a projectile flying at it: jump over it when it will arrive while the jump is high enough, otherwise
     * block. Null when no shot is coming.
     */
    private fun dodgeShot(
        s: Situation,
        rng: SplitMix64,
    ): Plan? {
        val shot = s.them.projectile ?: return null
        val ahead = (s.me.x - shot.x) * shot.dir.sign
        if (ahead < 0) return null
        val ticks = ahead / shot.pxPerTick.coerceAtLeast(1)
        if (ticks > table.jump.airTicks || reading.committed(s.me)) return null
        val (defends, next) = roll(config.defendChancePct, rng)
        if (!defends) return Plan(emptyList(), next)
        // A jump clears a mid shot once it is above the air-hit height, a little after take-off and before landing.
        val clears = ticks in JUMP_CLEAR_FROM..(table.jump.airTicks - JUMP_CLEAR_FROM)
        val action = if (clears && reading.free(s.me) && !s.me.blocking) Action.Jump else Action.BlockStart
        return Plan(listOf(action), next)
    }

    /** Answers an attack about to land, or freezes on a failed reaction roll. Null when nothing threatens. */
    private fun defend(
        s: Situation,
        rng: SplitMix64,
    ): Plan? {
        val phase = s.them.action ?: return null
        if (!reading.threatens(s, phase) || reading.committed(s.me)) return null
        val (defends, next) = roll(config.defendChancePct, rng)
        if (!defends) return Plan(emptyList(), next)
        val level = moves.hitLevel(s.them, phase.kind)
        val special = phase.kind == AttackKind.COMBO
        val action =
            when {
                // Crouching makes a high hit miss completely, which beats blocking it.
                level == HitLevel.HIGH && s.me.airTick == null && s.me.dash == null -> Action.CrouchStart
                // A block stops less of a special, so a special is dodged when it can be.
                special && level == HitLevel.LOW && reading.free(s.me) && !s.me.blocking -> Action.Jump
                special && reading.canDash(s.me) && reading.room(s.me, s.away) -> Action.Dash(s.away)
                else -> Action.BlockStart
            }
        return Plan(listOf(action), next)
    }

    /** Hits back while the player recovers from an attack. Null when there is no opening. */
    private fun punish(
        s: Situation,
        rng: SplitMix64,
    ): Plan? {
        val phase = s.them.action ?: return null
        val def = moves.def(s.them, phase.kind)
        val activeEnd = def.startupTicks + def.activeTicks
        if (phase.elapsed < activeEnd || !reading.free(s.me)) return null
        val left = activeEnd + def.recoveryTicks - phase.elapsed
        // Punishes respect the special's cooldown too, so the special stays an occasional threat.
        val kind = reading.strongest(s) { k, d -> d.startupTicks <= left && (k != AttackKind.COMBO || specialReady(s)) } ?: return null
        val (go, next) = roll(config.punishChancePct, rng)
        return Plan(if (go) listOf(Action.Attack(kind)) else emptyList(), next)
    }

    /** Hits a jumping player on the way down, or guards against a jump over it. Null when the player is grounded. */
    private fun antiAir(
        s: Situation,
        rng: SplitMix64,
    ): Plan? {
        val air = s.them.airTick ?: return null
        if (!reading.free(s.me)) return null
        val falling = air * 2 >= table.jump.airTicks
        val ready = s.sinceAttack >= config.attackCooldownTicks
        val kind = if (falling && ready) reading.strongest(s) { k, _ -> k != AttackKind.COMBO || specialReady(s) } else null
        val crossing = s.them.leaping && s.gap < table.fighterWidth * CROSS_UP_WIDTHS
        return when {
            kind != null -> {
                val (go, next) = roll(config.antiAirChancePct, rng)
                Plan(if (go) listOf(Action.Attack(kind)) else emptyList(), next)
            }
            crossing -> Plan(listOf(Action.BlockStart), rng)
            else -> null
        }
    }

    /**
     * The neutral game. Every [OpponentConfig.decisionIntervalTicks] the planner picks a new plan by looking ahead;
     * between decisions the computer carries its plan on (keeps walking or blocking), or walks in when far.
     */
    private fun neutral(
        s: Situation,
        memory: OpponentMemory,
        rng: SplitMix64,
    ): Plan {
        val deciding = s.tick % config.decisionIntervalTicks == 0L && reading.free(s.me)
        if (!deciding) {
            val current = memory.plan
            val far = s.gap > config.preferredGap + config.approachSlack
            val carried =
                when {
                    current != null -> planner.actions(current, (s.tick - memory.planTick).toInt(), s.me, s.them)
                    far -> listOf(Action.Move(s.toward))
                    else -> emptyList()
                }
            return Plan(carried, rng)
        }
        val (intent, next) = planner.choose(s.state, s.side, memory, s.band, allowed(s), rng)
        return Plan(planner.actions(intent, 0, s.me, s.them), next, intent)
    }

    /** The plans worth searching now: only attacks that reach and are off cooldown, dashes it can afford. */
    private fun allowed(s: Situation): List<OpponentIntent> {
        val ready = s.sinceAttack >= config.attackCooldownTicks
        val dash = reading.canDash(s.me) && reading.keepsReserve(s.me, table.dash.energyCost)
        return listOfNotNull(
            OpponentIntent.WAIT,
            OpponentIntent.BLOCK,
            OpponentIntent.WALK_IN,
            OpponentIntent.WALK_OUT,
            OpponentIntent.JUMP_IN.takeIf { reading.free(s.me) && !s.me.blocking },
            OpponentIntent.PUNCH.takeIf { ready && reading.usable(s, AttackKind.PUNCH, reserve = false) },
            OpponentIntent.KICK.takeIf { ready && reading.usable(s, AttackKind.KICK, reserve = false) },
            OpponentIntent.SPECIAL.takeIf {
                ready && specialReady(s) && reading.usable(s, AttackKind.COMBO, reserve = true)
            },
            OpponentIntent.DASH_IN.takeIf { dash && reading.room(s.me, s.toward) },
            OpponentIntent.DASH_OUT.takeIf { dash && reading.room(s.me, s.away) },
        )
    }

    private fun specialReady(s: Situation): Boolean = s.sinceSpecial >= config.specialCooldownTicks

    private companion object {
        // Ticks after take-off before a jump is high enough to clear a mid shot.
        const val JUMP_CLEAR_FROM = 3

        // A jump over the computer counts as a cross-up within this many Fighter widths.
        const val CROSS_UP_WIDTHS = 2
    }
}
