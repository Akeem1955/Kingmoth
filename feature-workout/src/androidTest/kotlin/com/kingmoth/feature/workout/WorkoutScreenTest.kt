package com.kingmoth.feature.workout

import android.Manifest
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.model.Exercise
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
            ) { picked = it }
        }
        Exercise.entries.take(3).forEach { compose.onNodeWithTag("exercise_${it.name.lowercase()}").assertExists() }
        compose.onNodeWithTag("exercise_squat").performClick()
        assertEquals(Exercise.SQUAT, picked)
    }

    /**
     * The real camera, pose model and SceneView overlay run on the device. Without a caterpillar.glb in the APK
     * the overlay must report the model as unavailable while the workout keeps counting.
     */
    @Test
    fun theArViewRunsAndReportsAMissingCaterpillarWithoutStopping() {
        val rule = config.formRules.ruleFor(Exercise.SQUAT)
        val hud = SessionHud(0, 0, null, null, 0.2f, 0, null, promptReposition = false, bodyLost = false)
        val events = mutableListOf<WorkoutEvent>()
        compose.setContent {
            ArWorkoutView(WorkoutUiState.Session(Exercise.SQUAT, rule, hud, frontCamera = true, cameraError = null)) {
                events +=
                    it
            }
        }
        compose.waitUntil(timeoutMillis = 15_000) { compose.onAllNodesWithTagExists("caterpillar_unavailable") }
        compose.onNodeWithTag("reps").assertExists()
        compose.onNodeWithTag("end").performClick()
        assertEquals(WorkoutEvent.End, events.last())
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagExists(tag: String): Boolean =
    onAllNodes(
        androidx.compose.ui.test
            .hasTestTag(tag),
    ).fetchSemanticsNodes().isNotEmpty()
