package com.kingmoth.data.remote

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.kingmoth.protocol.TokensDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Keeps the signed-in player's tokens in app-private storage. */
class TokenStore(
    private val store: DataStore<Preferences>,
) {
    /** Whether a player is signed in. */
    val signedIn: Flow<Boolean> = store.data.map { it[REFRESH] != null }

    /** The saved tokens, or null when signed out. */
    suspend fun current(): TokensDto? {
        val prefs = store.data.first()
        val expires = prefs[EXPIRES]
        val strings = listOf(prefs[ACCOUNT], prefs[ACCESS], prefs[REFRESH])
        val complete = strings.filterNotNull()
        return if (expires != null &&
            complete.size == strings.size
        ) {
            TokensDto(complete[0], complete[1], complete[2], expires)
        } else {
            null
        }
    }

    /** Saves new tokens. */
    suspend fun save(tokens: TokensDto) {
        store.edit {
            it[ACCOUNT] = tokens.accountId
            it[ACCESS] = tokens.accessToken
            it[REFRESH] = tokens.refreshToken
            it[EXPIRES] = tokens.accessExpiresAtMs
        }
    }

    /** Signs out on this device. */
    suspend fun clear() {
        store.edit { it.clear() }
    }

    private companion object {
        val ACCOUNT = stringPreferencesKey("account_id")
        val ACCESS = stringPreferencesKey("access_token")
        val REFRESH = stringPreferencesKey("refresh_token")
        val EXPIRES = longPreferencesKey("access_expires_at")
    }
}
