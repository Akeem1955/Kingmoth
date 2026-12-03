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
 * The app theme, worn as the player's chosen Fighter: Atlas Vane is Atlas Ember (umber, burnt orange, cream), Lunara
 * is Luna Moon (moon white, jade, violet), Morrow Skullwing is Grave Bloom, Mapleflare is Maple Hearth and Cinder
 * Cecropia is Cinder Ash. That Fighter is also the mascot. Before the player has chosen ([fighterId] null) the
 * theme follows the phone: Atlas Ember when [dark], Luna Moon otherwise.
 */
@Composable
fun KingMothTheme(
    fighterId: String?,
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = themeOf(fighterId, dark)
    CompositionLocalProvider(LocalBrand provides palette.brand) {
        MaterialTheme(
            colorScheme = palette.colors,
            typography = KingMothType,
            shapes = KingMothShapes,
            content = content,
        )
    }
}

/** True when [fighterId]'s theme is dark, so the system bars can use light icons. */
fun isDarkTheme(
    fighterId: String?,
    systemDark: Boolean,
): Boolean = themeOf(fighterId, systemDark).dark

/** The roster Fighters that have a theme. */
val themedFighters: Set<String> get() = PALETTES.keys

/** The theme colors of [fighterId] for a swatch on a picker, or null when it has no theme. */
fun themePreview(fighterId: String): List<Color>? =
    PALETTES[fighterId]?.let { listOf(it.colors.primary, it.colors.secondary, it.colors.background) }

private class Palette(
    val colors: ColorScheme,
    val brand: KingMothBrand,
    val dark: Boolean,
)

// A stored Fighter that later leaves the roster falls back to the phone's setting, like a player who never chose.
private fun themeOf(
    fighterId: String?,
    dark: Boolean,
): Palette = fighterId?.let { PALETTES[it] } ?: if (dark) ATLAS_EMBER else LUNA_MOON

private val ATLAS_EMBER by lazy { Palette(AtlasEmber.colors, AtlasEmber.brand, dark = true) }
private val LUNA_MOON by lazy { Palette(LunaMoon.colors, LunaMoon.brand, dark = false) }

private val PALETTES: Map<String, Palette> by lazy {
    mapOf(
        "atlas_vane" to ATLAS_EMBER,
        "lunara" to LUNA_MOON,
        "morrow_skullwing" to Palette(GraveBloom.colors, GraveBloom.brand, dark = true),
        "mapleflare" to Palette(MapleHearth.colors, MapleHearth.brand, dark = false),
        "cinder_cecropia" to Palette(CinderAsh.colors, CinderAsh.brand, dark = true),
    )
}

/** Morrow Skullwing: midnight violet and bone, with a ghostly teal. */
private object GraveBloom {
    val colors: ColorScheme =
        darkColorScheme(
            primary = hex("B48CFF"),
            onPrimary = hex("1C0B3A"),
            primaryContainer = hex("3A2466"),
            onPrimaryContainer = hex("E9DDFF"),
            secondary = hex("6FE3D2"),
            onSecondary = hex("00302A"),
            secondaryContainer = hex("114A42"),
            onSecondaryContainer = hex("C2F7EE"),
            tertiary = hex("F2E8D5"),
            onTertiary = hex("2B2416"),
            background = hex("0C0A12"),
            onBackground = hex("ECE6F5"),
            surface = hex("13101C"),
            onSurface = hex("ECE6F5"),
            surfaceVariant = hex("241E33"),
            onSurfaceVariant = hex("C9C0DA"),
            surfaceContainer = hex("1A1626"),
            surfaceContainerHigh = hex("241E33"),
            outline = hex("5D5277"),
            outlineVariant = hex("332B47"),
        )
    val brand =
        KingMothBrand(
            health = hex("FF6B8A"),
            attack = hex("B48CFF"),
            armor = hex("6FE3D2"),
            energy = hex("F2D27A"),
            hero = Brush.linearGradient(listOf(hex("3A2466"), hex("1E1436"), hex("0C0A12"))),
            heroText = hex("F4EEFF"),
            mascot = "morrow_skullwing",
        )
}

/** Mapleflare: warm parchment with maple red and autumn gold. */
private object MapleHearth {
    val colors: ColorScheme =
        lightColorScheme(
            primary = hex("B83A22"),
            onPrimary = hex("FFFFFF"),
            primaryContainer = hex("FFDAD0"),
            onPrimaryContainer = hex("3D0700"),
            secondary = hex("A86A00"),
            onSecondary = hex("FFFFFF"),
            secondaryContainer = hex("FFE0A8"),
            onSecondaryContainer = hex("2E1C00"),
            tertiary = hex("4F7A3A"),
            onTertiary = hex("FFFFFF"),
            background = hex("FBF4EA"),
            onBackground = hex("231A14"),
            surface = hex("FFFAF4"),
            onSurface = hex("231A14"),
            surfaceVariant = hex("F1E4D4"),
            onSurfaceVariant = hex("53443A"),
            surfaceContainer = hex("F6EBDD"),
            surfaceContainerHigh = hex("F0E3D2"),
            outline = hex("BFA996"),
            outlineVariant = hex("E2D2BF"),
        )
    val brand =
        KingMothBrand(
            health = hex("C8352E"),
            attack = hex("B83A22"),
            armor = hex("3E6FA8"),
            energy = hex("A86A00"),
            hero = Brush.linearGradient(listOf(hex("B83A22"), hex("C9622A"), hex("A86A00"))),
            heroText = hex("FFFFFF"),
            mascot = "mapleflare",
        )
}

/** Cinder Cecropia: charcoal and ash with flame red and a cooling teal. */
private object CinderAsh {
    val colors: ColorScheme =
        darkColorScheme(
            primary = hex("FF5A3C"),
            onPrimary = hex("2A0700"),
            primaryContainer = hex("5C1A0E"),
            onPrimaryContainer = hex("FFD9CF"),
            secondary = hex("4FC9C0"),
            onSecondary = hex("00302C"),
            secondaryContainer = hex("12443F"),
            onSecondaryContainer = hex("BFF3EE"),
            tertiary = hex("FFB547"),
            onTertiary = hex("2C1A00"),
            background = hex("0F0F11"),
            onBackground = hex("EDE8E4"),
            surface = hex("16161A"),
            onSurface = hex("EDE8E4"),
            surfaceVariant = hex("26252B"),
            onSurfaceVariant = hex("CBC4BF"),
            surfaceContainer = hex("1D1C21"),
            surfaceContainerHigh = hex("26252B"),
            outline = hex("5F5A57"),
            outlineVariant = hex("35333A"),
        )
    val brand =
        KingMothBrand(
            health = hex("FF5E6C"),
            attack = hex("FF5A3C"),
            armor = hex("4FC9C0"),
            energy = hex("FFB547"),
            hero = Brush.linearGradient(listOf(hex("5C1A0E"), hex("2B1410"), hex("0F0F11"))),
            heroText = hex("FFF0EA"),
            mascot = "cinder_cecropia",
        )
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
