package com.kingmoth.core.combat

/**
 * How a Fighter's Energy_Pool is spread over the rounds of a Match. The pool is split into equal round shares over
 * the regular rounds ([com.kingmoth.core.config.CombatTable.regularRounds]). Round 1 opens with one share plus the
 * remainder, each later regular round or sudden-death round releases the next unreleased share, and energy a
 * Fighter does not spend carries forward. The shares add up to the pool, so a Fighter never spends more than it
 * brought into the Match.
 */
public object RoundEnergy {
    /** One round share: [pool] split over [rounds] regular rounds, rounded down. */
    public fun share(
        pool: Int,
        rounds: Int,
    ): Int {
        require(rounds > 0) { "a Match has at least one regular round" }
        return pool / rounds
    }

    /** The energy round 1 opens with: one [share] plus what is left after splitting [pool] over [rounds]. */
    public fun opening(
        pool: Int,
        rounds: Int,
    ): Int = share(pool, rounds) + pool % rounds

    /**
     * [f] at the start of a new round: the next unreleased share added to the energy it has left, or [f] unchanged
     * when every share has been released.
     */
    public fun release(f: FighterState): FighterState =
        if (f.unreleasedShares > 0) {
            f.copy(energy = f.energy + f.roundShare, unreleasedShares = f.unreleasedShares - 1)
        } else {
            f
        }
}
