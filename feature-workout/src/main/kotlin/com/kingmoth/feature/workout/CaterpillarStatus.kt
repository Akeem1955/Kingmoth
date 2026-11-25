package com.kingmoth.feature.workout

import com.kingmoth.core.pose.ScreenPoint

/** Whether the 3D caterpillar could be shown. */
sealed interface CaterpillarStatus {
    /** Still loading. */
    data object Loading : CaterpillarStatus

    /** Showing. */
    data object Ready : CaterpillarStatus

    /** The model is missing or broken. The workout continues without it and no substitute is drawn. */
    data class Unavailable(
        val reason: String,
    ) : CaterpillarStatus
}

/**
 * Where and how big to draw the Caterpillar_Model. [anchor] is a normalized screen point beside the player,
 * [growPulse] increases once per counted Rep, and [aspect] is the overlay's width divided by its height.
 */
data class CaterpillarPlacement(
    val anchor: ScreenPoint?,
    val scale: Float,
    val growPulse: Int,
    val aspect: Float,
)
