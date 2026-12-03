package com.kingmoth.feature.modes

import android.content.pm.ActivityInfo
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kingmoth.core.combat.InputMapping
import com.kingmoth.core.combat.MatchOutcome
import com.kingmoth.core.config.GameConfig
import com.kingmoth.pixelui.FightDriver
import com.kingmoth.pixelui.PixelFightView
import com.kingmoth.pixelui.VersusArt
import com.kingmoth.pixelui.VersusControls
import com.kingmoth.pixelui.VersusScene
import com.kingmoth.pixelui.audio.FightSounds
import com.kingmoth.pixelui.audio.LocalGameAudio
import com.kingmoth.pixelui.audio.Music
import com.kingmoth.pixelui.audio.MusicWhileShown
import com.kingmoth.pixelui.audio.Sfx
import com.kingmoth.pixelui.audio.withSound
import com.kingmoth.pixelui.theme.FighterMascot
import com.kingmoth.pixelui.theme.LocalBrand

/** The fight renderer for [driver]. A new [driver] restarts the fight on the same surface. */
@Composable
internal fun FightSurface(
    art: VersusArt,
    driver: FightDriver,
    config: GameConfig,
    onMatchEnd: (MatchOutcome) -> Unit,
) {
    val audio = LocalGameAudio.current
    MusicWhileShown(Music.FIGHT)
    AndroidView(
        update = { view ->
            view.restart(
                driver,
                VersusScene(art, config.fighters, config.combat.jump.airTicks, config.combat.arenaWidth),
                FightSounds(audio),
            )
        },
        factory = { context ->
            PixelFightView(
                context = context,
                scene = VersusScene(art, config.fighters, config.combat.jump.airTicks, config.combat.arenaWidth),
                driver = driver,
                controls = VersusControls(InputMapping(config.controls, config.combat.dash)),
                ticksPerSecond = config.combat.ticksPerSecond,
                sounds = FightSounds(audio),
                onMatchEnd = onMatchEnd,
            )
        },
        modifier = Modifier.fillMaxSize().testTag("fight"),
    )
}

/** The result over an ended fight, low on the screen so the scene's own end banner stays visible. */
@Composable
internal fun ResultOverlay(
    title: String,
    detail: String?,
    primary: String,
    onPrimary: () -> Unit,
    secondary: String,
    onSecondary: () -> Unit,
) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .background(Color.Black.copy(alpha = RESULT_SCRIM_ALPHA), RoundedCornerShape(16.dp))
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = Color.White,
                modifier = Modifier.testTag("fight_result"),
            )
            detail?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Color.White) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = withSound(Sfx.UI_CONFIRM, onPrimary), modifier = Modifier.testTag("result_primary")) {
                    Text(primary)
                }
                OutlinedButton(onClick = withSound(Sfx.UI_BACK, onSecondary), modifier = Modifier.testTag("result_secondary")) {
                    Text(secondary, color = Color.White)
                }
            }
        }
    }
}

/** A full-screen message in the theme's hero colors, with the mascot, for loading and for errors. */
@Composable
internal fun HeroMessage(
    title: String,
    detail: String?,
    busy: Boolean,
    actions: @Composable () -> Unit,
) {
    val brand = LocalBrand.current
    Box(
        Modifier
            .fillMaxSize()
            .background(brand.hero)
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FighterMascot(brand.mascot, contentDescription = null, modifier = Modifier.size(180.dp))
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = brand.heroText,
                textAlign = TextAlign.Center,
            )
            detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyLarge,
                    color = brand.heroText,
                    textAlign = TextAlign.Center,
                )
            }
            if (busy) CircularProgressIndicator(color = brand.energy)
            actions()
        }
    }
}

/**
 * Immersive fullscreen while composed: landscape, no status or navigation bars (a swipe from the edge shows them
 * briefly), and drawing into the camera cutout. Everything is given back afterwards.
 */
@Composable
internal fun Landscape() {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity) {
        val window = activity.window
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val orientation = activity.requestedOrientation
        // Drawing into the camera cutout exists from Android 9; older phones simply keep it black.
        val cutouts = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        val cutout = if (cutouts) window.attributes.layoutInDisplayCutoutMode else null
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (cutouts) {
            window.attributes =
                window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
        }
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            // The whole app runs fullscreen, so the system bars stay hidden after a fight too.
            if (cutouts && cutout != null) {
                window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = cutout }
            }
            activity.requestedOrientation = orientation
        }
    }
}

// Dark enough to read the result over any Arena, light enough to keep the fight visible behind it.
private const val RESULT_SCRIM_ALPHA = 0.55f
