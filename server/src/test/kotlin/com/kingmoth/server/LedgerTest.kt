package com.kingmoth.server

import com.kingmoth.protocol.BatchResultDto
import com.kingmoth.protocol.EntrySource
import com.kingmoth.protocol.HydrationEntryDto
import com.kingmoth.protocol.LeaderboardRowDto
import com.kingmoth.protocol.LocationFixDto
import com.kingmoth.protocol.RecordStatus
import com.kingmoth.protocol.RepBatchDto
import com.kingmoth.protocol.RepRecordDto
import com.kingmoth.protocol.RunRecordDto
import com.kingmoth.protocol.RunResultDto
import com.kingmoth.protocol.StatsDto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import java.util.UUID

private suspend fun HttpClient.reps(
    token: String,
    records: List<RepRecordDto>,
): BatchResultDto =
    post("/reps") {
        bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody(RepBatchDto(UUID.randomUUID().toString(), records))
    }.body()

private suspend fun HttpClient.stats(token: String): StatsDto =
    get("/stats?scope=lifetime") {
        bearerAuth(token)
    }.body()

class LedgerTest :
    FunSpec({
        test("each Rep record is accepted once, and stats come only from the server's ledger") {
            TestServer.run {
                val client = jsonClient()
                val me = client.newPlayer()
                val now = System.currentTimeMillis() - 120_000
                // Twenty squats two seconds apart: slow enough for the squat Form_Rules.
                val squats = (0 until 20).map { RepRecordDto(UUID.randomUUID().toString(), "squat", now + it * 2_000L) }
                client
                    .reps(me.accessToken, squats)
                    .results
                    .map { it.status }
                    .toSet() shouldBe
                    setOf(RecordStatus.ACCEPTED)
                client
                    .reps(me.accessToken, squats)
                    .results
                    .map { it.status }
                    .toSet() shouldBe
                    setOf(RecordStatus.ALREADY_ACCEPTED)
                val conversion = TestServer.game.conversion
                val expectedHealth =
                    conversion.exercises
                        .getValue(
                            com.kingmoth.core.model.Exercise.SQUAT,
                        ).perRep
                        .floorTimes(20)
                val stats = client.stats(me.accessToken)
                stats.health shouldBe expectedHealth.toInt()
                stats.energy shouldBe conversion.energyPerRep.floorTimes(20).toInt()
            }
        }

        test("Reps faster than the Form_Rules allow are stored but never count") {
            TestServer.run {
                val client = jsonClient()
                val me = client.newPlayer()
                val now = System.currentTimeMillis() - 60_000
                val burst = (0 until 10).map { RepRecordDto(UUID.randomUUID().toString(), "pushup", now + it * 10L) }
                client.reps(me.accessToken, burst)
                client.stats(me.accessToken).energy shouldBe
                    TestServer.game.conversion.energyPerRep
                        .floorTimes(1)
                        .toInt()
                val unknown = client.reps(me.accessToken, listOf(RepRecordDto("x", "teleport", now)))
                unknown.results.single().status shouldBe RecordStatus.REJECTED
            }
        }

        test("the server computes run distance and verification, ignoring any client claim") {
            TestServer.run {
                val client = jsonClient()
                val me = client.newPlayer()
                val start = System.currentTimeMillis() - 3_600_000
                // About 3 m/s north for 10 minutes, one fix per second.
                val fixes =
                    (0..600).map {
                        LocationFixDto(
                            start + it * 1_000L,
                            6.5 + it * 0.000027,
                            3.4,
                            5.0,
                            isMock = false,
                        )
                    }
                val run =
                    RunRecordDto(UUID.randomUUID().toString(), start, start + 600_000, steps = 2_100, fixes = fixes)
                val result =
                    client
                        .post("/runs") {
                            bearerAuth(me.accessToken)
                            contentType(ContentType.Application.Json)
                            setBody(run)
                        }.body<RunResultDto>()
                result.verified shouldBe true
                (result.distanceMeters in 1_700..1_900) shouldBe true
                client.stats(me.accessToken).stamina shouldBe
                    TestServer.game.conversion.staminaPerKm
                        .floorTimes(result.distanceMeters)
                        .toInt() / 1000 +
                    if (result.distanceMeters >= 1609) TestServer.game.conversion.runChallengeStamina else 0

                val mocked =
                    run.copy(
                        recordId = UUID.randomUUID().toString(),
                        fixes = fixes.map { it.copy(isMock = true) },
                    )
                client
                    .post("/runs") {
                        bearerAuth(me.accessToken)
                        contentType(ContentType.Application.Json)
                        setBody(mocked)
                    }.body<RunResultDto>()
                    .verified shouldBe false

                val claim = """{"recordId":"r","startMs":0,"endMs":1,"steps":1,"fixes":[],"distanceMeters":42000}"""
                client
                    .post("/runs") {
                        bearerAuth(me.accessToken)
                        contentType(ContentType.Application.Json)
                        setBody(claim)
                    }.status shouldBe HttpStatusCode.BadRequest
            }
        }

        test("hydration entries are range-checked and deduplicated") {
            TestServer.run {
                val client = jsonClient()
                val me = client.newPlayer()
                val entry =
                    HydrationEntryDto(UUID.randomUUID().toString(), System.currentTimeMillis(), 500, EntrySource.APP)

                suspend fun send(e: HydrationEntryDto) =
                    client
                        .post("/hydration") {
                            bearerAuth(me.accessToken)
                            contentType(ContentType.Application.Json)
                            setBody(listOf(e))
                        }.body<BatchResultDto>()
                        .results
                        .single()
                        .status
                send(entry) shouldBe RecordStatus.ACCEPTED
                send(entry) shouldBe RecordStatus.ALREADY_ACCEPTED
                send(entry.copy(recordId = UUID.randomUUID().toString(), ml = 0)) shouldBe RecordStatus.REJECTED
            }
        }

        test("the leaderboard lists new players at the initial rating") {
            TestServer.run {
                val client = jsonClient()
                val me = client.newPlayer("lb")
                val rows = client.get("/leaderboard") { bearerAuth(me.accessToken) }.body<List<LeaderboardRowDto>>()
                rows.single().rating shouldBe TestServer.game.rating.initialRating
            }
        }
    })
