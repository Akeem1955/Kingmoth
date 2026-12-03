package com.kingmoth.feature.account

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kingmoth.pixelui.audio.Sfx
import com.kingmoth.pixelui.audio.withSound
import com.kingmoth.pixelui.theme.FighterMascot
import com.kingmoth.pixelui.theme.LocalBrand
import com.kingmoth.pixelui.theme.themePreview

/** First-run setup, shown once before the main app. */
@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    OnboardingContent(state, viewModel::onEvent)
}

/** The stateless setup screens. */
@Composable
fun OnboardingContent(
    state: OnboardingUiState,
    onEvent: (OnboardingEvent) -> Unit,
) {
    val brand = LocalBrand.current
    Box(Modifier.fillMaxSize().background(brand.hero).testTag("onboarding")) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
            StepHeader(state.step, onBack = { onEvent(OnboardingEvent.Back) })
            AnimatedContent(
                targetState = state.step,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    val sign = if (forward) 1 else -1
                    (slideInHorizontally { it * sign / SLIDE_DIVISOR } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it * sign / SLIDE_DIVISOR } + fadeOut())
                },
                modifier = Modifier.weight(1f),
                label = "onboarding_step",
            ) { step ->
                when (step) {
                    OnboardingStep.WELCOME -> Welcome(onNext = { onEvent(OnboardingEvent.Next) })
                    OnboardingStep.FIGHTER -> ChooseFighter(state, onEvent)
                    OnboardingStep.GOALS -> Goals(state, onEvent)
                    OnboardingStep.CAMERA -> Camera(state.finishing, onFinish = { onEvent(OnboardingEvent.Finish) })
                }
            }
        }
    }
}

@Composable
private fun StepHeader(
    step: OnboardingStep,
    onBack: () -> Unit,
) {
    val text = LocalBrand.current.heroText
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(72.dp)) {
            if (step != OnboardingStep.WELCOME) {
                TextButton(
                    onClick = withSound(Sfx.UI_BACK, onBack),
                    modifier = Modifier.testTag("onboarding_back"),
                ) { Text("Back", color = text) }
            }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
            OnboardingStep.entries.forEach { s ->
                val active = s.ordinal <= step.ordinal
                val width by animateFloatAsState(if (s == step) DOT_ACTIVE else DOT_IDLE, label = "dot")
                Box(
                    Modifier
                        .padding(horizontal = 4.dp)
                        .size(width = width.dp, height = DOT_IDLE.dp)
                        .clip(CircleShape)
                        .background(text.copy(alpha = if (active) 1f else IDLE_ALPHA)),
                )
            }
        }
        Spacer(Modifier.width(72.dp))
    }
}

@Composable
private fun Welcome(onNext: () -> Unit) {
    val brand = LocalBrand.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        FighterMascot(brand.mascot, contentDescription = null, modifier = Modifier.size(240.dp))
        Text(
            "KINGMOTH",
            style = MaterialTheme.typography.displaySmall,
            color = brand.heroText,
            fontWeight = FontWeight.Black,
        )
        Text(
            "Train for real. Fight with what you earn.",
            style = MaterialTheme.typography.titleMedium,
            color = brand.heroText,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Pitch("Every clean Rep your camera counts builds your Fighter's stats.")
        Pitch("Spend that strength in fights against the computer and real players.")
        Pitch("Your camera video never leaves your phone.")
        Spacer(Modifier.height(8.dp))
        BigButton("LET'S GO", onClick = onNext, tag = "onboarding_start")
    }
}

@Composable
private fun Pitch(text: String) {
    val brand = LocalBrand.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(brand.energy))
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = brand.heroText)
    }
}

