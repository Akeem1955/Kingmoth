package com.kingmoth.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One verified Rep as the device recorded it. Camera frames and body keypoints never appear in any type in this
 * module, so they cannot be sent by accident.
 */
@Serializable
public data class RepRecordDto(
    val recordId: String,
    val exercise: String,
    val timestampMs: Long,
    val duelId: String? = null,
)

/** A batch of Rep records from one Workout_Session. */
@Serializable
public data class RepBatchDto(
    val sessionId: String,
    val records: List<RepRecordDto>,
)

/** One GPS fix. Coordinates are sent only as part of a Run_Record. */
@Serializable
public data class LocationFixDto(
    val timeMs: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    val isMock: Boolean,
)

/** A run as the device recorded it. The server computes distance and verification itself. */
@Serializable
public data class RunRecordDto(
    val recordId: String,
    val startMs: Long,
    val endMs: Long,
    val steps: Long?,
    val fixes: List<LocationFixDto>,
)

/** Where a hydration entry came from. */
@Serializable
public enum class EntrySource {
    @SerialName("app")
    APP,

    @SerialName("health_connect")
    HEALTH_CONNECT,
}

/** One logged water amount. */
@Serializable
public data class HydrationEntryDto(
    val recordId: String,
    val timestampMs: Long,
    val ml: Int,
    val source: EntrySource,
    val externalId: String? = null,
)

/** Where a food's nutrient values came from. */
@Serializable
public enum class FoodSource {
    @SerialName("open_food_facts")
    OPEN_FOOD_FACTS,

    @SerialName("gemini")
    GEMINI,

    @SerialName("manual")
    MANUAL,
}

/** The meal a food was eaten at. */
@Serializable
public enum class MealType {
    @SerialName("breakfast")
    BREAKFAST,

    @SerialName("lunch")
    LUNCH,

    @SerialName("dinner")
    DINNER,

    @SerialName("snack")
    SNACK,
}

/** One Food_Log entry, with nutrients already scaled to the eaten amount. */
@Serializable
public data class FoodLogEntryDto(
    val recordId: String,
    val timestampMs: Long,
    val meal: MealType,
    val name: String,
    val grams: Int,
    val kcal: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val source: FoodSource,
)

/** The ledger's answer for each submitted record. */
@Serializable
public enum class RecordStatus {
    @SerialName("accepted")
    ACCEPTED,

    @SerialName("already_accepted")
    ALREADY_ACCEPTED,

    @SerialName("rejected")
    REJECTED,
}

/** The result for one record in a batch. */
@Serializable
public data class RecordResultDto(
    val recordId: String,
    val status: RecordStatus,
    val reason: String? = null,
)

/** The result of a batch submission. */
@Serializable
public data class BatchResultDto(
    val results: List<RecordResultDto>,
)

/** The server's verdict on a run. */
@Serializable
public data class RunResultDto(
    val recordId: String,
    val status: RecordStatus,
    val distanceMeters: Long,
    val verified: Boolean,
    val reason: String?,
)
