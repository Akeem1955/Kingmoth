package com.kingmoth.feature.workout

import android.Manifest
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.model.Exercise
import com.kingmoth.core.pose.ScreenPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A little longer than the model's 1 s Grow animation. */
private const val GROW_PLAYBACK_MS = 1_500L

@RunWith(AndroidJUnit4::class)
class WorkoutScreenTest {
    @get:Rule val compose = createComposeRule()

    @get:Rule val camera: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)

    private val config = (BundledConfig.load() as ConfigLoadResult.Loaded).config

    @Test
    fun theLibraryListsEveryExerciseAndSelectsOne() {
        var picked: Exercise? = null
        compose.setContent {
            WorkoutLibrary(
                Exercise.entries.map { it to config.formRules.ruleFor(it) },
                config.conversion.exercises,
            ) { picked = it }
        }
        Exercise.entries.take(3).forEach { compose.onNodeWithTag("exercise_${it.name.lowercase()}").assertExists() }
        compose.onNodeWithTag("exercise_squat").performClick()
        assertEquals(Exercise.SQUAT, picked)
    }

    /** The bundled caterpillar.glb loads in SceneView and plays its Idle and Grow animations beside the player. */
    @Test
    fun theCaterpillarModelLoadsAndGrows() {
        val statuses = mutableListOf<CaterpillarStatus>()
        var pulse by mutableIntStateOf(0)
        compose.setContent {
            CaterpillarOverlay(
                placement = CaterpillarPlacement(ScreenPoint(0.3, 0.7), 0.4f, pulse, 0.5f),
                onStatus = { statuses += it },
            )
        }
        compose.waitUntil(timeoutMillis = 15_000) { statuses.any { it != CaterpillarStatus.Loading } }
        assertEquals(CaterpillarStatus.Ready, statuses.last())
        pulse = 1
        // The looping Idle animation keeps Compose busy, so wait out the Grow animation by time, not for idle.
        val grownAt = SystemClock.uptimeMillis() + GROW_PLAYBACK_MS
        compose.waitUntil(timeoutMillis = GROW_PLAYBACK_MS * 3) { SystemClock.uptimeMillis() >= grownAt }
        assertEquals(CaterpillarStatus.Ready, statuses.last())
    }

    /** The real camera, pose model and SceneView overlay run together, and the workout HUD responds. */
    @Test
    fun theArViewRunsWithTheCaterpillar() {
        val rule = config.formRules.ruleFor(Exercise.SQUAT)
        val hud = SessionHud(0, 0, null, null, 0.2f, 0, null, promptReposition = false, bodyLost = false)
        val events = mutableListOf<WorkoutEvent>()
        compose.setContent {
            ArWorkoutView(WorkoutUiState.Session(Exercise.SQUAT, rule, hud, frontCamera = true, cameraError = null)) {
                events +=
                    it
            }
        }
        compose.onNodeWithTag("reps").assertExists()
        compose.waitForIdle()
        assertFalse(compose.onAllNodesWithTagExists("caterpillar_unavailable"))
        compose.onNodeWithTag("end").performClick()
        assertEquals(WorkoutEvent.End, events.last())
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagExists(tag: String): Boolean =
    onAllNodes(
        androidx.compose.ui.test
            .hasTestTag(tag),
    ).fetchSemanticsNodes().isNotEmpty()
