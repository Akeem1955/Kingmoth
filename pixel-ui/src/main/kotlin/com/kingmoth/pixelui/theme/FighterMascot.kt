package com.kingmoth.pixelui.theme

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * A roster Fighter's idle animation, looping, for decorating screens. It decodes the idle strip at half size, so a
 * mascot costs a few megabytes, not the full fight-quality strip, off the main thread on [decodeDispatcher]. When the
 * art is not installed nothing is drawn.
 */
@Composable
fun FighterMascot(
    fighterId: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    frameMillis: Long = MASCOT_FRAME_MS,
    decodeDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val assets = LocalContext.current.assets
    val frames by produceState(emptyList<ImageBitmap>(), fighterId) {
        value = withContext(decodeDispatcher) { idleFrames(assets, fighterId) }
    }
    if (frames.isEmpty()) return
    var index by remember(fighterId) { mutableIntStateOf(0) }
    LaunchedEffect(fighterId, frames.size) {
        while (isActive) {
            delay(frameMillis)
            index = (index + 1) % frames.size
        }
    }
    Image(frames[index], contentDescription, modifier, contentScale = ContentScale.Fit)
}

/** The idle strip split into frames, or an empty list when the Fighter has no art in the APK. */
private fun idleFrames(
    assets: AssetManager,
    id: String,
): List<ImageBitmap> {
    val options = BitmapFactory.Options().apply { inSampleSize = SAMPLE }
    val strip =
        try {
            assets.open("fighters/$id/fighter_${id}_idle.png").use { BitmapFactory.decodeStream(it, null, options) }
        } catch (e: IOException) {
            android.util.Log.w("FighterMascot", "No idle art for $id", e)
            null
        } ?: return emptyList()
    val cell = strip.height
    val frames =
        (0 until strip.width / cell).map {
            Bitmap
                .createBitmap(
                    strip,
                    it * cell,
                    0,
                    cell,
                    cell,
                ).asImageBitmap()
        }
    strip.recycle()
    return frames
}

private const val SAMPLE = 2
private const val MASCOT_FRAME_MS = 140L
