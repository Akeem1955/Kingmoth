package com.kingmoth.server

import com.kingmoth.core.account.UsernameProblem
import com.kingmoth.protocol.DeletionDto
import com.kingmoth.protocol.ErrorDto
import com.kingmoth.protocol.FoodCandidatesDto
import com.kingmoth.protocol.FoodLogEntryDto
import com.kingmoth.protocol.HydrationEntryDto
import com.kingmoth.protocol.LoginRequest
import com.kingmoth.protocol.RefreshRequest
import com.kingmoth.protocol.RegisterRequest
import com.kingmoth.protocol.RepBatchDto
import com.kingmoth.protocol.RunRecordDto
import com.kingmoth.server.accounts.RegistrationError
import com.kingmoth.server.accounts.RegistrationResult
import com.kingmoth.server.ledger.RecordKind
import com.kingmoth.server.ledger.StatsScope
import com.kingmoth.server.nutrition.NutritionError
import com.kingmoth.server.nutrition.NutritionResult
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray

private const val DEFAULT_LEADERBOARD = 50
private const val MAX_LEADERBOARD = 200
private val unauthorized = ErrorDto("unauthorized", "Please sign in again.")

/** Registration, sign-in and token refresh. */
fun Route.authRoutes(services: Services) {
    route("/auth") {
        post("/register") {
            val req = call.receive<RegisterRequest>()
            when (val result = services.auth.accounts.register(req.username, req.password, req.timeZone)) {
                is RegistrationResult.Created -> call.respond(HttpStatusCode.Created, result.tokens)
                is RegistrationResult.Rejected ->
                    call.respond(
                        HttpStatusCode.BadRequest,
                        registrationError(result.error),
                    )
            }
        }
        post("/login") {
            val req = call.receive<LoginRequest>()
            val tokens = services.auth.accounts.login(req.username, req.password)
            if (tokens == null) {
                call.respond(
                    HttpStatusCode.Unauthorized,
                    ErrorDto("bad_credentials", "The username or password is wrong."),
                )
            } else {
                call.respond(tokens)
            }
        }
        post("/refresh") {
            val tokens = services.auth.tokens.refresh(call.receive<RefreshRequest>().refreshToken)
            if (tokens == null) call.respond(HttpStatusCode.Unauthorized, unauthorized) else call.respond(tokens)
        }
    }
}

/** The Workout_Ledger and account deletion. */
fun Route.ledgerRoutes(services: Services) {
    post("/reps") { call.respond(services.ledger.reps.submit(call.accountId(), call.receive<RepBatchDto>())) }
    post("/runs") { call.respond(services.ledger.activity.submitRun(call.accountId(), call.receive<RunRecordDto>())) }
    post("/hydration") {
        call.respond(
            services.ledger.activity.submitHydration(call.accountId(), call.receive<List<HydrationEntryDto>>()),
        )
    }
    post(
        "/food",
    ) { call.respond(services.ledger.activity.submitFood(call.accountId(), call.receive<List<FoodLogEntryDto>>())) }
    delete(
        "/runs/{id}",
    ) { call.deleted(services.ledger.activity.delete(RecordKind.RUN, call.accountId(), call.pathId())) }
    delete("/hydration/{id}") {
        call.deleted(services.ledger.activity.delete(RecordKind.HYDRATION, call.accountId(), call.pathId()))
    }
    delete(
        "/food/{id}",
    ) { call.deleted(services.ledger.activity.delete(RecordKind.FOOD, call.accountId(), call.pathId())) }
    delete("/account") {
        call.respond(
            DeletionDto(
                services.auth.accounts
                    .requestDeletion(call.accountId())
                    .toEpochMilli(),
            ),
        )
    }
}

