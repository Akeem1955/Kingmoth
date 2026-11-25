package com.kingmoth.data.remote

import com.kingmoth.protocol.BatchResultDto
import com.kingmoth.protocol.ErrorDto
import com.kingmoth.protocol.FoodCandidatesDto
import com.kingmoth.protocol.FoodLogEntryDto
import com.kingmoth.protocol.HydrationEntryDto
import com.kingmoth.protocol.KingMothJson
import com.kingmoth.protocol.LeaderboardRowDto
import com.kingmoth.protocol.LoginRequest
import com.kingmoth.protocol.RefreshRequest
import com.kingmoth.protocol.RegisterRequest
import com.kingmoth.protocol.RepBatchDto
import com.kingmoth.protocol.RunRecordDto
import com.kingmoth.protocol.RunResultDto
import com.kingmoth.protocol.StatsDto
import com.kingmoth.protocol.TokensDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.serializer
import java.io.IOException

/** An API call result. Expected failures are values, never exceptions. */
sealed interface ApiResult<out T> {
    /** The call succeeded. */
    data class Ok<T>(
        val value: T,
    ) : ApiResult<T>

    /** The server answered with an error the user can see. */
    data class Refused(
        val status: Int,
        val error: ErrorDto,
    ) : ApiResult<Nothing>

    /** The tokens are no longer valid. The player must sign in again. */
    data object SignedOut : ApiResult<Nothing>

    /** The server could not be reached or did not answer in time. */
    data class Offline(
        val cause: String,
    ) : ApiResult<Nothing>
}

/** Sends requests to the KingMoth server and keeps the access token fresh. */
class ApiClient(
    val http: HttpClient,
    val baseUrl: String,
    private val tokens: TokenStore,
) {
    /** A valid access token, refreshing it when needed, or null when signed out. */
    suspend fun accessToken(): String? {
        val current = tokens.current() ?: return null
        val fresh = current.accessExpiresAtMs - System.currentTimeMillis() > REFRESH_MARGIN_MS
        return if (fresh) current.accessToken else refresh(current.refreshToken)?.accessToken
    }

    /** Runs a call with the access token, or reports [ApiResult.SignedOut] when there is none. */
    suspend inline fun <reified T> authed(crossinline call: suspend (String) -> HttpResponse): ApiResult<T> {
        val token = accessToken() ?: return ApiResult.SignedOut
        return send { call(token) }
    }

    /** Runs a call and turns the response into an [ApiResult]. */
    suspend inline fun <reified T> send(crossinline call: suspend () -> HttpResponse): ApiResult<T> =
        try {
            val response = call()
            when {
                response.status.isSuccess() -> ApiResult.Ok(response.body<T>())
                response.status == HttpStatusCode.Unauthorized -> ApiResult.SignedOut
                else -> ApiResult.Refused(response.status.value, response.body<ErrorDto>())
            }
        } catch (e: IOException) {
            ApiResult.Offline(e.message ?: e.javaClass.simpleName)
        } catch (e: HttpRequestTimeoutException) {
            ApiResult.Offline(e.message ?: "timeout")
        }

    /** Saves tokens after a successful sign-in. */
    suspend fun remember(result: ApiResult<TokensDto>): ApiResult<TokensDto> =
        result.also { if (it is ApiResult.Ok) tokens.save(it.value) }

    private suspend fun refresh(refreshToken: String): TokensDto? =
        when (
            val result =
                send<TokensDto> {
                    http.post(
                        "$baseUrl/auth/refresh",
                    ) { json(RefreshRequest(refreshToken)) }
                }
        ) {
            is ApiResult.Ok -> result.value.also { tokens.save(it) }
            is ApiResult.Refused, ApiResult.SignedOut -> null.also { tokens.clear() }
            is ApiResult.Offline -> null
        }

    private companion object {
        const val REFRESH_MARGIN_MS = 60_000L
    }
}

/** Adds a bearer token. */
fun HttpRequestBuilder.auth(token: String): HttpRequestBuilder = apply { bearerAuth(token) }

/** Sends [body] as JSON with the shared protocol settings. */
inline fun <reified T> HttpRequestBuilder.json(body: T) {
    contentType(ContentType.Application.Json)
    setBody(KingMothJson.encodeToString(serializer<T>(), body))
}

/** Registration and sign-in. */
class AccountApi(
    private val client: ApiClient,
) {
    /** Registers a new account and saves its tokens. */
    suspend fun register(request: RegisterRequest): ApiResult<TokensDto> =
        client.remember(client.send { client.http.post("${client.baseUrl}/auth/register") { json(request) } })

    /** Signs in and saves the tokens. */
    suspend fun login(request: LoginRequest): ApiResult<TokensDto> =
        client.remember(client.send { client.http.post("${client.baseUrl}/auth/login") { json(request) } })
}

/** The Workout_Ledger endpoints. */
class LedgerApi(
    private val client: ApiClient,
) {
    /** Submits Rep records. */
    suspend fun submitReps(batch: RepBatchDto): ApiResult<BatchResultDto> =
        client.authed { token -> client.http.post("${client.baseUrl}/reps") { auth(token).json(batch) } }

    /** Submits one run. */
    suspend fun submitRun(run: RunRecordDto): ApiResult<RunResultDto> =
        client.authed { token -> client.http.post("${client.baseUrl}/runs") { auth(token).json(run) } }

    /** Submits Hydration_Entries. */
    suspend fun submitHydration(entries: List<HydrationEntryDto>): ApiResult<BatchResultDto> =
        client.authed { token -> client.http.post("${client.baseUrl}/hydration") { auth(token).json(entries) } }

    /** Submits Food_Log entries. */
    suspend fun submitFood(entries: List<FoodLogEntryDto>): ApiResult<BatchResultDto> =
        client.authed { token -> client.http.post("${client.baseUrl}/food") { auth(token).json(entries) } }
}

/** Server-derived stats, the Leaderboard and the Match socket. */
class GameApi(
    private val client: ApiClient,
) {
    /** The server-derived pool for a scope ("lifetime" or "campaign-day"). */
    suspend fun stats(scope: String): ApiResult<StatsDto> =
        client.authed { token -> client.http.get("${client.baseUrl}/stats") { auth(token).parameter("scope", scope) } }

    /** The Leaderboard. */
    suspend fun leaderboard(): ApiResult<List<LeaderboardRowDto>> =
        client.authed { token -> client.http.get("${client.baseUrl}/leaderboard") { auth(token) } }

    /** The WebSocket URL for ranked Matches. */
    fun matchSocketUrl(): String = client.baseUrl.replaceFirst("http", "ws") + "/match"
}

/** The Nutrition_Proxy endpoints. */
class NutritionApi(
    private val client: ApiClient,
) {
    /** Searches foods by name. The Nutrition_Proxy asks Gemini for the nutrient values. */
    suspend fun search(query: String): ApiResult<FoodCandidatesDto> =
        client.authed { token ->
            client.http.get("${client.baseUrl}/nutrition/search") { auth(token).parameter("q", query) }
        }

    /** Sends one Food_Photo the player chose to submit. */
    suspend fun photo(jpeg: ByteArray): ApiResult<FoodCandidatesDto> =
        client.authed { token ->
            client.http.post("${client.baseUrl}/nutrition/photo") {
                auth(token)
                contentType(ContentType.Image.JPEG)
                setBody(jpeg)
            }
        }
}
