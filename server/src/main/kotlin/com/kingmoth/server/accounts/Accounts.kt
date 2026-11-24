package com.kingmoth.server.accounts

import com.kingmoth.core.account.UsernameProblem
import com.kingmoth.core.account.UsernameValidator
import com.kingmoth.core.config.RatingConfig
import com.kingmoth.protocol.TokensDto
import com.kingmoth.server.Database
import com.kingmoth.server.queryOne
import com.kingmoth.server.update
import de.mkammerer.argon2.Argon2Factory
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** Why a registration failed. */
sealed interface RegistrationError {
    /** A username rule was broken. */
    data class Username(
        val problem: UsernameProblem,
    ) : RegistrationError

    /** The password is shorter than the minimum. */
    data class WeakPassword(
        val minLength: Int,
    ) : RegistrationError

    /** The time zone is not a valid IANA zone id. */
    data object InvalidTimeZone : RegistrationError
}

/** The result of a registration. */
sealed interface RegistrationResult {
    /** The account exists and the player is signed in. */
    data class Created(
        val tokens: TokensDto,
    ) : RegistrationResult

    /** Nothing was created. */
    data class Rejected(
        val error: RegistrationError,
    ) : RegistrationResult
}

/** Accounts and passwords. Passwords are hashed with Argon2id and never stored or logged in plain text. */
class AccountService(
    private val db: Database,
    private val tokens: TokenService,
    private val rating: RatingConfig,
    private val clock: Clock,
) {
    private val argon2 = Argon2Factory.create(Argon2Factory.Argon2Types.ARGON2id)

    /** Registers a new account and signs it in. */
    suspend fun register(
        username: String,
        password: String,
        timeZone: String,
    ): RegistrationResult {
        val early =
            when {
                password.length < MIN_PASSWORD -> RegistrationError.WeakPassword(MIN_PASSWORD)
                timeZone !in ZoneId.getAvailableZoneIds() -> RegistrationError.InvalidTimeZone
                else -> null
            }
        if (early != null) return RegistrationResult.Rejected(early)
        val hash = argon2.hash(ARGON_ITERATIONS, ARGON_MEMORY_KB, ARGON_PARALLELISM, password.toCharArray())
        return db.transaction { c ->
            val problem =
                UsernameValidator.problem(username) { lower ->
                    c.queryOne("SELECT 1 FROM accounts WHERE username_lower = ?", lower) { true } != null
                }
            if (problem != null) {
                RegistrationResult.Rejected(RegistrationError.Username(problem))
            } else {
                val id = UUID.randomUUID()
                val now = clock.instant()
                c.update(
                    INSERT_ACCOUNT,
                    id,
                    username,
                    UsernameValidator.normalize(username),
                    hash,
                    timeZone,
                    now,
                )
                c.update("INSERT INTO token_generations (account_id, generation) VALUES (?, 0)", id)
                c.update(
                    "INSERT INTO ratings (account_id, rating, reached_at) VALUES (?, ?, ?)",
                    id,
                    rating.initialRating,
                    now,
                )
                RegistrationResult.Created(tokens.issue(c, id, 0))
            }
        }
    }

    /** Signs in, or returns null for wrong credentials or an account scheduled for deletion. */
    suspend fun login(
        username: String,
        password: String,
    ): TokensDto? =
        db.transaction { c ->
            val row =
                c.queryOne(
                    SELECT_LOGIN,
                    UsernameValidator.normalize(username),
                ) {
                    Triple(
                        it.getObject("id", UUID::class.java),
                        it.getString("password_hash"),
                        it.getInt("generation"),
                    )
                }
            row
                ?.takeIf {
                    argon2.verify(
                        it.second,
                        password.toCharArray(),
                    )
                }?.let { tokens.issue(c, it.first, it.third) }
        }

    /** Schedules deletion of all the player's data and signs every device out at once. */
    suspend fun requestDeletion(accountId: UUID): Instant =
        db.transaction { c ->
            val at = clock.instant().plus(DELETION_DELAY)
            c.update("UPDATE accounts SET deletion_scheduled_at = ? WHERE id = ?", at, accountId)
            tokens.revokeAll(c, accountId)
            at
        }

    /** Deletes every account whose scheduled time has passed. Cascading keys remove every activity record and route. */
    suspend fun runDeletions(): Int =
        db.transaction { c ->
            c.update(
                "DELETE FROM accounts WHERE deletion_scheduled_at IS NOT NULL AND deletion_scheduled_at <= ?",
                clock.instant(),
            )
        }

    private companion object {
        val INSERT_ACCOUNT =
            """
            INSERT INTO accounts (id, username, username_lower, password_hash, time_zone, created_at)
            VALUES (?, ?, ?, ?, ?, ?)
            """.trimIndent()
        val SELECT_LOGIN =
            """
            SELECT a.id, a.password_hash, g.generation FROM accounts a
            JOIN token_generations g ON g.account_id = a.id
            WHERE a.username_lower = ? AND a.deletion_scheduled_at IS NULL
            """.trimIndent()
        const val MIN_PASSWORD = 8
        val DELETION_DELAY: Duration = Duration.ofDays(30)
        const val ARGON_ITERATIONS = 3
        const val ARGON_MEMORY_KB = 65_536
        const val ARGON_PARALLELISM = 1
    }
}
