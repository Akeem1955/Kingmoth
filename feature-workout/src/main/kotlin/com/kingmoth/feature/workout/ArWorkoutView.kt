package com.kingmoth.feature.workout

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kingmoth.core.model.ExerciseKind
import com.kingmoth.core.pose.Pose

/** MediaPipe Pose Landmarker indices of the joints the skeleton draws. */
private object Joint {
    const val L_SHOULDER = 11
    const val R_SHOULDER = 12
    const val L_ELBOW = 13
    const val R_ELBOW = 14
    const val L_WRIST = 15
    const val R_WRIST = 16
    const val L_HIP = 23
    const val R_HIP = 24
    const val L_KNEE = 25
    const val R_KNEE = 26
    const val L_ANKLE = 27
    const val R_ANKLE = 28
}

/** Skeleton lines between joints. */
private val BONES =
    with(Joint) {
        listOf(
            L_SHOULDER to R_SHOULDER,
            L_SHOULDER to L_ELBOW,
            L_ELBOW to L_WRIST,
            R_SHOULDER to R_ELBOW,
            R_ELBOW to R_WRIST,
            L_SHOULDER to L_HIP,
            R_SHOULDER to R_HIP,
            L_HIP to R_HIP,
            L_HIP to L_KNEE,
            L_KNEE to L_ANKLE,
            R_HIP to R_KNEE,
            R_KNEE to R_ANKLE,
        )
    }
private const val MIN_DRAW_VISIBILITY = 0.5
private const val BONE_WIDTH = 6f
private const val JOINT_RADIUS = 8f
private val WARNING = Color.Yellow
private val ERROR = Color.Red

/** The AR_Workout_View: camera feed, keypoint overlay, 3D caterpillar and workout HUD. */
@Composable
fun ArWorkoutView(
    session: WorkoutUiState.Session,
    onEvent: (WorkoutEvent) -> Unit,
) {
    var caterpillar by remember { mutableStateOf<CaterpillarStatus>(CaterpillarStatus.Loading) }
    val hud = session.hud
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val aspect = constraints.maxWidth.toFloat() / constraints.maxHeight.coerceAtLeast(1)
        CameraPose(
            front = session.frontCamera,
            onFrame = { onEvent(WorkoutEvent.Frame(it)) },
            onError = { onEvent(WorkoutEvent.CameraFailed(it)) },
            modifier = Modifier.fillMaxSize(),
        )
        hud.pose?.let { Skeleton(it, Modifier.fillMaxSize()) }
        CaterpillarOverlay(
            placement = CaterpillarPlacement(hud.anchor, hud.caterpillarScale, hud.growPulse, aspect),
            onStatus = { caterpillar = it },
            modifier = Modifier.fillMaxSize(),
        )
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(session.rule.displayName, style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text(
                "${hud.reps} reps",
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                modifier = Modifier.testTag("reps"),
            )
            if (session.exercise.kind == ExerciseKind.HOLD) Text("Hold ${hud.holdSeconds} s", color = Color.White)
            hud.notice?.let { Text(it.text, color = WARNING, modifier = Modifier.testTag("notice")) }
            if (hud.promptReposition) Text("Move so your whole body is in view", color = WARNING)
            if (hud.bodyLost) Text("You are not detected. Counting is paused.", color = WARNING)
            session.cameraError?.let {
                Text(
                    it,
                    color = ERROR,
                    modifier = Modifier.testTag("camera_error"),
                )
            }
            (caterpillar as? CaterpillarStatus.Unavailable)?.let {
                Text(
                    "3D caterpillar unavailable",
                    color = Color.LightGray,
                    modifier = Modifier.testTag("caterpillar_unavailable"),
                )
            }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = { onEvent(WorkoutEvent.SwitchCamera) },
            ) { Text("Switch camera", color = Color.White) }
            Button(onClick = { onEvent(WorkoutEvent.End) }, modifier = Modifier.testTag("end")) { Text("End workout") }
        }
    }
}

/** Draws the tracked person's keypoints and bones over the preview. */
@Composable
private fun Skeleton(
    pose: Pose,
    modifier: Modifier,
) {
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            fun at(i: Int) = Offset((pose.image[i].x * size.width).toFloat(), (pose.image[i].y * size.height).toFloat())

            fun visible(i: Int) = pose.image[i].visibility >= MIN_DRAW_VISIBILITY
            BONES
                .filter { (a, b) ->
                    visible(a) && visible(b)
                }.forEach { (a, b) ->
                    drawLine(Color.Cyan, at(a), at(b), strokeWidth = BONE_WIDTH)
                }
            pose.image.indices
                .filter(::visible)
                .forEach { drawCircle(Color.White, radius = JOINT_RADIUS, center = at(it)) }
        }
    }
}
