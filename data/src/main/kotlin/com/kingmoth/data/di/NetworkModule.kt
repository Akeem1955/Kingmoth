package com.kingmoth.data.di

import androidx.work.WorkManager
import com.kingmoth.core.config.GameConfig
import com.kingmoth.data.ActivityRepository
import com.kingmoth.data.AuthRepository
import com.kingmoth.data.LocalRepsRepository
import com.kingmoth.data.NutritionRepository
import com.kingmoth.data.OpenFoodFactsClient
import com.kingmoth.data.RankedMatchRepository
import com.kingmoth.data.StatsRepository
import com.kingmoth.data.ZoneSource
import com.kingmoth.data.local.RecordDao
import com.kingmoth.data.remote.AccountApi
import com.kingmoth.data.remote.ApiClient
import com.kingmoth.data.remote.GameApi
import com.kingmoth.data.remote.LedgerApi
import com.kingmoth.data.remote.NutritionApi
import com.kingmoth.data.remote.TokenStore
import com.kingmoth.protocol.KingMothJson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.serialization.kotlinx.json.json
import javax.inject.Named
import javax.inject.Singleton

/** The HTTP client and the KingMoth API. */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun httpClient(config: GameConfig): HttpClient =
        HttpClient(OkHttp) {
            install(ContentNegotiation) { json(KingMothJson) }
            install(WebSockets) { contentConverter = KotlinxWebsocketSerializationConverter(KingMothJson) }
            install(HttpTimeout) {
                requestTimeoutMillis = config.nutrition.photoTimeoutMs
                connectTimeoutMillis = config.nutrition.requestTimeoutMs
            }
        }

    @Provides
    @Singleton
    fun apiClient(
        http: HttpClient,
        @Named("apiBaseUrl") baseUrl: String,
        tokens: TokenStore,
    ): ApiClient = ApiClient(http, baseUrl, tokens)

    @Provides
    fun ledgerApi(client: ApiClient): LedgerApi = LedgerApi(client)

    @Provides
    fun gameApi(client: ApiClient): GameApi = GameApi(client)
}

/** Repositories: the only layer that touches network or storage. */
@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {
    private const val USER_AGENT = "KingMoth/1.0 (Android)"

    @Provides
    @Singleton
    fun activityRepository(
        dao: RecordDao,
        workManager: WorkManager,
        zone: ZoneSource,
    ): ActivityRepository = ActivityRepository(dao, workManager, zone)

    @Provides
    @Singleton
    fun localRepsRepository(dao: RecordDao): LocalRepsRepository = LocalRepsRepository(dao)

    @Provides
    @Singleton
    fun authRepository(
        client: ApiClient,
        tokens: TokenStore,
    ): AuthRepository = AuthRepository(AccountApi(client), tokens)

    @Provides
    @Singleton
    fun statsRepository(api: GameApi): StatsRepository = StatsRepository(api)

    @Provides
    @Singleton
    fun rankedMatchRepository(
        client: ApiClient,
        api: GameApi,
    ): RankedMatchRepository = RankedMatchRepository(client, api)

    @Provides
    @Singleton
    fun nutritionRepository(
        client: ApiClient,
        http: HttpClient,
    ): NutritionRepository = NutritionRepository(NutritionApi(client), OpenFoodFactsClient(http, USER_AGENT))
}
