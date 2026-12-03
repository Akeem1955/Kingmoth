package com.kingmoth.server

import com.kingmoth.protocol.ClientMsg
import com.kingmoth.protocol.ServerMsg
import com.kingmoth.server.ranked.PlayerChannel
import io.ktor.server.routing.Route
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.receiveDeserialized
import io.ktor.server.websocket.sendSerialized
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerializationException
import org.slf4j.LoggerFactory
import java.util.UUID

private val log = LoggerFactory.getLogger("com.kingmoth.server.MatchSocket")

/** The ranked Match WebSocket. Clients send only queue requests and inputs; the server sends state. */
fun Route.matchSocket(services: Services) {
    webSocket("/match") {
        val accountId = call.accountId()
        val channel =
            PlayerChannel { msg ->
                // A closed socket cancels its session; the Match host must see that as a disconnect, not as its own
                // cancellation, or the tick loop would stop for both players.
                try {
                    sendSerialized<ServerMsg>(msg)
                } catch (e: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    throw ClosedSendChannelException("socket closed").apply { initCause(e) }
                }
            }
        try {
            while (true) handle(services, accountId, channel, receiveDeserialized<ClientMsg>())
        } catch (e: ClosedReceiveChannelException) {
            log.info("Match socket closed for {}", accountId, e)
        } catch (e: SerializationException) {
            log.info("Invalid client message from {}", accountId, e)
            channel.send(ServerMsg.Error("bad_message", "That message is not allowed."))
            close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "invalid message"))
        } finally {
            services.play.ranked.cancel(accountId)
            services.play.ranked
                .matchFor(accountId)
                ?.let { host -> host.sideOf(accountId)?.let { host.detach(it) } }
        }
    }
}

private suspend fun DefaultWebSocketServerSession.handle(
    services: Services,
    accountId: UUID,
    channel: PlayerChannel,
    msg: ClientMsg,
) {
    when (msg) {
        is ClientMsg.Queue -> services.play.ranked.enqueue(accountId, msg.fighterId, channel)
        is ClientMsg.CreateRoom -> services.play.ranked.createRoom(accountId, msg.fighterId, channel)
        is ClientMsg.JoinRoom -> services.play.ranked.joinRoom(accountId, msg.code, msg.fighterId, channel)
        ClientMsg.Cancel -> services.play.ranked.cancel(accountId)
        is ClientMsg.Input -> {
            val host = services.play.ranked.matchFor(accountId)
            val side = host?.sideOf(accountId)
            if (host == null ||
                side == null
            ) {
                channel.send(ServerMsg.InputRejected(msg.seq, "not in a Match"))
            } else {
                host.input(side, msg.seq, msg.action)
            }
        }
        is ClientMsg.Resume -> {
            val host =
                services.play.ranked
                    .matchFor(accountId)
                    ?.takeIf { it.matchId == msg.matchId }
            val side = host?.sideOf(accountId)
            val resumed = host != null && side != null && host.attach(side, channel)
            if (!resumed) channel.send(ServerMsg.Error("cannot_resume", "That Match has ended."))
        }
    }
}
