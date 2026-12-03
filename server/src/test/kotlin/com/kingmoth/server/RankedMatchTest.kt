package com.kingmoth.server

import com.kingmoth.protocol.ClientMsg
import com.kingmoth.protocol.InputAction
import com.kingmoth.protocol.LeaderboardRowDto
import com.kingmoth.protocol.MatchOutcomeDto
import com.kingmoth.protocol.RepBatchDto
import com.kingmoth.protocol.RepRecordDto
import com.kingmoth.protocol.ServerMsg
import com.kingmoth.protocol.TokensDto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.receiveDeserialized
import io.ktor.client.plugins.websocket.sendSerialized
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.websocket.close
import kotlinx.coroutines.withTimeout
import java.util.UUID

/** Gives a player enough verified squats and pushups to have health, attack and energy. */
private suspend fun HttpClient.train(token: TokensDto) {
    val start = System.currentTimeMillis() - 600_000
    val records =
        (0 until 30).flatMap { i ->
            listOf(
                RepRecordDto(UUID.randomUUID().toString(), "squat", start + i * 3_000L),
                RepRecordDto(UUID.randomUUID().toString(), "pushup", start + i * 3_000L + 1_500),
            )
        }
    post("/reps") {
        bearerAuth(token.accessToken)
        contentType(ContentType.Application.Json)
        setBody(RepBatchDto(UUID.randomUUID().toString(), records))
    }
}

private suspend inline fun <reified T : ServerMsg> DefaultClientWebSocketSession.next(): T {
    while (true) {
        val msg = receiveDeserialized<ServerMsg>()
        if (msg is T) return msg
    }
}

class RankedMatchTest :
    FunSpec({
        test("a Fighter with no health cannot queue") {
            TestServer.run {
                val client = jsonClient()
                val me = client.newPlayer()
                val ws = client.webSocketSession("/match") { bearerAuth(me.accessToken) }
                ws.sendSerialized<ClientMsg>(ClientMsg.Queue("atlas_vane"))
                withTimeout(5_000) { ws.next<ServerMsg.Error>() }.code shouldBe "no_health"
                ws.close()
            }
        }

        test("two players are paired, the server is authoritative, and a dropped player forfeits after 30 s") {
            TestServer.run {
                val client = jsonClient()
                val a = client.newPlayer("a")
                val b = client.newPlayer("b")
                client.train(a)
                client.train(b)
                val wsA = client.webSocketSession("/match") { bearerAuth(a.accessToken) }
                val wsB = client.webSocketSession("/match") { bearerAuth(b.accessToken) }
                wsA.sendSerialized<ClientMsg>(ClientMsg.Queue("atlas_vane"))
                withTimeout(5_000) { wsA.next<ServerMsg.Queued>() }
                wsB.sendSerialized<ClientMsg>(ClientMsg.Queue("atlas_vane"))
                withTimeout(5_000) { wsA.next<ServerMsg.Matched>() }
                withTimeout(5_000) { wsB.next<ServerMsg.Matched>() }

                // Each accepted input reaches both players in a later snapshot; record the latency.
                val latencies = mutableListOf<Long>()
                val first = withTimeout(5_000) { wsA.next<ServerMsg.Snapshot>() }.state
                repeat(20) { i ->
                    val sent = System.nanoTime()
                    wsA.sendSerialized<ClientMsg>(ClientMsg.Input(i.toLong(), InputAction.MOVE_LEFT))
                    val seen = withTimeout(2_000) { wsB.next<ServerMsg.Snapshot>() }
                    latencies += (System.nanoTime() - sent) / 1_000_000
                    seen.state.opponent.health shouldBe first.you.health
                }
                latencies.sorted()[latencies.size * 95 / 100].toInt() shouldBeLessThan 200

                // Flooding a tick is rejected, and the rejection names the input.
                repeat(6) { wsA.sendSerialized<ClientMsg>(ClientMsg.Input(100L + it, InputAction.PUNCH)) }
                val rejected = withTimeout(5_000) { wsA.next<ServerMsg.InputRejected>() }
                (rejected.seq >= 100) shouldBe true

                // B drops; A is told, and after the 30 s window A wins by forfeit.
                wsB.close()
                withTimeout(5_000) { wsA.next<ServerMsg.OpponentDisconnected>() }.secondsToReconnect shouldBe 30
                val ended = withTimeout(40_000) { wsA.next<ServerMsg.MatchEnded>() }
                ended.outcome shouldBe MatchOutcomeDto.WON
                ended.byForfeit shouldBe true
                (ended.newRating > TestServer.game.rating.initialRating) shouldBe true
                val board = client.get("/leaderboard") { bearerAuth(a.accessToken) }.body<List<LeaderboardRowDto>>()
                board.first().rating shouldBe ended.newRating
                board.map { it.rating } shouldContain ended.newRating
                wsA.close()
            }
        }

        test("input that is not JSON for a client message closes the socket with an error") {
            TestServer.run {
                val client = jsonClient()
                val me = client.newPlayer()
                val ws = client.webSocketSession("/match") { bearerAuth(me.accessToken) }
                ws.send(
                    io.ktor.websocket.Frame
                        .Text("""{"type":"input","seq":1,"action":"punch","energy":999}"""),
                )
                withTimeout(5_000) { ws.next<ServerMsg.Error>() }.shouldBeInstanceOf<ServerMsg.Error>().code shouldBe
                    "bad_message"
            }
        }
    })
