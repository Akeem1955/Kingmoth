package com.kingmoth.core.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A player action that a touch control or a key can trigger. */
@Serializable
public enum class ControlAction {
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

    @SerialName("block")
    BLOCK,

    @SerialName("jump")
    JUMP,

    @SerialName("crouch")
    CROUCH,
}

/** Control mappings (`controls.json`). Keys are keypad labels ("2", "4") and Android key names ("DPAD_LEFT"). */
@Serializable
public data class ControlsConfig(
    val version: Int,
    val keypad: Map<String, ControlAction>,
    val keyboard: Map<String, ControlAction>,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        ControlAction.entries.forEach { action ->
            p.check(action in keyboard.values, "keyboard") { "has no key for ${action.name.lowercase()}" }
        }
        // The keypad drives Campaign Stages, which have no jump or crouch.
        ControlAction.entries.filterNot { it == ControlAction.JUMP || it == ControlAction.CROUCH }.forEach { action ->
            p.check(action in keypad.values, "keypad") { "has no key for ${action.name.lowercase()}" }
        }
        p.check(ControlAction.JUMP !in keypad.values && ControlAction.CROUCH !in keypad.values, "keypad") {
            "must not map jump or crouch, which Stages do not have"
        }
        p.check(keypad.keys.all { it in KEYPAD_LABELS }, "keypad") { "keys must be phone keypad labels" }
        return p.all
    }
}

/** Every time limit from the requirements (`timeouts.json`). */
@Serializable
public data class TimeoutsConfig(
    val version: Int,
    val repositionPromptMs: Long,
    val bodyLostMs: Long,
    val cameraStallMs: Long,
    val formFaultVisibleMs: Long,
    val ledgerSubmitTimeoutMs: Long,
    val maxSubmitAttempts: Int,
    val matchReconnectSeconds: Long,
    val bracketJoinSeconds: Long,
    val rankedPromptSeconds: Long,
    val duelInviteSeconds: Long,
    val duelReconnectSeconds: Long,
    val gpsLostMs: Long,
    val hatchMinMs: Long,
    val hatchMaxMs: Long,
    val sprintMinSeconds: Long,
    val sprintMaxSeconds: Long,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        listOf(
            "repositionPromptMs" to repositionPromptMs,
            "bodyLostMs" to bodyLostMs,
            "cameraStallMs" to cameraStallMs,
            "formFaultVisibleMs" to formFaultVisibleMs,
            "ledgerSubmitTimeoutMs" to ledgerSubmitTimeoutMs,
            "maxSubmitAttempts" to maxSubmitAttempts.toLong(),
            "matchReconnectSeconds" to matchReconnectSeconds,
            "bracketJoinSeconds" to bracketJoinSeconds,
            "rankedPromptSeconds" to rankedPromptSeconds,
            "duelInviteSeconds" to duelInviteSeconds,
            "duelReconnectSeconds" to duelReconnectSeconds,
            "gpsLostMs" to gpsLostMs,
            "hatchMinMs" to hatchMinMs,
            "sprintMinSeconds" to sprintMinSeconds,
        ).forEach { (field, value) -> p.positive(value, field) }
        p.check(hatchMaxMs >= hatchMinMs, "hatchMaxMs") { "must be at least hatchMinMs" }
        p.check(sprintMaxSeconds >= sprintMinSeconds, "sprintMaxSeconds") { "must be at least sprintMinSeconds" }
        return p.all
    }
}

/** The Ranked_Rating constants (`rating.json`). */
@Serializable
public data class RatingConfig(
    val version: Int,
    val kFactor: Int,
    val initialRating: Int,
    val scale: Int,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.positive(kFactor.toLong(), "kFactor")
        p.nonNegative(initialRating.toLong(), "initialRating")
        p.positive(scale.toLong(), "scale")
        return p.all
    }
}

private val KEYPAD_LABELS = setOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
