package com.kingmoth.feature.workout

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kingmoth.core.config.CameraOrientation
import com.kingmoth.core.config.ExerciseRule
import com.kingmoth.core.model.Exercise

/** The workout tab: the exercise library, then the AR_Workout_View, then the session summary. */
@Composable
fun WorkoutScreen(viewModel: WorkoutViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (val s = state) {
        is WorkoutUiState.Library -> WorkoutLibrary(s.exercises) { viewModel.onEvent(WorkoutEvent.Select(it)) }
        is WorkoutUiState.Session -> CameraGate { ArWorkoutView(s, viewModel::onEvent) }
        is WorkoutUiState.Saved -> SessionSummary(s) { viewModel.onEvent(WorkoutEvent.Done) }
    }
}

/** Every Supported_Exercise with what it trains and how to film it. */
@Composable
fun WorkoutLibrary(
    exercises: List<Pair<Exercise, ExerciseRule>>,
    onSelect: (Exercise) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Workout", style = MaterialTheme.typography.headlineMedium) }
        items(exercises, key = { it.first.name }) { (exercise, rule) ->
            Card(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        onSelect(
                            exercise,
                        )
                    }.testTag("exercise_${exercise.name.lowercase()}"),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(rule.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(rule.muscleGroup, style = MaterialTheme.typography.bodySmall)
                    Text(if (rule.orientation == CameraOrientation.SIDE) "Phone to your side" else "Face the phone")
                    Text(rule.instructions, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Asks for camera access before the session starts, and explains how to enable it after a denial. */
@Composable
fun CameraGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var asked by remember { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            granted = it
            asked = true
        }
    if (granted) {
        content()
        return
    }
    Column(
        Modifier.fillMaxSize().padding(24.dp).testTag("camera_needed"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("KingMoth needs the camera to see your form and count your reps. Video never leaves your phone.")
        if (!asked) {
            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
        } else {
            Button(onClick = {
                val intent =
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    )
                context.startActivity(intent)
            }) { Text("Open settings") }
        }
    }
}

/** The end of a session. */
@Composable
fun SessionSummary(
    saved: WorkoutUiState.Saved,
    onDone: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "${saved.reps} verified reps",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.testTag("summary_reps"),
        )
        Text(
            if (saved.reps >
                0
            ) {
                "Saved. They sync to your fighter when you are online."
            } else {
                "No reps passed form checks this time."
            },
        )
        Button(onClick = onDone) { Text("Done") }
    }
}
