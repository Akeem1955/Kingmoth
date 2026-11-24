package com.kingmoth.server

import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant
import java.util.UUID

/**
 * Runs a parameterized statement. Parameters are bound in order, so no SQL text is ever built from request values.
 * Supported types: String, Int, Long, Boolean, UUID, Instant and null.
 */
fun Connection.update(
    sql: String,
    vararg params: Any?,
): Int = prepareStatement(sql).use { it.bind(params).executeUpdate() }

/** Runs a parameterized query and maps every row. */
fun <T> Connection.query(
    sql: String,
    vararg params: Any?,
    row: (ResultSet) -> T,
): List<T> =
    prepareStatement(sql).use { statement ->
        statement.bind(params).executeQuery().use { rs ->
            buildList { while (rs.next()) add(row(rs)) }
        }
    }

/** Runs a parameterized query that returns at most one row. */
fun <T> Connection.queryOne(
    sql: String,
    vararg params: Any?,
    row: (ResultSet) -> T,
): T? = query(sql, *params, row = row).firstOrNull()

private fun PreparedStatement.bind(params: Array<out Any?>): PreparedStatement {
    params.forEachIndexed { i, value ->
        val index = i + 1
        when (value) {
            null -> setNull(index, Types.NULL)
            is String -> setString(index, value)
            is Int -> setInt(index, value)
            is Long -> setLong(index, value)
            is Boolean -> setBoolean(index, value)
            is UUID -> setObject(index, value)
            is Instant -> setTimestamp(index, Timestamp.from(value))
            else -> throw IllegalArgumentException("unsupported SQL parameter type ${value::class.simpleName}")
        }
    }
    return this
}

/** Reads a TIMESTAMPTZ column as an [Instant]. */
fun ResultSet.instant(column: Int): Instant = getTimestamp(column).toInstant()

/** Reads a UUID column. */
fun ResultSet.uuid(column: Int): UUID = getObject(column, UUID::class.java)
