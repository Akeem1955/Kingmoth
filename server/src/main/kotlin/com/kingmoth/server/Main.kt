package com.kingmoth.server

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Clock

private const val DELETION_SWEEP_MS = 60 * 60 * 1000L

fun main() {
    val project =
        System.getenv("GOOGLE_CLOUD_PROJECT")
            ?: throw StartupConfigException("Missing required configuration 'GOOGLE_CLOUD_PROJECT'")
    val config = ServerConfigLoader.load(System::getenv, GoogleSecretSource(project))
    val game = loadGameConfig()
    val (db, _) = Database.connect(config, Dispatchers.IO)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val services = buildServices(config, game, Infrastructure(db, nutritionHttpClient(game), scope, Clock.systemUTC()))
    scope.launch {
        while (isActive) {
            services.auth.accounts.runDeletions()
            delay(DELETION_SWEEP_MS)
        }
    }
    embeddedServer(Netty, port = config.port) { kingmoth(services) }.start(wait = true)
}
