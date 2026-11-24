package com.kingmoth.server

import com.kingmoth.core.config.GameConfig
import com.kingmoth.protocol.KingMothJson
import com.kingmoth.protocol.RegisterRequest
import com.kingmoth.protocol.TokensDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.security.SecureRandom
import java.time.Clock
import java.util.Base64
import java.util.UUID

/**
 * Runs the real Ktor application against a real PostgreSQL server. When `KINGMOTH_TEST_DATABASE_URL` points at the
 * hosted test instance it is used; otherwise a real PostgreSQL binary is started on this machine for the run.
 */
object TestServer {
    private val postgres: EmbeddedPostgres? by lazy {
        if (System.getenv("KINGMOTH_TEST_DATABASE_URL").isNullOrBlank()) EmbeddedPostgres.builder().start() else null
    }

    val game: GameConfig by lazy { loadGameConfig() }

    /** A fresh database per test class, so classes never see each other's rows. */
    fun freshConfig(): ServerConfig {
        val hosted = System.getenv("KINGMOTH_TEST_DATABASE_URL")
        val schema = "t_" + UUID.randomUUID().toString().replace("-", "")
        val (url, user, password) =
            if (!hosted.isNullOrBlank()) {
                Triple(
                    hosted,
                    checkNotNull(System.getenv("KINGMOTH_TEST_DATABASE_USER")),
                    checkNotNull(System.getenv("KINGMOTH_TEST_DATABASE_PASSWORD")),
                )
            } else {
                val pg = checkNotNull(postgres)
                Triple(pg.getJdbcUrl("postgres", "postgres"), "postgres", "postgres")
            }
        java.sql.DriverManager
            .getConnection(
                url,
                user,
                password,
            ).use { it.createStatement().execute("CREATE SCHEMA $schema") }
        val separator = if (url.contains("?")) "&" else "?"
        return ServerConfig(
            port = 0,
            jdbcUrl = "$url${separator}currentSchema=$schema",
            dbUser = user,
            dbPassword = password,
            jwtSecret = randomSecret(),
            jwtIssuer = "kingmoth-test",
            usdaApiKey = System.getenv("KINGMOTH_USDA_API_KEY")?.takeIf { it.isNotBlank() },
            geminiApiKey = System.getenv("KINGMOTH_GEMINI_API_KEY")?.takeIf { it.isNotBlank() },
            geminiModel = System.getenv("KINGMOTH_GEMINI_MODEL")?.takeIf { it.isNotBlank() },
        )
    }

    /** Runs [block] against the real application with a fresh schema. */
    fun run(
        clock: Clock = Clock.systemUTC(),
        block: suspend ApplicationTestBuilder.(Services) -> Unit,
    ) = testApplication {
        val config = freshConfig()
        val (db, pool) = Database.connect(config, Dispatchers.IO)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val services = buildServices(config, game, Infrastructure(db, nutritionHttpClient(game), scope, clock))
        application { kingmoth(services) }
        try {
            block(services)
        } finally {
            pool.close()
        }
    }

    /** A per-run signing key: random, never stored, never committed. */
    private fun randomSecret(): String =
        Base64.getEncoder().encodeToString(ByteArray(SECRET_BYTES).also(SecureRandom()::nextBytes))

    private const val SECRET_BYTES = 48
}

/** A JSON client for the test application. */
fun ApplicationTestBuilder.jsonClient(): HttpClient =
    createClient {
        install(ContentNegotiation) { json(KingMothJson) }
        install(WebSockets) { contentConverter = KotlinxWebsocketSerializationConverter(KingMothJson) }
    }

/** Registers a new player with a unique name and returns their tokens. */
suspend fun HttpClient.newPlayer(prefix: String = "p"): TokensDto =
    post("/auth/register") {
        contentType(ContentType.Application.Json)
        setBody(
            RegisterRequest(
                "${prefix}_${UUID.randomUUID().toString().take(8)}",
                "correct horse battery",
                "Africa/Lagos",
            ),
        )
    }.body()
