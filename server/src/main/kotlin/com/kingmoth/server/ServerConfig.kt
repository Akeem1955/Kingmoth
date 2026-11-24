package com.kingmoth.server

/** Values the server reads at startup. Secrets come from [SecretSource]; everything else from the environment. */
data class ServerConfig(
    val port: Int,
    val jdbcUrl: String,
    val dbUser: String,
    val dbPassword: String,
    val jwtSecret: String,
    val jwtIssuer: String,
    val usdaApiKey: String?,
    val geminiApiKey: String?,
    val geminiModel: String?,
)

/** Reads a secret by name. The production source is Google Secret Manager. */
fun interface SecretSource {
    /** The secret value, or null when it does not exist. */
    fun read(name: String): String?
}

/** A startup configuration problem. The server must not start. */
class StartupConfigException(
    message: String,
) : IllegalStateException(message)

/** Builds the config from environment values and secrets, failing with a named error for anything missing. */
object ServerConfigLoader {
    /** Environment variable names. */
    object Env {
        const val PORT = "PORT"
        const val DB_URL = "KINGMOTH_DB_URL"
        const val DB_USER = "KINGMOTH_DB_USER"
        const val JWT_ISSUER = "KINGMOTH_JWT_ISSUER"
        const val GEMINI_MODEL = "KINGMOTH_GEMINI_MODEL"
    }

    /** Secret Manager secret names. */
    object Secrets {
        const val DB_PASSWORD = "kingmoth-db-password"
        const val JWT_SECRET = "kingmoth-jwt-secret"
        const val USDA_API_KEY = "kingmoth-usda-api-key"
        const val GEMINI_API_KEY = "kingmoth-gemini-api-key"
    }

    /**
     * Loads the config. The database and JWT values are required. The nutrition keys are required too unless
     * [nutritionRequired] is false, which only the account and ledger integration tests use; the Nutrition_Proxy
     * then answers with a clear "not configured" error instead of calling the APIs.
     */
    fun load(
        env: (String) -> String?,
        secrets: SecretSource,
        nutritionRequired: Boolean = true,
    ): ServerConfig {
        fun required(
            value: String?,
            name: String,
        ) = value?.takeIf { it.isNotBlank() } ?: throw StartupConfigException("Missing required configuration '$name'")
        val usda = secrets.read(Secrets.USDA_API_KEY)
        val gemini = secrets.read(Secrets.GEMINI_API_KEY)
        val model = env(Env.GEMINI_MODEL)
        if (nutritionRequired) {
            required(usda, Secrets.USDA_API_KEY)
            required(gemini, Secrets.GEMINI_API_KEY)
            required(model, Env.GEMINI_MODEL)
        }
        val jwtSecret = required(secrets.read(Secrets.JWT_SECRET), Secrets.JWT_SECRET)
        if (jwtSecret.length <
            MIN_JWT_SECRET
        ) {
            throw StartupConfigException("'${Secrets.JWT_SECRET}' must be at least $MIN_JWT_SECRET characters")
        }
        return ServerConfig(
            port =
                required(env(Env.PORT), Env.PORT).toIntOrNull()
                    ?: throw StartupConfigException("'${Env.PORT}' must be a number"),
            jdbcUrl = required(env(Env.DB_URL), Env.DB_URL),
            dbUser = required(env(Env.DB_USER), Env.DB_USER),
            dbPassword = required(secrets.read(Secrets.DB_PASSWORD), Secrets.DB_PASSWORD),
            jwtSecret = jwtSecret,
            jwtIssuer = required(env(Env.JWT_ISSUER), Env.JWT_ISSUER),
            usdaApiKey = usda,
            geminiApiKey = gemini,
            geminiModel = model,
        )
    }

    private const val MIN_JWT_SECRET = 32
}
