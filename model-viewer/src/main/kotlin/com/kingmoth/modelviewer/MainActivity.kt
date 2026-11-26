package com.kingmoth.modelviewer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode as SceneModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader

private const val MODEL = "caterpillar.glb"
private const val MODEL_SIZE_METERS = 1.5f
private const val CAMERA_DISTANCE_METERS = 3f
private const val MAX_FPS = 30

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(surface = Color(0xFF121212))) { Viewer() } }
    }
}

private enum class CaterpillarAnimation(
    val clipName: String,
) {
    IDLE("Idle"),
    CRAWL("Crawl"),
    JUMP("Jump"),
    GROW("Grow"),
    REJUVENATE("Rejuvenate"),
}

private class AnimationPlayer {
    var node: SceneModelNode? = null

    fun play(
        animation: CaterpillarAnimation,
        loop: Boolean,
    ) {
        val modelNode = node ?: return
        CaterpillarAnimation.entries.forEach { modelNode.stopAnimation(it.clipName) }
        modelNode.playAnimation(animation.clipName, speed = 1f, loop = loop)
    }
}

@Composable
private fun Viewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val loadState = rememberModelLoadState(modelLoader, MODEL)
    val cameraNode =
        rememberCameraNode(engine) {
            position = Position(0f, 0f, CAMERA_DISTANCE_METERS)
            lookAt(Position(0f, 0f, 0f))
        }
    val cameraManipulator =
        rememberCameraManipulator(
            orbitHomePosition = Position(0f, 0f, CAMERA_DISTANCE_METERS),
            targetPosition = Position(0f, 0f, 0f),
        )
    val player = remember { AnimationPlayer() }
    var selected by remember { mutableStateOf(CaterpillarAnimation.IDLE) }
    var loop by remember { mutableStateOf(true) }
    var playback by remember { mutableIntStateOf(0) }
    LaunchedEffect(loadState, playback) {
        if (loadState is ModelLoadState.Ready) {
            withFrameNanos { }
            player.play(selected, loop)
        }
    }

    Surface(Modifier.fillMaxSize(), color = Color(0xFF121212)) {
        Box(Modifier.fillMaxSize()) {
            when (loadState) {
                is ModelLoadState.Loading ->
                    Loading(
                        progress = loadState.progress.fraction,
                        modifier = Modifier.align(Alignment.Center),
                    )
                is ModelLoadState.Failed ->
                    Text(
                        text = "Model failed to load: ${loadState.error.message}",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                is ModelLoadState.Ready ->
                    SceneView(
                        modifier = Modifier.fillMaxSize(),
                        engine = engine,
                        modelLoader = modelLoader,
                        cameraNode = cameraNode,
                        cameraManipulator = cameraManipulator,
                        autoCenterContent = false,
                        autoFitContent = false,
                        frameRatePolicy = FrameRatePolicy.OnDemand(maxFps = MAX_FPS),
                    ) {
                        ModelNode(
                            modelInstance = loadState.instance,
                            autoAnimate = false,
                            scaleToUnits = MODEL_SIZE_METERS,
                            centerOrigin = Position(0f, 0f, 0f),
                            apply = { player.node = this },
                        )
                    }
            }
            Controls(
                selected = selected,
                loop = loop,
                onSelect = { selected = it },
                onLoop = { loop = it },
                onPlay = { playback++ },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun Loading(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Loading model…", color = Color.White)
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth(0.7f).padding(top = 12.dp),
        )
    }
}

@Composable
private fun Controls(
    selected: CaterpillarAnimation,
    loop: Boolean,
    onSelect: (CaterpillarAnimation) -> Unit,
    onLoop: (Boolean) -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().background(Color(0xDD121212)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CaterpillarAnimation.entries.forEach { animation ->
                FilterChip(
                    selected = selected == animation,
                    onClick = { onSelect(animation) },
                    label = { Text(animation.clipName) },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Loop", color = Color.White, modifier = Modifier.padding(end = 8.dp))
                Switch(checked = loop, onCheckedChange = onLoop)
            }
            Button(onClick = onPlay) { Text("Play ${selected.clipName}") }
        }
        Text("Drag to rotate • Pinch to zoom", color = Color.LightGray)
    }
}
