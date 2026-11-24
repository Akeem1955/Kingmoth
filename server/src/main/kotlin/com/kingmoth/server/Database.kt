package com.kingmoth.server

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.flywaydb.core.Flyway
import java.sql.Connection
import javax.sql.DataSource

/** The connection pool, migrated to the latest schema on startup. */
class Database(
    private val dataSource: DataSource,
    private val io: CoroutineDispatcher,
) {
    /** Runs [block] in one transaction on the IO dispatcher. Anything that escapes [block] rolls it back. */
    suspend fun <T> transaction(block: (Connection) -> T): T =
        withContext(io) {
            dataSource.connection.use { connection ->
                connection.autoCommit = false
                var committed = false
                try {
                    block(connection).also {
                        connection.commit()
                        committed = true
                    }
                } finally {
                    if (!committed) connection.rollback()
                }
            }
        }

    companion object {
        private const val POOL_SIZE = 10

        /** Opens a pool and runs the Flyway migrations. */
        fun connect(
            config: ServerConfig,
            io: CoroutineDispatcher,
        ): Pair<Database, HikariDataSource> {
            val hikari =
                HikariDataSource(
                    HikariConfig().apply {
                        jdbcUrl = config.jdbcUrl
                        username = config.dbUser
                        password = config.dbPassword
                        maximumPoolSize = POOL_SIZE
                    },
                )
            Flyway
                .configure()
                .dataSource(hikari)
                .load()
                .migrate()
            return Database(hikari, io) to hikari
        }
    }
}
