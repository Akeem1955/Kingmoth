package com.kingmoth.core.display

/** An integer-pixel rectangle. */
public data class PixelRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

/** How the internal image is placed on the screen: the scale and the image rectangle, with bars around it. */
public data class PixelLayout(
    val scale: Int,
    val image: PixelRect,
)

/** Integer nearest-neighbor scaling, so no pixel is ever blended. */
public object PixelScaler {
    /** The largest whole scale that fits, centered, with letterbox or pillarbox bars filling the rest. */
    public fun layout(
        screenWidth: Int,
        screenHeight: Int,
        internalWidth: Int,
        internalHeight: Int,
    ): PixelLayout {
        require(internalWidth > 0 && internalHeight > 0) { "the internal size must be positive" }
        val scale = maxOf(1, minOf(screenWidth / internalWidth, screenHeight / internalHeight))
        val width = internalWidth * scale
        val height = internalHeight * scale
        return PixelLayout(scale, PixelRect((screenWidth - width) / 2, (screenHeight - height) / 2, width, height))
    }
}

/** The Versus_Style HUD, laid out in internal pixels. */
public data class VersusHud(
    val portraitA: PixelRect,
    val portraitB: PixelRect,
    val healthBarA: PixelRect,
    val healthBarB: PixelRect,
    val energyA: PixelRect,
    val energyB: PixelRect,
    val roundCounter: PixelRect,
    val timer: PixelRect,
)

/** Versus_Style HUD geometry and bar fill. */
public object HudLayout {
    // Half the 64 px portrait art, so portraits scale by a whole number.
    private const val PORTRAIT = 32
    private const val ENERGY_HEIGHT = 8
    private const val BAR_HEIGHT = 6
    private const val CENTER_WIDTH = 24
    private const val MARGIN = 2
    private const val HUD_FRACTION_DENOMINATOR = 5

    /** The HUD for an internal image [width] by [height]. Everything sits in the top fifth of the image. */
    public fun versus(
        width: Int,
        height: Int,
    ): VersusHud {
        val hudHeight = height / HUD_FRACTION_DENOMINATOR
        require(hudHeight >= PORTRAIT + MARGIN) { "the image is too small for the HUD" }
        val centerLeft = (width - CENTER_WIDTH) / 2
        val barWidth = centerLeft - PORTRAIT - 2 * MARGIN
        val barTop = MARGIN
        return VersusHud(
            portraitA = PixelRect(MARGIN, MARGIN, PORTRAIT, PORTRAIT),
            portraitB = PixelRect(width - MARGIN - PORTRAIT, MARGIN, PORTRAIT, PORTRAIT),
            healthBarA = PixelRect(MARGIN + PORTRAIT + MARGIN, barTop, barWidth - MARGIN, BAR_HEIGHT),
            healthBarB = PixelRect(centerLeft + CENTER_WIDTH + MARGIN, barTop, barWidth - MARGIN, BAR_HEIGHT),
            energyA =
                PixelRect(
                    MARGIN + PORTRAIT + MARGIN,
                    barTop + BAR_HEIGHT + MARGIN,
                    barWidth - MARGIN,
                    ENERGY_HEIGHT,
                ),
            energyB =
                PixelRect(
                    centerLeft + CENTER_WIDTH + MARGIN,
                    barTop + BAR_HEIGHT + MARGIN,
                    barWidth - MARGIN,
                    ENERGY_HEIGHT,
                ),
            roundCounter = PixelRect(centerLeft, MARGIN, CENTER_WIDTH, BAR_HEIGHT * 2),
            timer = PixelRect(centerLeft, MARGIN + BAR_HEIGHT * 2, CENTER_WIDTH, BAR_HEIGHT * 2),
        )
    }

    /** The filled width of a bar of [barWidth] for [current] out of [max], rounded to the nearest pixel. */
    public fun fill(
        current: Int,
        max: Int,
        barWidth: Int,
    ): Int {
        if (max <= 0) return 0
        val clamped = current.coerceIn(0, max).toLong()
        return ((clamped * barWidth * 2 + max) / (2L * max)).toInt()
    }
}

/** Starts a Match or Stage exactly once, however many skip taps and animation-end callbacks arrive. */
public class StartOnce {
    private var started = false

    /** Returns true only on the first call. */
    public fun tryStart(): Boolean {
        if (started) return false
        started = true
        return true
    }
}
