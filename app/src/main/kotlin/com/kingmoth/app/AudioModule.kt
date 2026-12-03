package com.kingmoth.app

import android.content.Context
import com.kingmoth.pixelui.audio.GameAudio
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** The app's sound. One instance decodes every effect once for the whole app. */
@Module
@InstallIn(SingletonComponent::class)
object AudioModule {
    @Provides
    @Singleton
    fun gameAudio(
        @ApplicationContext context: Context,
    ): GameAudio = GameAudio(context.assets)
}