@Composable
private fun ChooseFighter(
    state: OnboardingUiState,
    onEvent: (OnboardingEvent) -> Unit,
) {
    val brand = LocalBrand.current
    val chosen = state.fighters.firstOrNull { it.id == state.fighter }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Title("CHOOSE YOUR FIGHTER")
        Text(
            "Your Fighter sets the colors of the whole app. In a fight you can still play as anyone.",
            style = MaterialTheme.typography.bodyMedium,
            color = brand.heroText,
            textAlign = TextAlign.Center,
        )
        Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
            if (chosen != null) {
                FighterMascot(chosen.id, contentDescription = chosen.name, modifier = Modifier.size(220.dp))
            } else {
                Text("Tap a Fighter", style = MaterialTheme.typography.titleLarge, color = brand.heroText)
            }
        }
        chosen?.let {
            Text(it.name.uppercase(), style = MaterialTheme.typography.headlineMedium, color = brand.heroText)
            Text(
                "${it.specialName}: ${it.specialText}",
                style = MaterialTheme.typography.bodyMedium,
                color = brand.heroText,
                textAlign = TextAlign.Center,
            )
        }
        // Two tiles per row, each taking half the width, so every Fighter fits however many there are.
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.fighters.chunked(TILES_PER_ROW).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { f ->
                        FighterTile(
                            f,
                            selected = f.id == state.fighter,
                            onClick = { onEvent(OnboardingEvent.PickFighter(f.id)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // An odd last tile keeps its half width instead of stretching across the row.
                    repeat(TILES_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        BigButton("THIS IS MY FIGHTER", onClick = {
            onEvent(OnboardingEvent.Next)
        }, enabled = chosen != null, tag = "onboarding_fighter_next")
    }
}

@Composable
private fun FighterTile(
    fighter: OnboardingFighter,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val brand = LocalBrand.current
    val grow by animateFloatAsState(if (selected) SELECTED_SCALE else 1f, label = "tile")
    Surface(
        onClick = withSound(Sfx.UI_SELECT, onClick),
        shape = MaterialTheme.shapes.medium,
        color = Color.Black.copy(alpha = TILE_ALPHA),
        border =
            BorderStroke(
                if (selected) 3.dp else 1.dp,
                if (selected) brand.energy else brand.heroText.copy(alpha = IDLE_ALPHA),
            ),
        modifier = modifier.scale(grow).testTag("onboarding_fighter_${fighter.id}"),
    ) {
        Column(Modifier.padding(10.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            FighterMascot(fighter.id, contentDescription = null, modifier = Modifier.size(90.dp))
            Text(
                fighter.name,
                style = MaterialTheme.typography.labelLarge,
                color = brand.heroText,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                themePreview(fighter.id).orEmpty().forEach { c ->
                    Box(Modifier.size(12.dp).clip(CircleShape).background(c))
                }
            }
        }
    }
}

@Composable
private fun Goals(
    state: OnboardingUiState,
    onEvent: (OnboardingEvent) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Title("SET YOUR DAILY GOALS")
        GoalSlider(
            label = "Reps a day",
            value = "${state.repsGoal}",
            current = state.repsGoal,
            range = state.repsRange,
            onChange = { onEvent(OnboardingEvent.RepsGoal(it)) },
            tag = "onboarding_reps",
        )
        GoalSlider(
            label = "Water a day",
            value = "%.1f L".format(state.waterGoalMl / ML_PER_LITER),
            current = state.waterGoalMl,
            range = state.waterRange,
            onChange = { onEvent(OnboardingEvent.WaterGoal(it)) },
            tag = "onboarding_water",
        )
        BigButton("NEXT", onClick = { onEvent(OnboardingEvent.Next) }, tag = "onboarding_goals_next")
    }
}

@Composable
private fun GoalSlider(
    label: String,
    value: String,
    current: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    tag: String,
) {
    val brand = LocalBrand.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = Color.Black.copy(alpha = TILE_ALPHA),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelLarge, color = brand.heroText)
            Text(value, style = MaterialTheme.typography.displaySmall, color = brand.heroText)
            Slider(
                value = current.toFloat(),
                onValueChange = { onChange(it.toInt()) },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                colors = SliderDefaults.colors(thumbColor = brand.energy, activeTrackColor = brand.energy),
                modifier = Modifier.testTag(tag),
            )
        }
    }
}

@Composable
private fun Camera(
    finishing: Boolean,
    onFinish: () -> Unit,
) {
    val brand = LocalBrand.current
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            granted = allowed
            onFinish()
        }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        FighterMascot(brand.mascot, contentDescription = null, modifier = Modifier.size(200.dp))
        Title("COUNT REPS WITH YOUR CAMERA")
        Text(
            "KingMoth watches your form so only clean Reps count. The video stays on your phone.",
            style = MaterialTheme.typography.bodyLarge,
            color = brand.heroText,
            textAlign = TextAlign.Center,
        )
        if (granted) {
            BigButton(
                "ENTER KINGMOTH",
                onClick = withSound(Sfx.LEVEL_UP, onFinish),
                enabled = !finishing,
                tag = "onboarding_finish",
            )
        } else {
            BigButton(
                "ALLOW CAMERA",
                onClick = { launcher.launch(Manifest.permission.CAMERA) },
                enabled = !finishing,
                tag = "onboarding_camera",
            )
            TextButton(
                onClick = withSound(Sfx.LEVEL_UP, onFinish),
                enabled = !finishing,
                modifier = Modifier.testTag("onboarding_skip"),
            ) {
                Text("Not now", color = brand.heroText)
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium,
        color = LocalBrand.current.heroText,
        fontWeight = FontWeight.Black,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun BigButton(
    text: String,
    onClick: () -> Unit,
    tag: String,
    enabled: Boolean = true,
) {
    Button(
        onClick = withSound(Sfx.UI_CONFIRM, onClick),
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().height(60.dp).testTag(tag),
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
    }
}

private const val SLIDE_DIVISOR = 3
private const val DOT_IDLE = 8f
private const val DOT_ACTIVE = 28f
private const val IDLE_ALPHA = 0.35f
private const val TILE_ALPHA = 0.25f
private const val SELECTED_SCALE = 1.05f
private const val TILES_PER_ROW = 2
private const val ML_PER_LITER = 1000.0
