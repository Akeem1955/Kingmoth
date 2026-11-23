package com.kingmoth.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * An exact fraction used for balance multipliers, so that stat derivation gives the same whole numbers on
 * every device and on the server. Floating point is avoided because rounding could differ between platforms.
 *
 * Config files write a rational as a string: `"3"` or `"1/2"`.
 */
@ConsistentCopyVisibility
@Serializable(with = RationalSerializer::class)
public data class Rational private constructor(
    val numerator: Long,
    val denominator: Long,
) : Comparable<Rational> {
    /** True when the value is below zero. */
    public val isNegative: Boolean get() = numerator < 0

    /** Returns `floor(value * this)` as a whole number. */
    public fun floorTimes(value: Long): Long = Math.floorDiv(Math.multiplyExact(value, numerator), denominator)

    override fun compareTo(other: Rational): Int =
        Math.multiplyExact(numerator, other.denominator).compareTo(Math.multiplyExact(other.numerator, denominator))

    override fun toString(): String = if (denominator == 1L) "$numerator" else "$numerator/$denominator"

    public companion object {
        /** Zero. */
        public val ZERO: Rational = Rational(0, 1)

        /** One. */
        public val ONE: Rational = Rational(1, 1)

        /** Creates a reduced rational. The denominator must be positive. */
        public fun of(
            numerator: Long,
            denominator: Long = 1,
        ): Rational {
            require(denominator > 0) { "denominator must be positive, was $denominator" }
            val divisor = gcd(kotlin.math.abs(numerator), denominator).coerceAtLeast(1)
            return Rational(numerator / divisor, denominator / divisor)
        }

        /** Parses `"a"` or `"a/b"`. Returns null when the text is not a valid rational. */
        public fun parse(text: String): Rational? {
            val parts = text.trim().split("/")
            if (parts.size > 2) return null
            val numerator = parts[0].trim().toLongOrNull()
            val denominator = if (parts.size == 1) 1L else parts[1].trim().toLongOrNull()
            val valid = numerator != null && denominator != null && denominator > 0
            return if (valid) of(checkNotNull(numerator), checkNotNull(denominator)) else null
        }

        private tailrec fun gcd(
            a: Long,
            b: Long,
        ): Long = if (b == 0L) a else gcd(b, a % b)
    }
}

/** Serializes a [Rational] as `"a"` or `"a/b"`. */
public object RationalSerializer : KSerializer<Rational> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Rational", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: Rational,
    ) {
        encoder.encodeString(value.toString())
    }

    override fun deserialize(decoder: Decoder): Rational {
        val text = decoder.decodeString()
        return Rational.parse(text) ?: throw SerializationException("'$text' is not a rational like \"3\" or \"1/2\"")
    }
}
