package com.kingmoth.data

import com.kingmoth.data.remote.ApiClient
import com.kingmoth.data.remote.GameApi
import com.kingmoth.protocol.ClientMsg
import com.kingmoth.protocol.InputAction
import com.kingmoth.protocol.ServerMsg
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.WebSocketException
import io.ktor.client.plugins.websocket.receiveDeserialized
import io.ktor.client.plugins.websocket.sendSerialized
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import java.io.IOException

/** What one ranked session reports. */
sealed interface RankedEvent {
    /** A message from the server. */
    data class Message(
        val msg: ServerMsg,
    ) : RankedEvent

    /** The server closed the connection. */
    data object Closed : RankedEvent

    /** The tokens are no longer valid. The player must sign in again. */
    data object SignedOut : RankedEvent

    /** The server could not be reached, or the connection failed. */
    data class Failed(
        val cause: String,
    ) : RankedEvent
}

/** How a player enters an online Match. */
sealed interface MatchEntry {
    /** The ranked queue: the server pairs strangers by rating. */
    data object Ranked : MatchEntry

    /** Open a friend room; the server answers with a code to share. */
    data object CreateRoom : MatchEntry

    /** Join a friend's room with its [code]. */
    data class JoinRoom(
        val code: String,
    ) : MatchEntry
}

/** The Match socket: queue or friend rooms, play, and receive the authoritative state. */
class RankedMatchRepository(
    private val client: ApiClient,
    private val game: GameApi,
) {
    /**
     * Opens the Match socket, enters through [entry] as [fighterId] and sends every input from [inputs] in order.
     * The flow ends when the server closes the socket or the connection fails; cancelling its collection leaves the
     * queue, the room or the Match by closing the socket.
     */
    fun session(
        entry: MatchEntry,
        fighterId: String,
        inputs: Flow<InputAction>,
    ): Flow<RankedEvent> =
        channelFlow {
            val token = client.accessToken()
            if (token == null) {
                send(RankedEvent.SignedOut)
                return@channelFlow
            }
            try {
                client.http.webSocket(
                    urlString = game.matchSocketUrl(),
                    request = {
                        bearerAuth(token)
                        // A Match lasts minutes; the client's short request timeout is for REST calls only.
                        timeout { requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS }
                    },
                ) {
                    val join: ClientMsg =
                        when (entry) {
                            MatchEntry.Ranked -> ClientMsg.Queue(fighterId)
                            MatchEntry.CreateRoom -> ClientMsg.CreateRoom(fighterId)
                            is MatchEntry.JoinRoom -> ClientMsg.JoinRoom(entry.code, fighterId)
                        }
                    sendSerialized(join)
                    val sender =
                        launch {
                            var seq = 0L
                            inputs.collect { sendSerialized<ClientMsg>(ClientMsg.Input(seq++, it)) }
                        }
                    try {
                        while (true) send(RankedEvent.Message(receiveDeserialized<ServerMsg>()))
                    } catch (e: ClosedReceiveChannelException) {
                        send(RankedEvent.Closed)
                    } finally {
                        sender.cancel()
                    }
                }
            } catch (e: IOException) {
                send(RankedEvent.Failed(e.message ?: e.javaClass.simpleName))
            } catch (e: WebSocketException) {
                send(RankedEvent.Failed(e.message ?: e.javaClass.simpleName))
            }
        }
}
