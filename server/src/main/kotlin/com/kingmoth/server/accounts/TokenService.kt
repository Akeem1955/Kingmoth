package com.kingmoth.server.accounts

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.interfaces.JWTVerifier
import com.auth0.jwt.interfaces.Payload
import com.kingmoth.protocol.TokensDto
import com.kingmoth.server.Database
import com.kingmoth.server.queryOne
import com.kingmoth.server.update
import com.kingmoth.server.uuid
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection
import java.time.Clock
import java.time.Duration
import java.util.Base64
import java.util.UUID

/** The claims of a valid access token. */
data class Principal(
    val accountId: UUID,
    val generation: Int,
)

/**
 * Access and refresh tokens. Access tokens carry the account's token generation; bumping it in the database signs
 * the account out everywhere at the next request.
 */
class TokenService(
    private val db: Database,
    jwtSecret: String,
    private val issuer: String,
    private val clock: Clock,
) {
    private val algorithm = Algorithm.HMAC256(jwtSecret)
    private val random = SecureRandom()

    /** The JWT verifier the auth plugin uses. */
    val verifier: JWTVerifier = JWT.require(algorithm).withIssuer(issuer).build()

    /** Issues a token pair inside an open transaction. */
    fun issue(
        c: Connection,
        accountId: UUID,
        generation: Int,
    ): TokensDto {
        val now = clock.instant()
        val accessExpiry = now.plus(ACCESS_LIFETIME)
        val access =
            JWT
                .create()
                .withIssuer(issuer)
                .withSubject(accountId.toString())
                .withClaim(GENERATION_CLAIM, generation)
                .withIssuedAt(now)
                .withExpiresAt(accessExpiry)
                .sign(algorithm)
        val refresh =
            Base64.getUrlEncoder().withoutPadding().encodeToString(
                ByteArray(REFRESH_BYTES).also(random::nextBytes),
            )
        c.update(
            "INSERT INTO refresh_tokens (token_hash, account_id, expires_at) VALUES (?, ?, ?)",
            sha256(refresh),
            accountId,
            now.plus(REFRESH_LIFETIME),
        )
        return TokensDto(accountId.toString(), access, refresh, accessExpiry.toEpochMilli())
    }

    /** Exchanges a refresh token for new tokens. The old refresh token stops working. */
    suspend fun refresh(refreshToken: String): TokensDto? =
        db.transaction { c ->
            val id =
                c.queryOne(
                    USE_REFRESH_TOKEN,
                    sha256(refreshToken),
                    clock.instant(),
                ) { it.uuid(1) }
            id?.let { accountId -> generation(c, accountId)?.let { issue(c, accountId, it) } }
        }

    /** Whether a token's generation is still current. */
    suspend fun isCurrent(principal: Principal): Boolean =
        db.transaction { c -> generation(c, principal.accountId) == principal.generation }

    /** Signs the account out on every device. */
    fun revokeAll(
        c: Connection,
        accountId: UUID,
    ) {
        c.update("UPDATE token_generations SET generation = generation + 1 WHERE account_id = ?", accountId)
        c.update("UPDATE refresh_tokens SET revoked = TRUE WHERE account_id = ?", accountId)
    }

    /** The principal in a verified token, or null when the claims are malformed. */
    fun principalOf(jwt: Payload): Principal? {
        val id = runCatching { UUID.fromString(jwt.subject) }.getOrNull()
        val generation = jwt.getClaim(GENERATION_CLAIM).asInt()
        return if (id != null && generation != null) Principal(id, generation) else null
    }

    /** The current generation of an account that is not being deleted. */
    fun generation(
        c: Connection,
        accountId: UUID,
    ): Int? =
        c.queryOne(
            "SELECT g.generation FROM token_generations g JOIN accounts a ON a.id = g.account_id " +
                "WHERE g.account_id = ? AND a.deletion_scheduled_at IS NULL",
            accountId,
        ) { it.getInt(1) }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        val USE_REFRESH_TOKEN =
            """
            UPDATE refresh_tokens SET revoked = TRUE
            WHERE token_hash = ? AND revoked = FALSE AND expires_at > ?
            RETURNING account_id
            """.trimIndent()
        const val GENERATION_CLAIM = "gen"
        const val REFRESH_BYTES = 32
        val ACCESS_LIFETIME: Duration = Duration.ofMinutes(15)
        val REFRESH_LIFETIME: Duration = Duration.ofDays(30)
    }
}
