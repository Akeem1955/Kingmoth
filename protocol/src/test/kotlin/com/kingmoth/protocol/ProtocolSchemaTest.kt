package com.kingmoth.protocol

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.serializer

private val clientWritable: List<SerialDescriptor> =
    listOf(
        serializer<RepRecordDto>().descriptor,
        serializer<RepBatchDto>().descriptor,
        serializer<RunRecordDto>().descriptor,
        serializer<LocationFixDto>().descriptor,
        serializer<HydrationEntryDto>().descriptor,
        serializer<FoodLogEntryDto>().descriptor,
        serializer<RegisterRequest>().descriptor,
        serializer<LoginRequest>().descriptor,
        serializer<ClientMsg.Input>().descriptor,
        serializer<ClientMsg.Resume>().descriptor,
    )

/** Field names that would let a client claim derived values, or leak camera data. */
private val forbidden =
    setOf(
        "health",
        "armor",
        "attack",
        "stamina",
        "energy",
        "energyCap",
        "rating",
        "bonus",
        "rejuvenation",
        "nutritionBonus",
        "verified",
        "distanceMeters",
        "status",
        "keypoints",
        "landmarks",
        "frame",
        "image",
        "pose",
    )

class ProtocolSchemaTest :
    FunSpec({
        test("no client-writable message has a field for derived stats, run verdicts or camera data") {
            clientWritable
                .flatMap { d ->
                    d.elementNames.filter { it in forbidden }.map { "${d.serialName}.$it" }
                }.shouldBeEmpty()
        }

        test("an extra field such as energy makes a message invalid") {
            shouldThrow<SerializationException> {
                KingMothJson.decodeFromString<ClientMsg>("""{"type":"input","seq":1,"action":"punch","energy":999}""")
            }
            shouldThrow<SerializationException> {
                KingMothJson.decodeFromString<RunRecordDto>(
                    """{"recordId":"r","startMs":0,"endMs":1,"steps":1,"fixes":[],"distanceMeters":5000}""",
                )
            }
        }

        test("client messages round trip") {
            val msg: ClientMsg = ClientMsg.Input(7, InputAction.KICK)
            KingMothJson.decodeFromString<ClientMsg>(KingMothJson.encodeToString(ClientMsg.serializer(), msg)) shouldBe
                msg
        }

        test("dash inputs serialize as dashLeft and dashRight") {
            val names = mapOf(InputAction.DASH_LEFT to "dashLeft", InputAction.DASH_RIGHT to "dashRight")
            names.forEach { (action, name) ->
                KingMothJson.encodeToString(InputAction.serializer(), action) shouldBe "\"$name\""
                KingMothJson.decodeFromString<ClientMsg>("""{"type":"input","seq":3,"action":"$name"}""") shouldBe
                    ClientMsg.Input(3, action)
            }
        }

        test("matchEnded round trips every outcome") {
            mapOf(
                MatchOutcomeDto.WON to "won",
                MatchOutcomeDto.LOST to "lost",
                MatchOutcomeDto.DRAW to "draw",
            ).forEach { (outcome, name) ->
                val msg: ServerMsg =
                    ServerMsg.MatchEnded(outcome, newRating = 1012, remainingEnergy = 6, byForfeit = false)
                val text = KingMothJson.encodeToString(ServerMsg.serializer(), msg)
                text shouldContain "\"outcome\":\"$name\""
                KingMothJson.decodeFromString<ServerMsg>(text) shouldBe msg
            }
        }
    })
