package com.kingmoth.core.combat

/**
 * A tiny seeded random generator whose whole state is one Long, so it can live inside immutable game state and
 * replay identically on the client and the server.
 */
public data class SplitMix64(
    val state: Long,
) {
    /** Returns the next value and the advanced generator. */
    public fun next(): Pair<Long, SplitMix64> {
        val advanced = state + GOLDEN_GAMMA
        var z = advanced
        z = (z xor (z ushr SHIFT_A)) * MIX_A
        z = (z xor (z ushr SHIFT_B)) * MIX_B
        return (z xor (z ushr SHIFT_C)) to SplitMix64(advanced)
    }

    /** Returns a value in `0 until bound` and the advanced generator. */
    public fun nextInt(bound: Int): Pair<Int, SplitMix64> {
        require(bound > 0) { "bound must be positive" }
        val (value, next) = next()
        return Math.floorMod(value, bound.toLong()).toInt() to next
    }

    private companion object {
        const val GOLDEN_GAMMA = -0x61c8864680b583ebL
        const val MIX_A = -0x40a7b892e31b1a47L
        const val MIX_B = -0x6b2fb644ecceee15L
        const val SHIFT_A = 30
        const val SHIFT_B = 27
        const val SHIFT_C = 31
    }
}
