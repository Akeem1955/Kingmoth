package com.kingmoth.core.pose

/** A point in normalized screen coordinates (0..1 on both axes). */
public data class ScreenPoint(
    val x: Double,
    val y: Double,
)

/**
 * Places the Caterpillar_Model beside the player: at hip height, offset sideways from the torso toward the side
 * with more free space. [offsetFraction] is how far outside the torso to place it, in shoulder widths, and
 * [margin] keeps the point away from the screen edge.
 */
public object CaterpillarAnchor {
    private const val LEFT_HIP = 23
    private const val RIGHT_HIP = 24
    private const val LEFT_SHOULDER = 11
    private const val RIGHT_SHOULDER = 12
    private const val HALF = 0.5

    /** The anchor point for [pose], or null when the torso fills the screen and there is no room beside it. */
    public fun place(
        pose: Pose,
        offsetFraction: Double,
        margin: Double,
    ): ScreenPoint? {
        require(offsetFraction > 0 && margin >= 0 && margin < HALF) { "invalid offset or margin" }
        val box = pose.torsoBox()
        val image = pose.image
        val shoulderWidth = kotlin.math.abs(image[LEFT_SHOULDER].x - image[RIGHT_SHOULDER].x).coerceAtLeast(margin)
        val hipY = (image[LEFT_HIP].y + image[RIGHT_HIP].y) / 2
        val leftSpace = box.minX
        val rightSpace = 1.0 - box.maxX
        val offset = shoulderWidth * offsetFraction
        val x =
            if (rightSpace >= leftSpace) {
                (box.maxX + offset).coerceAtMost(1.0 - margin)
            } else {
                (box.minX - offset).coerceAtLeast(margin)
            }
        val outside = x > box.maxX || x < box.minX
        return if (outside) ScreenPoint(x, hipY.coerceIn(margin, 1.0 - margin)) else null
    }
}
