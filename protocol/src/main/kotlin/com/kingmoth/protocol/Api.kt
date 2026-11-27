package com.kingmoth.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The JSON settings both sides use. Unknown fields are rejected so a client cannot slip in derived values. */
public val KingMothJson: Json =
    Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        explicitNulls = false
        classDiscriminator = "type"
    }

/** Registration request. */
@Serializable
public data class RegisterRequest(
    val username: String,
    val password: String,
    val timeZone: String,
)

/** Sign-in request. */
@Serializable
public data class LoginRequest(
    val username: String,
    val password: String,
)

/** Refresh request. */
@Serializable
public data class RefreshRequest(
    val refreshToken: String,
)

/** Tokens issued by the server. */
@Serializable
public data class TokensDto(
    val accountId: String,
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAtMs: Long,
)

/** An error the client can show. [code] is stable; [message] is for people. */
@Serializable
public data class ErrorDto(
    val code: String,
    val message: String,
)

/** The derived pool for one mode scope. Only the server produces this. */
@Serializable
public data class StatsDto(
    val scope: String,
    val health: Int,
    val armor: Int,
    val attack: Int,
    val stamina: Int,
    val energy: Int,
    val energyCap: Int,
)

/** Profile data loaded at sign-in. */
@Serializable
public data class ProfileDto(
    val accountId: String,
    val username: String,
    val timeZone: String,
    val rating: Int,
    val lifetimeReps: Long,
    val verifiedRunMeters: Long,
    val deletionScheduledAtMs: Long?,
)

/** A Leaderboard row. */
@Serializable
public data class LeaderboardRowDto(
    val rank: Int,
    val username: String,
    val rating: Int,
)

/** The answer to an account deletion request. */
@Serializable
public data class DeletionDto(
    val scheduledAtMs: Long,
)

/** One food from a nutrition lookup, per 100 g. */
@Serializable
public data class FoodCandidateDto(
    val name: String,
    val source: FoodSource,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val servingGrams: Double?,
    val estimatedGrams: Double? = null,
)

/** Foods matching a text search or found in a Food_Photo. */
@Serializable
public data class FoodCandidatesDto(
    val foods: List<FoodCandidateDto>,
)

/** A player input in an online Match. */
@Serializable
public enum class InputAction {
    @SerialName("moveLeft")
    MOVE_LEFT,

    @SerialName("moveRight")
    MOVE_RIGHT,

    @SerialName("punch")
    PUNCH,

    @SerialName("kick")
    KICK,

    @SerialName("combo")
    COMBO,

    @SerialName("blockStart")
    BLOCK_START,

    @SerialName("blockEnd")
    BLOCK_END,

    @SerialName("jump")
    JUMP,

    @SerialName("crouchStart")
    CROUCH_START,

    @SerialName("crouchEnd")
    CROUCH_END,
}

/** Messages a client sends over the Match WebSocket. None of them can carry stats or energy. */
@Serializable
public sealed interface ClientMsg {
    /** Join the ranked queue as the roster Fighter [fighterId]. The Fighter changes only the special move. */
    @Serializable
    @SerialName("queue")
    public data class Queue(
        val fighterId: String,
    ) : ClientMsg

    /** Leave the ranked queue. */
    @Serializable
    @SerialName("cancel")
    public data object Cancel : ClientMsg

    /** One input, numbered so the server can report rejections. */
    @Serializable
    @SerialName("input")
    public data class Input(
        val seq: Long,
        val action: InputAction,
    ) : ClientMsg

    /** Rejoin a Match after a dropped connection. */
    @Serializable
    @SerialName("resume")
    public data class Resume(
        val matchId: String,
    ) : ClientMsg
}

/** One Fighter in a snapshot. */
@Serializable
public data class FighterSnapshot(
    val x: Int,
    val facingRight: Boolean,
    val health: Int,
    val maxHealth: Int,
    val energy: Int,
    val startEnergy: Int,
    val attacking: String?,
    val blocking: Boolean,
    val insufficientEnergy: Boolean,
    val fighterId: String,
    val attackTicks: Int?,
    val height: Int,
    val crouching: Boolean,
)

/** The authoritative Match state the client renders. */
@Serializable
public data class MatchSnapshot(
    val tick: Long,
    val round: Int,
    val roundsToWin: Int,
    val secondsLeft: Int?,
    val you: FighterSnapshot,
    val opponent: FighterSnapshot,
    val yourRoundWins: Int,
    val opponentRoundWins: Int,
)

/** Messages the server sends over the Match WebSocket. */
@Serializable
public sealed interface ServerMsg {
    /** Waiting in the queue. [promptDue] asks the client to offer keep waiting or cancel. */
    @Serializable
    @SerialName("queued")
    public data class Queued(
        val waitedSeconds: Long,
        val promptDue: Boolean,
    ) : ServerMsg

    /** Paired with an opponent. */
    @Serializable
    @SerialName("matched")
    public data class Matched(
        val matchId: String,
        val opponentUsername: String,
        val opponentRating: Int,
    ) : ServerMsg

    /** The state after a tick. */
    @Serializable
    @SerialName("snapshot")
    public data class Snapshot(
        val state: MatchSnapshot,
    ) : ServerMsg

    /** An input was discarded. */
    @Serializable
    @SerialName("inputRejected")
    public data class InputRejected(
        val seq: Long,
        val reason: String,
    ) : ServerMsg

    /** The opponent dropped and has [secondsToReconnect] left. */
    @Serializable
    @SerialName("opponentDisconnected")
    public data class OpponentDisconnected(
        val secondsToReconnect: Long,
    ) : ServerMsg

    /** The Match is over. */
    @Serializable
    @SerialName("matchEnded")
    public data class MatchEnded(
        val youWon: Boolean,
        val newRating: Int,
        val remainingEnergy: Int,
        val byForfeit: Boolean,
    ) : ServerMsg

    /** A request failed. */
    @Serializable
    @SerialName("error")
    public data class Error(
        val code: String,
        val message: String,
    ) : ServerMsg
}
