package com.kingmoth.server

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.GameConfig
import com.kingmoth.server.accounts.AccountService
import com.kingmoth.server.accounts.TokenService
import com.kingmoth.server.ledger.ActivityLedger
import com.kingmoth.server.ledger.RepLedger
import com.kingmoth.server.ledger.StatsService
import com.kingmoth.server.nutrition.NutritionProxy
import com.kingmoth.server.ranked.RankedService
import com.kingmoth.server.ranked.RatingStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.CoroutineScope
import java.time.Clock

/** The shared infrastructure every service is built on. */
class Infrastructure(
    val db: Database,
    val http: HttpClient,
    val scope: CoroutineScope,
    val clock: Clock,
)

/** Sign-in and tokens. */
class AuthServices(
    val tokens: TokenService,
    val accounts: AccountService,
)

/** The Workout_Ledger and the stats derived from it. */
class LedgerServices(
    val reps: RepLedger,
    val activity: ActivityLedger,
    val stats: StatsService,
)

/** Ranked play. */
class PlayServices(
    val ratings: RatingStore,
    val ranked: RankedService,
)

/** The Nutrition_Proxy and its upload limit. */
class NutritionServices(
    val proxy: NutritionProxy,
    val photoMaxBytes: Int,
)

/** Everything the routes need, built once at startup. */
class Services(
    val auth: AuthServices,
    val ledger: LedgerServices,
    val play: PlayServices,
    val nutrition: NutritionServices,
)

/** Loads the bundled game config or stops startup with every error listed. */
fun loadGameConfig(): GameConfig =
    when (val result = BundledConfig.load()) {
        is ConfigLoadResult.Loaded -> result.config
        is ConfigLoadResult.Failed -> throw StartupConfigException(result.errors.joinToString("\n") { it.describe() })
    }

/** An HTTP client for the nutrition APIs, with the timeout from config. */
fun nutritionHttpClient(game: GameConfig): HttpClient =
    HttpClient(CIO) {
        install(HttpTimeout) { requestTimeoutMillis = game.nutrition.photoTimeoutMs }
    }

/** Wires every service. Used by `main` and by the integration tests, so both run the same code. */
fun buildServices(
    config: ServerConfig,
    game: GameConfig,
    infra: Infrastructure,
): Services {
    val tokens = TokenService(infra.db, config.jwtSecret, config.jwtIssuer, infra.clock)
    val stats = StatsService(infra.db, game, infra.clock)
    val ratings = RatingStore(infra.db, game.rating, infra.clock)
    return Services(
        auth = AuthServices(tokens, AccountService(infra.db, tokens, game.rating, infra.clock)),
        ledger =
            LedgerServices(
                RepLedger(infra.db, game, infra.clock),
                ActivityLedger(infra.db, game, infra.clock),
                stats,
            ),
        play = PlayServices(ratings, RankedService(game, stats, ratings, infra.scope, infra.clock)),
        nutrition =
            NutritionServices(
                NutritionProxy(infra.http, config.usdaApiKey, config.geminiApiKey, config.geminiModel),
                game.nutrition.photoMaxBytes,
            ),
    )
}
