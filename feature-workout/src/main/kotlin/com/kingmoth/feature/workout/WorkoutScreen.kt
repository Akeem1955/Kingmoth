package com.kingmoth.feature.workout

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kingmoth.pixelui.audio.LocalGameAudio
import com.kingmoth.pixelui.audio.Music
import com.kingmoth.pixelui.audio.MusicWhileShown
import com.kingmoth.pixelui.audio.Sfx

/** The workout tab: the exercise library, then the AR_Workout_View, then the session summary. */
@Composable
fun WorkoutScreen(viewModel: WorkoutViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (val s = state) {
        is WorkoutUiState.Library -> WorkoutLibrary(s.exercises, s.gains) { viewModel.onEvent(WorkoutEvent.Select(it)) }
        is WorkoutUiState.Session -> {
            MusicWhileShown(Music.WORKOUT)
            RepSound(s.hud.reps)
            CameraGate { ArWorkoutView(s, viewModel::onEvent) }
        }
        is WorkoutUiState.Saved -> {
            val audio = LocalGameAudio.current
            LaunchedEffect(s) { audio.play(Sfx.LEVEL_UP) }
            SessionSummary(s) { viewModel.onEvent(WorkoutEvent.Done) }
        }
    }
}

/** Plays the Rep sound each time the counted [reps] goes up. */
@Composable
private fun RepSound(reps: Int) {
    val audio = LocalGameAudio.current
    var heard by remember { mutableStateOf(reps) }
    LaunchedEffect(reps) {
        if (reps > heard) audio.play(Sfx.REP_COUNTED)
        heard = reps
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
        Modifier.fillMaxSize().padding(32.dp).testTag("camera_needed"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(
            Icons.Filled.PhotoCamera,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Text("Your camera is your coach", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            "KingMoth watches your form to count only clean reps. Video never leaves your phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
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