/** Server-derived stats and the Leaderboard. */
fun Route.statsRoutes(services: Services) {
    get("/stats") {
        val scope = StatsScope.entries.firstOrNull { it.wire == call.request.queryParameters["scope"] }
        val derived = scope?.let { services.ledger.stats.derive(call.accountId(), it) }
        when {
            scope == null ->
                call.respond(
                    HttpStatusCode.BadRequest,
                    ErrorDto("bad_scope", "scope must be lifetime or campaign-day"),
                )
            derived == null ->
                call.respond(
                    HttpStatusCode.InternalServerError,
                    ErrorDto("stats_unavailable", "Stats could not be calculated."),
                )
            else -> call.respond(services.ledger.stats.toDto(scope, derived))
        }
    }
    get("/leaderboard") {
        val limit =
            call.request.queryParameters["limit"]
                ?.toIntOrNull()
                ?.coerceIn(1, MAX_LEADERBOARD) ?: DEFAULT_LEADERBOARD
        call.respond(services.play.ratings.leaderboard(limit))
    }
}

/** The Nutrition_Proxy. */
fun Route.nutritionRoutes(services: Services) {
    get("/nutrition/search") {
        val query =
            call.request.queryParameters["q"]
                ?.trim()
                .orEmpty()
        if (query.isEmpty()) {
            call.respond(HttpStatusCode.BadRequest, ErrorDto("bad_query", "Enter a food name to search."))
        } else {
            call.respondNutrition(services.nutrition.proxy.search(query))
        }
    }
    post("/nutrition/photo") {
        // The photo stays in this request's memory only: it is never written to storage or logs.
        val photo = call.receiveChannel().readRemaining(services.nutrition.photoMaxBytes.toLong() + 1).readByteArray()
        if (photo.isEmpty() || photo.size > services.nutrition.photoMaxBytes) {
            call.respond(
                HttpStatusCode.BadRequest,
                ErrorDto("bad_photo", "The photo must be a JPEG of at most ${services.nutrition.photoMaxBytes} bytes."),
            )
        } else {
            call.respondNutrition(services.nutrition.proxy.photo(photo))
        }
    }
}

private suspend fun ApplicationCall.respondNutrition(result: NutritionResult) {
    when (result) {
        is NutritionResult.Found -> respond(FoodCandidatesDto(result.foods))
        is NutritionResult.Failed ->
            when (val error = result.error) {
                NutritionError.NotConfigured ->
                    respond(
                        HttpStatusCode.ServiceUnavailable,
                        ErrorDto("not_configured", "Food lookup is not available right now."),
                    )
                is NutritionError.Upstream ->
                    respond(
                        HttpStatusCode.BadGateway,
                        ErrorDto("upstream_${error.status}", "The food database did not answer."),
                    )
                NutritionError.BadResponse ->
                    respond(
                        HttpStatusCode.BadGateway,
                        ErrorDto("bad_upstream", "The food database sent an unreadable answer."),
                    )
            }
    }
}

private suspend fun ApplicationCall.deleted(found: Boolean) {
    if (found) {
        respond(
            HttpStatusCode.NoContent,
        )
    } else {
        respond(HttpStatusCode.NotFound, ErrorDto("not_found", "No such record."))
    }
}

private fun ApplicationCall.pathId(): String = checkNotNull(parameters["id"]) { "route requires an id" }

private fun registrationError(error: RegistrationError): ErrorDto =
    when (error) {
        is RegistrationError.Username ->
            when (val p = error.problem) {
                is UsernameProblem.TooShort ->
                    ErrorDto(
                        "username_too_short",
                        "The username must be at least ${p.min} characters.",
                    )
                is UsernameProblem.TooLong ->
                    ErrorDto(
                        "username_too_long",
                        "The username must be at most ${p.max} characters.",
                    )
                UsernameProblem.InvalidCharacters ->
                    ErrorDto(
                        "username_characters",
                        "Use only letters, digits and underscores.",
                    )
                UsernameProblem.Taken -> ErrorDto("username_taken", "That name is taken.")
            }
        is RegistrationError.WeakPassword ->
            ErrorDto(
                "weak_password",
                "The password must be at least ${error.minLength} characters.",
            )
        RegistrationError.InvalidTimeZone -> ErrorDto("bad_time_zone", "The time zone is not recognized.")
    }
