package com.kingmoth.server

import com.kingmoth.protocol.ErrorDto
import com.kingmoth.protocol.KingMothJson
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import kotlinx.serialization.SerializationException
import java.util.UUID

private val badBody = ErrorDto("bad_request", "The request body is invalid.")

/** Installs plugins and routes. */
fun Application.kingmoth(services: Services) {
    install(ContentNegotiation) { json(KingMothJson) }
    install(WebSockets) { contentConverter = KotlinxWebsocketSerializationConverter(KingMothJson) }
    install(StatusPages) {
        exception<BadRequestException> { call, _ -> call.respond(HttpStatusCode.BadRequest, badBody) }
        exception<SerializationException> { call, _ -> call.respond(HttpStatusCode.BadRequest, badBody) }
    }
    install(Authentication) {
        jwt("player") {
            verifier(services.auth.tokens.verifier)
            validate { credential ->
                val principal = services.auth.tokens.principalOf(credential.payload)
                if (principal != null &&
                    services.auth.tokens.isCurrent(principal)
                ) {
                    JWTPrincipal(credential.payload)
                } else {
                    null
                }
            }
            challenge {
                _,
                _,
                ->
                call.respond(HttpStatusCode.Unauthorized, ErrorDto("unauthorized", "Please sign in again."))
            }
        }
    }
    routing {
        get("/health") { call.respond(mapOf("status" to "ok")) }
        authRoutes(services)
        authenticate("player") {
            ledgerRoutes(services)
            statsRoutes(services)
            nutritionRoutes(services)
            matchSocket(services)
        }
    }
}

/** The signed-in account. Only valid inside `authenticate`. */
fun ApplicationCall.accountId(): UUID {
    val jwt = checkNotNull(principal<JWTPrincipal>()) { "route is inside authenticate" }
    return UUID.fromString(jwt.payload.subject)
}
