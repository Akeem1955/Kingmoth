package com.kingmoth.core.account

/** A username rule that a registration broke. */
public sealed interface UsernameProblem {
    /** Shorter than [min] characters. */
    public data class TooShort(
        val min: Int,
    ) : UsernameProblem

    /** Longer than [max] characters. */
    public data class TooLong(
        val max: Int,
    ) : UsernameProblem

    /** Contains something other than letters, digits and underscores. */
    public data object InvalidCharacters : UsernameProblem

    /** Already used by another account, compared case-insensitively. */
    public data object Taken : UsernameProblem
}

/** The username rules from the requirements: 3 to 20 ASCII letters, digits or underscores, unique ignoring case. */
public object UsernameValidator {
    /** The shortest allowed username. */
    public const val MIN_LENGTH: Int = 3

    /** The longest allowed username. */
    public const val MAX_LENGTH: Int = 20

    private val allowed = Regex("^[A-Za-z0-9_]+$")

    /** The first rule [username] breaks, given a check for whether its lowercase form is taken. */
    public fun problem(
        username: String,
        isTaken: (String) -> Boolean,
    ): UsernameProblem? =
        when {
            username.length < MIN_LENGTH -> UsernameProblem.TooShort(MIN_LENGTH)
            username.length > MAX_LENGTH -> UsernameProblem.TooLong(MAX_LENGTH)
            !allowed.matches(username) -> UsernameProblem.InvalidCharacters
            isTaken(normalize(username)) -> UsernameProblem.Taken
            else -> null
        }

    /** The form used for uniqueness: lowercase in the root locale. */
    public fun normalize(username: String): String = username.lowercase()
}
