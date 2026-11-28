package com.kingmoth.pixelui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The app theme. It follows the phone's light or dark setting: dark is Atlas Ember (umber, burnt orange, cream,
 * with Atlas Vane as mascot) and light is Luna Moon (moon white, jade, violet, with Lunara as mascot).
 */
@Composable
fun KingMothTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val brand = if (dark) AtlasEmber.brand else LunaMoon.brand
    CompositionLocalProvider(LocalBrand provides brand) {
        MaterialTheme(
            colorScheme = if (dark) AtlasEmber.colors else LunaMoon.colors,
            typography = KingMothType,
            shapes = KingMothShapes,
            content = content,
        )
    }
}

private object AtlasEmber {
    val colors: ColorScheme =
        darkColorScheme(
            primary = hex("F28C3D"),
            onPrimary = hex("1E0F05"),
            primaryContainer = hex("5A2E12"),
            onPrimaryContainer = hex("FFDCC4"),
            secondary = hex("7FD1A8"),
            onSecondary = hex("06291A"),
            secondaryContainer = hex("1F4434"),
            onSecondaryContainer = hex("C6F2DA"),
            tertiary = hex("C3A0FF"),
            onTertiary = hex("261245"),
            background = hex("120B08"),
            onBackground = hex("F3E6DA"),
            surface = hex("1A110D"),
            onSurface = hex("F3E6DA"),
            surfaceVariant = hex("2B1E17"),
            onSurfaceVariant = hex("D6C2B2"),
            surfaceContainer = hex("221712"),
            surfaceContainerHigh = hex("2B1E17"),
            outline = hex("6A4F3E"),
            outlineVariant = hex("3D2B21"),
        )
    val brand =
        KingMothBrand(
            health = hex("FF6B6B"),
            attack = hex("F28C3D"),
            armor = hex("6CB6F2"),
            energy = hex("FFD166"),
            hero = Brush.linearGradient(listOf(hex("7A3510"), hex("3B1A0B"), hex("1A0E08"))),
            heroText = hex("FFF1E4"),
            mascot = "atlas_vane",
        )
}

private object LunaMoon {
    val colors: ColorScheme =
        lightColorScheme(
            primary = hex("2E8F6A"),
            onPrimary = hex("FFFFFF"),
            primaryContainer = hex("C6F2DA"),
            onPrimaryContainer = hex("00291A"),
            secondary = hex("C9622A"),
            onSecondary = hex("FFFFFF"),
            secondaryContainer = hex("FFDCC4"),
            onSecondaryContainer = hex("3A1600"),
            tertiary = hex("7B4FC9"),
            onTertiary = hex("FFFFFF"),
            background = hex("F7F4EC"),
            onBackground = hex("1D1A16"),
            surface = hex("FFFDF8"),
            onSurface = hex("1D1A16"),
            surfaceVariant = hex("EDE7DA"),
            onSurfaceVariant = hex("4E473C"),
            surfaceContainer = hex("F2EDE2"),
            surfaceContainerHigh = hex("ECE6DA"),
            outline = hex("B8AE9C"),
            outlineVariant = hex("DCD4C4"),
        )
    val brand =
        KingMothBrand(
            health = hex("D64550"),
            attack = hex("C9622A"),
            armor = hex("2F7FC1"),
            energy = hex("7B4FC9"),
            hero = Brush.linearGradient(listOf(hex("2E8F6A"), hex("3E6F9A"), hex("6A4BB0"))),
            heroText = hex("FFFFFF"),
            mascot = "lunara",
        )
}

private val KingMothType =
    Typography(
        displaySmall = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
        headlineLarge = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
        headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.25).sp),
        headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
        titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
        titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
        titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp),
        bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
        bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp),
        labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
        labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp),
    )

private val KingMothShapes =
    Shapes(
        extraSmall = RoundedCornerShape(size = 8.dp),
        small = RoundedCornerShape(size = 12.dp),
        medium = RoundedCornerShape(size = 20.dp),
        large = RoundedCornerShape(size = 28.dp),
        extraLarge = RoundedCornerShape(size = 36.dp),
    )

/** A color from an RGB hex string such as "F28C3D". */
private fun hex(rgb: String): Color = Color(android.graphics.Color.parseColor("#$rgb"))
