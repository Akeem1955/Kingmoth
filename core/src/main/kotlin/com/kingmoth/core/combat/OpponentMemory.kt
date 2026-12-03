package com.kingmoth.core.combat

/** What the computer sees the player do, as the habit model counts it. */
public enum class PlayerHabit {
    ATTACK,
    BLOCK,
    JUMP,
    CROUCH,
    APPROACH,
    RETREAT,
    IDLE,
}

/**
 * What the computer has learned about the player during the Match. It keeps a habit model: for each pair of the
 * player's previous habit and the distance band, how often each next habit followed (an n-gram model, n = 2). It
 * also keeps the player's state on the previous tick to spot new actions, its own attack times for cooldowns, the
 * reaction delay it rolled for the attack it is currently reacting to, and the neutral [plan] it committed to on
 * [planTick].
 */
public data class OpponentMemory(
    val lastSeen: FighterState? = null,
    val lastHabit: PlayerHabit = PlayerHabit.IDLE,
    val habitCounts: List<Int> = List(CONTEXTS * HABITS) { 0 },
    val idleTicks: Int = 0,
    val lastAttackTick: Long? = null,
    val lastSpecialTick: Long? = null,
    val reactionDelay: Int = 0,
    val plan: OpponentIntent? = null,
    val planTick: Long = 0,
) {
    /** How many player habits the model has counted. */
    public val seen: Int get() = habitCounts.sum()

    /**
     * The chance of each next habit in distance [band], from the counts after the player's last habit, smoothed so
     * an unseen habit is still possible.
     */
    public fun predict(band: Int): Map<PlayerHabit, Double> {
        val base = context(lastHabit, band) * HABITS
        val counts = PlayerHabit.entries.map { habitCounts[base + it.ordinal] + SMOOTHING }
        val total = counts.sum().toDouble()
        return PlayerHabit.entries.associateWith { counts[it.ordinal] / total }
    }

    /**
     * This memory after watching the player as [them] for one more tick, with the computer at [meX] and the gap in
     * distance [band]. [idleAfter] is how many still ticks count as the player waiting.
     */
    internal fun observe(
        them: FighterState,
        meX: Int,
        band: Int,
        idleAfter: Int,
    ): OpponentMemory {
        val prev = lastSeen ?: return copy(lastSeen = them)
        val habit = habitOf(prev, them, meX)
        val still = habit == null && them.x == prev.x
        val idle = if (still) idleTicks + 1 else 0
        val waited = still && idle >= idleAfter && lastHabit != PlayerHabit.IDLE
        val seenHabit = habit ?: PlayerHabit.IDLE.takeIf { waited }
        val counted = seenHabit?.let { recorded(it, band) } ?: this
        return counted.copy(lastSeen = them, idleTicks = if (seenHabit != null) 0 else idle)
    }

    /** This memory after the computer itself sent [actions] on [tick], for its attack cooldowns. */
    internal fun acted(
        actions: List<Action>,
        tick: Long,
    ): OpponentMemory {
        val attack = actions.filterIsInstance<Action.Attack>().firstOrNull() ?: return this
        return copy(
            lastAttackTick = tick,
            lastSpecialTick = if (attack.kind == AttackKind.COMBO) tick else lastSpecialTick,
        )
    }

    private fun recorded(
        habit: PlayerHabit,
        band: Int,
    ): OpponentMemory {
        val index = context(lastHabit, band) * HABITS + habit.ordinal
        return copy(habitCounts = habitCounts.mapIndexed { i, n -> if (i == index) n + 1 else n }, lastHabit = habit)
    }

    private fun habitOf(
        prev: FighterState,
        them: FighterState,
        meX: Int,
    ): PlayerHabit? {
        val attack = them.action
        val prevAttack = prev.action
        val step = them.x - prev.x
        val toward = (meX - them.x) * step > 0
        // Walking repeats every tick, so a walk counts once until the player does something else.
        val walk = if (toward) PlayerHabit.APPROACH else PlayerHabit.RETREAT
        return when {
            attack != null && (prevAttack == null || attack.elapsed < prevAttack.elapsed) -> PlayerHabit.ATTACK
            them.blocking && !prev.blocking -> PlayerHabit.BLOCK
            them.airTick != null && prev.airTick == null -> PlayerHabit.JUMP
            them.crouching && !prev.crouching -> PlayerHabit.CROUCH
            step != 0 && them.airTick == null && walk != lastHabit -> walk
            else -> null
        }
    }

    public companion object {
        /** The distance bands the model separates: close, mid and far. */
        public const val BANDS: Int = 3
        private val HABITS = PlayerHabit.entries.size
        private val CONTEXTS = HABITS * BANDS
        private const val SMOOTHING = 1

        private fun context(
            habit: PlayerHabit,
            band: Int,
        ): Int = habit.ordinal * BANDS + band.coerceIn(0, BANDS - 1)
    }
}
