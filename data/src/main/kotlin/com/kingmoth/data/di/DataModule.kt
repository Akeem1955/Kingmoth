package com.kingmoth.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.work.WorkManager
import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.GameConfig
import com.kingmoth.data.BuildConfig
import com.kingmoth.data.SettingsStore
import com.kingmoth.data.ZoneSource
import com.kingmoth.data.local.KingMothDatabase
import com.kingmoth.data.local.RecordDao
import com.kingmoth.data.remote.TokenStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.ZoneId
import javax.inject.Named
import javax.inject.Singleton

/** Config and build values. */
@Module
@InstallIn(SingletonComponent::class)
object ConfigModule {
    /** The outcome of reading the bundled config files. The app shows these errors instead of running. */
    @Provides
    @Singleton
    fun configLoad(): ConfigLoadResult = BundledConfig.load()

    /**
     * The validated game config. The startup screen checks [configLoad] first and builds nothing that needs config
     * when it failed, so reaching the error branch is a programmer error.
     */
    @Provides
    @Singleton
    fun gameConfig(result: ConfigLoadResult): GameConfig =
        when (result) {
            is ConfigLoadResult.Loaded -> result.config
            is ConfigLoadResult.Failed -> error("config is invalid: ${result.errors.joinToString { it.describe() }}")
        }

    /** The server base URL from the build. Empty means the build was not configured; the app reports it. */
    @Provides
    @Named("apiBaseUrl")
    fun apiBaseUrl(): String = BuildConfig.API_BASE_URL

    /** The player's time zone, which defines every Calendar_Day. */
    @Provides
    fun zone(): ZoneSource = ZoneSource { ZoneId.systemDefault() }
}

/** On-device storage. */
@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    @Provides
    @Singleton
    fun database(
        @ApplicationContext context: Context,
    ): KingMothDatabase = Room.databaseBuilder(context, KingMothDatabase::class.java, "kingmoth.db").build()

    @Provides
    fun recordDao(db: KingMothDatabase): RecordDao = db.records()

    @Provides
    @Singleton
    fun workManager(
        @ApplicationContext context: Context,
    ): WorkManager = WorkManager.getInstance(context)

    @Provides
    @Singleton
    fun tokenStore(
        @ApplicationContext context: Context,
    ): TokenStore = TokenStore(preferences(context, "tokens"))

    @Provides
    @Singleton
    fun settingsStore(
        @ApplicationContext context: Context,
    ): SettingsStore = SettingsStore(preferences(context, "settings"))

    private fun preferences(
        context: Context,
        name: String,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile(name) }
}
