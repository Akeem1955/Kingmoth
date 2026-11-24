package com.kingmoth.data

import com.kingmoth.data.remote.AccountApi
import com.kingmoth.data.remote.ApiResult
import com.kingmoth.data.remote.GameApi
import com.kingmoth.data.remote.NutritionApi
import com.kingmoth.data.remote.TokenStore
import com.kingmoth.protocol.FoodCandidatesDto
import com.kingmoth.protocol.LeaderboardRowDto
import com.kingmoth.protocol.LoginRequest
import com.kingmoth.protocol.RegisterRequest
import com.kingmoth.protocol.StatsDto
import com.kingmoth.protocol.TokensDto
import kotlinx.coroutines.flow.Flow

/** Sign-in state and account calls. */
class AuthRepository(
    private val api: AccountApi,
    private val tokens: TokenStore,
) {
    /** Whether a player is signed in on this device. */
    val signedIn: Flow<Boolean> = tokens.signedIn

    /** Registers and signs in. */
    suspend fun register(
        username: String,
        password: String,
        timeZone: String,
    ): ApiResult<TokensDto> = api.register(RegisterRequest(username, password, timeZone))

    /** Signs in. */
    suspend fun login(
        username: String,
        password: String,
    ): ApiResult<TokensDto> = api.login(LoginRequest(username, password))

    /** Signs out on this device. */
    suspend fun signOut() = tokens.clear()
}

/** Server-derived stats and the Leaderboard. The app never computes the pools it fights with. */
class StatsRepository(
    private val api: GameApi,
) {
    /** The lifetime pool (Mode 2). */
    suspend fun lifetime(): ApiResult<StatsDto> = api.stats("lifetime")

    /** Today's Campaign pool (Mode 4). */
    suspend fun campaignDay(): ApiResult<StatsDto> = api.stats("campaign-day")

    /** The Leaderboard. */
    suspend fun leaderboard(): ApiResult<List<LeaderboardRowDto>> = api.leaderboard()
}

/** Food lookups: barcode products come from Open Food Facts, text search and photos from the Nutrition_Proxy. */
class NutritionRepository(
    private val api: NutritionApi,
    private val openFoodFacts: OpenFoodFactsClient,
) {
    /** Looks up a scanned barcode. */
    suspend fun barcode(code: String): ApiResult<FoodCandidatesDto> = openFoodFacts.product(code)

    /** Searches foods by name. */
    suspend fun search(query: String): ApiResult<FoodCandidatesDto> = api.search(query)

    /** Identifies the foods in a Food_Photo the player chose to submit. */
    suspend fun photo(jpeg: ByteArray): ApiResult<FoodCandidatesDto> = api.photo(jpeg)
}
