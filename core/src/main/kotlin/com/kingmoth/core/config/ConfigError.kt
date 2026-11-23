package com.kingmoth.core.config

/** Why a config file could not be loaded. Every case names the file so startup errors are actionable. */
public sealed interface ConfigError {
    /** The file the error belongs to. */
    public val file: String

    /** The file was not found. */
    public data class Missing(
        override val file: String,
    ) : ConfigError

    /** The file is not valid JSON or does not match the schema. */
    public data class Malformed(
        override val file: String,
        val message: String,
    ) : ConfigError

    /** The file parsed, but a field breaks a rule. */
    public data class Invalid(
        override val file: String,
        val field: String,
        val reason: String,
    ) : ConfigError

    /** A human-readable description for logs and the startup error screen. */
    public fun describe(): String =
        when (this) {
            is Missing -> "Config file '$file' is missing"
            is Malformed -> "Config file '$file' is malformed: $message"
            is Invalid -> "Config file '$file' has an invalid field '$field': $reason"
        }
}

/** A field rule violation found while validating one config file. */
public data class FieldProblem(
    val field: String,
    val reason: String,
)

/** Collects field problems while validating a config object. */
internal class Problems {
    private val found = mutableListOf<FieldProblem>()

    val all: List<FieldProblem> get() = found.toList()

    fun check(
        condition: Boolean,
        field: String,
        reason: () -> String,
    ) {
        if (!condition) found += FieldProblem(field, reason())
    }

    fun add(
        field: String,
        reason: String,
    ) {
        found += FieldProblem(field, reason)
    }

    fun nonNegative(
        value: Long,
        field: String,
    ) = check(value >= 0, field) { "must not be negative, was $value" }

    fun positive(
        value: Long,
        field: String,
    ) = check(value > 0, field) { "must be positive, was $value" }

    fun inRange(
        value: Double,
        min: Double,
        max: Double,
        field: String,
    ) = check(value in min..max, field) { "must be between $min and $max, was $value" }
}
