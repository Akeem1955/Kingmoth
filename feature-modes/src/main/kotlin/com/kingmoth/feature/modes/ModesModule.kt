package com.kingmoth.feature.modes

import android.content.Context
import com.kingmoth.pixelui.AssetLoader
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Named
import javax.inject.Singleton

/** Game-mode dependencies: the art loader and the dispatcher art is decoded on. */
@Module
@InstallIn(SingletonComponent::class)
object ModesModule {
    /** Reads Arena and Fighter art from the APK. */
    @Provides
    @Singleton
    fun assetLoader(
        @ApplicationContext context: Context,
    ): AssetLoader = AssetLoader(context.assets)

    /** Decoding art reads files, so it stays off the main thread. */
    @Provides
    @Named("art")
    fun artDispatcher(): CoroutineDispatcher = Dispatchers.IO
}
