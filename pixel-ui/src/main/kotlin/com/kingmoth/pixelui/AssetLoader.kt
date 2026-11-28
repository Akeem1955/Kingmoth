package com.kingmoth.pixelui

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.IOException

/** One horizontal animation strip of equal square cells. */
class Strip(
    val bitmap: Bitmap,
    val cellWidth: Int,
) {
    /** The number of frames in the strip. */
    val frames: Int get() = bitmap.width / cellWidth
}

/** Every image one Fighter needs in a Match. [effect] is the special's effect strip, when it has one. */
class FighterArt(
    val id: String,
    val strips: Map<Anim, Strip>,
    val portrait: Bitmap,
    val effect: Strip?,
)

/** The art for one Versus Match. */
class VersusArt(
    val arena: Bitmap,
    val fighters: Map<String, FighterArt>,
)

/** The outcome of loading Match art. A failure names the asset, so the screen can show it and offer a retry. */
sealed interface AssetLoadResult {
    /** Every asset loaded. */
    class Loaded(
        val art: VersusArt,
    ) : AssetLoadResult

    /** [asset] is missing or unreadable. Nothing is substituted for it. */
    data class Failed(
        val asset: String,
        val reason: String,
    ) : AssetLoadResult
}

/** Loads the HD Arena and Fighter art from the APK's assets, at full size. */
class AssetLoader(
    private val assets: AssetManager,
) {
    // HD strips are large, so they live in GPU memory; the renderer only ever draws them with a hardware canvas.
    private val options =
        BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.HARDWARE
        }

    /** The Arena [arenaId] and every Fighter in [fighterIds]. */
    fun loadVersus(
        arenaId: String,
        fighterIds: Set<String>,
    ): AssetLoadResult =
        try {
            val arena = image("arenas/arena_$arenaId.png", ARENA_WIDTH, ARENA_HEIGHT)
            AssetLoadResult.Loaded(VersusArt(arena, fighterIds.associateWith { fighter(it) }))
        } catch (e: AssetException) {
            AssetLoadResult.Failed(e.asset, e.reason)
        }

    /** The ids of every Arena shipped in the APK, sorted. */
    fun arenaIds(): List<String> =
        assets
            .list("arenas")
            .orEmpty()
            .filter { it.startsWith("arena_") && it.endsWith(".png") }
            .map { it.removePrefix("arena_").removeSuffix(".png") }
            .sorted()

    /** The roster ids among [fighterIds] whose art is shipped in the APK. A Fighter without art is not offered. */
    fun withArt(fighterIds: List<String>): List<String> {
        val shipped = assets.list("fighters").orEmpty().toSet()
        return fighterIds.filter { it in shipped }
    }

    /** The portrait of every Fighter in [fighterIds], for selection screens. */
    fun loadPortraits(fighterIds: List<String>): Result<Map<String, Bitmap>> =
        runCatching {
            fighterIds.associateWith { image(portraitPath(it), PORTRAIT_SIZE, PORTRAIT_SIZE) }
        }

    private fun fighter(id: String): FighterArt {
        val dir = "fighters/$id"
        val strips = Anim.entries.associateWith { strip("$dir/fighter_${id}_${it.file}.png", FIGHTER_CELL) }
        val effectName = assets.list(dir).orEmpty().firstOrNull { it.startsWith("effect_") }
        val effect = effectName?.let { strip("$dir/$it", EFFECT_CELL) }
        return FighterArt(id, strips, image(portraitPath(id), PORTRAIT_SIZE, PORTRAIT_SIZE), effect)
    }

    private fun strip(
        path: String,
        cell: Int,
    ): Strip {
        val bitmap = decode(path)
        if (bitmap.height != FIGHTER_CELL || bitmap.width % cell != 0 || bitmap.width == 0) {
            throw AssetException(
                path,
                "expected a strip of $cell×$FIGHTER_CELL cells, got ${bitmap.width}×${bitmap.height}",
            )
        }
        return Strip(bitmap, cell)
    }

    private fun image(
        path: String,
        width: Int,
        height: Int,
    ): Bitmap {
        val bitmap = decode(path)
        if (bitmap.width != width || bitmap.height != height) {
            throw AssetException(path, "expected $width×$height, got ${bitmap.width}×${bitmap.height}")
        }
        return bitmap
    }

    private fun decode(path: String): Bitmap =
        try {
            assets.open(path).use { BitmapFactory.decodeStream(it, null, options) }
                ?: throw AssetException(path, "not a readable image")
        } catch (e: IOException) {
            throw AssetException(path, e.message ?: "cannot be opened", e)
        }

    private fun portraitPath(id: String) = "fighters/$id/fighter_${id}_portrait.png"

    private class AssetException(
        val asset: String,
        val reason: String,
        cause: Throwable? = null,
    ) : Exception("$asset: $reason", cause)

    private companion object {
        const val ARENA_WIDTH = 2400
        const val ARENA_HEIGHT = 1080
        const val FIGHTER_CELL = 512
        const val EFFECT_CELL = 640
        const val PORTRAIT_SIZE = 256
    }
}
