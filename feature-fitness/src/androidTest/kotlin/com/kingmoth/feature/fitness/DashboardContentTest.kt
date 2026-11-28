package com.kingmoth.feature.fitness

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingmoth.core.activity.ChallengeRotation
import com.kingmoth.core.activity.Nutrients
import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.model.Exercise
import com.kingmoth.data.Goals
import com.kingmoth.data.WaterUnit
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class DashboardContentTest {
    @get:Rule val compose = createComposeRule()

    private val config = (BundledConfig.load() as ConfigLoadResult.Loaded).config

    private fun summary(pending: Int) =
        DaySummary(
            date = LocalDate.of(2026, 11, 23),
            repsByExercise = mapOf(Exercise.SQUAT to 30),
            runMeters = 2_500,
            waterMl = 1_500,
            nutrients = Nutrients(1800, 120, 200, 60),
            challenge = ChallengeRotation.forDate(LocalDate.of(2026, 11, 23), config.challenges),
            challengeDone = false,
            streak = 4,
            pendingSync = pending,
            rejected = 0,
        )

    @Test
    fun aLoadFailureShowsAnErrorAndNoNumbers() {
        compose.setContent { DashboardContent(DashboardUiState.Failed("Your activity could not be loaded.")) {} }
        compose.onNodeWithTag("failed").assertExists()
        compose.onNodeWithTag("streak").assertDoesNotExist()
        compose.onNodeWithTag("water").assertDoesNotExist()
    }

    @Test
    fun theDashboardShowsTodayAndMarksPendingRecords() {
        val goals = Goals(hydrationTargetMl = 2_957, null, null, null, null, null, null, WaterUnit.FL_OZ)
        compose.setContent {
            DashboardContent(
                DashboardUiState.Ready(summary(pending = 2), goals, 2_957, stuckRecords = 0, fighter = null, hour = 9),
            ) {}
        }
        compose.onNodeWithText("4 days").assertExists()
        compose.onNodeWithText("squat: 30").assertExists()
        compose.onNodeWithTag("pending").assertExists()
        compose.onNodeWithText("51 fl oz of 100 fl oz").assertExists()
    }
}
