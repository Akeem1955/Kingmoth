package com.kingmoth.pixelui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Brand values Material's color scheme has no slot for: the colors of the three Fighter stats, the hero gradient,
 * and which roster Fighter is the mascot of the current theme.
 */
@Immutable
data class KingMothBrand(
    val health: Color,
    val attack: Color,
    val armor: Color,
    val energy: Color,
    val hero: Brush,
    val heroText: Color,
    val mascot: String,
)

/** The brand of the surrounding [KingMothTheme]. */
val LocalBrand =
    staticCompositionLocalOf<KingMothBrand> { error("KingMothBrand is only available inside KingMothTheme") }
