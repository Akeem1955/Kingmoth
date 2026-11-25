package com.kingmoth.feature.workout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.kingmoth.core.pose.ScreenPoint
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader
import kotlinx.coroutines.delay
import kotlin.math.tan

private const val MODEL = "models/caterpillar.glb"
private const val DEPTH_M = 1.5f
private const val VERTICAL_FOV_DEG = 46.4
private const val GROW_MS = 1_000L
private const val MAX_FPS = 30

/**
 * The SceneView_Overlay: a transparent 3D layer over the camera preview that draws the Caterpillar_Model beside
 * the player. It uses the plain 3D SceneView, never ARSceneView, because ARCore would take over the camera.
 */
@Composable
fun CaterpillarOverlay(
    placement: CaterpillarPlacement,
    onStatus: (CaterpillarStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val cameraNode =
        rememberCameraNode(engine) {
            position = Position(0f, 0f, 0f)
            lookAt(Position(0f, 0f, -1f))
        }
    var growing by remember { mutableStateOf(false) }
    LaunchedEffect(placement.growPulse) {
        if (placement.growPulse > 0) {
            growing = true
            delay(GROW_MS)
            growing = false
        }
    }
    when (val load = rememberModelLoadState(modelLoader, MODEL)) {
        is ModelLoadState.Loading -> LaunchedEffect(Unit) { onStatus(CaterpillarStatus.Loading) }
        is ModelLoadState.Failed ->
            LaunchedEffect(load) {
                onStatus(
                    CaterpillarStatus.Unavailable(
                        load.error.message ?: "model failed to load",
                    ),
                )
            }
        is ModelLoadState.Ready -> {
            LaunchedEffect(Unit) { onStatus(CaterpillarStatus.Ready) }
            SceneView(
                modifier = modifier,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                engine = engine,
                modelLoader = modelLoader,
                cameraNode = cameraNode,
                cameraManipulator = null,
                autoCenterContent = false,
                frameRatePolicy = FrameRatePolicy.OnDemand(maxFps = MAX_FPS),
            ) {
                val anchor = placement.anchor
                if (anchor != null) {
                    // scaleToUnits is read only when a node is created, so a new size gets a new node.
                    key(placement.scale) {
                        ModelNode(
                            modelInstance = load.instance,
                            autoAnimate = false,
                            animationName = if (growing) "Grow" else "Idle",
                            animationLoop = !growing,
                            scaleToUnits = placement.scale,
                            centerOrigin = Position(0f, -1f, 0f),
                            position = worldPosition(anchor, placement.aspect),
                        )
                    }
                }
            }
        }
    }
}

/** Where a normalized screen point lands at the overlay depth, for a camera at the origin looking down -Z. */
internal fun worldPosition(
    point: ScreenPoint,
    aspect: Float,
): Position {
    val halfHeight = DEPTH_M * tan(Math.toRadians(VERTICAL_FOV_DEG / 2)).toFloat()
    val halfWidth = halfHeight * aspect
    val x = ((point.x * 2 - 1) * halfWidth).toFloat()
    val y = ((1 - point.y * 2) * halfHeight).toFloat()
    return Position(x, y, -DEPTH_M)
}
