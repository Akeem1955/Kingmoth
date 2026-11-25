package com.kingmoth.feature.workout

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import com.kingmoth.core.pose.Landmark
import com.kingmoth.core.pose.Pose
import com.kingmoth.core.pose.PoseFrame
import com.google.mediapipe.tasks.components.containers.Landmark as MpLandmark

/** Why the pose model could not start. */
sealed interface PoseStartError {
    /** Neither the GPU nor the CPU delegate could load the model. */
    data class ModelFailed(
        val message: String,
    ) : PoseStartError
}

/**
 * MediaPipe Pose Landmarker in live-stream mode, on this device only. Frames never leave the process. The GPU
 * delegate is tried first and the CPU delegate is the documented fallback.
 */
class PoseEstimator private constructor(
    private val landmarker: PoseLandmarker,
    val delegate: Delegate,
) {
    /** Sends one camera frame. The result arrives on the callback given to [create]. */
    fun detect(
        image: ImageProxy,
        mirror: Boolean,
    ) {
        val bitmap = upright(image, mirror)
        landmarker.detectAsync(BitmapImageBuilder(bitmap).build(), image.imageInfo.timestamp / NANOS_PER_MS)
    }

    /** Releases the model. */
    fun close() = landmarker.close()

    private fun upright(
        image: ImageProxy,
        mirror: Boolean,
    ): Bitmap {
        val source = image.toBitmap()
        val matrix =
            Matrix().apply {
                postRotate(image.imageInfo.rotationDegrees.toFloat())
                // The front preview is mirrored, so the landmarks are mirrored too
                // and line up with what the player sees.
                if (mirror) postScale(-1f, 1f)
            }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    companion object {
        private const val MODEL = "pose_landmarker_lite.task"
        private const val MAX_POSES = 2
        private const val NANOS_PER_MS = 1_000_000L

        /** Loads the model, trying the GPU delegate and then the CPU delegate. */
        fun create(
            context: Context,
            onFrame: (PoseFrame) -> Unit,
            onError: (String) -> Unit,
        ): Result<PoseEstimator> {
            var lastError: Throwable? = null
            for (delegate in listOf(Delegate.GPU, Delegate.CPU)) {
                val built =
                    runCatching {
                        val options =
                            PoseLandmarker.PoseLandmarkerOptions
                                .builder()
                                .setBaseOptions(
                                    BaseOptions
                                        .builder()
                                        .setModelAssetPath(MODEL)
                                        .setDelegate(delegate)
                                        .build(),
                                ).setRunningMode(RunningMode.LIVE_STREAM)
                                .setNumPoses(MAX_POSES)
                                .setResultListener { result: PoseLandmarkerResult, _ -> onFrame(toFrame(result)) }
                                .setErrorListener { e -> onError(e.message ?: "pose estimation failed") }
                                .build()
                        PoseEstimator(PoseLandmarker.createFromOptions(context, options), delegate)
                    }
                built.onSuccess { return Result.success(it) }
                lastError = built.exceptionOrNull()
            }
            return Result.failure(checkNotNull(lastError))
        }

        /** Converts a MediaPipe result into the core types the FormVerifier reads. */
        fun toFrame(result: PoseLandmarkerResult): PoseFrame {
            val images = result.landmarks()
            val worlds = result.worldLandmarks()
            val poses =
                images.indices.mapNotNull { i ->
                    val image = images[i].map(::fromNormalized)
                    val world = worlds.getOrNull(i)?.map(::fromWorld)
                    if (world != null &&
                        image.size == Pose.LANDMARK_COUNT &&
                        world.size == Pose.LANDMARK_COUNT
                    ) {
                        Pose(image, world)
                    } else {
                        null
                    }
                }
            return PoseFrame(result.timestampMs(), poses)
        }

        private fun fromNormalized(l: NormalizedLandmark) =
            Landmark(l.x().toDouble(), l.y().toDouble(), l.z().toDouble(), l.visibility().orElse(0f).toDouble())

        private fun fromWorld(l: MpLandmark) =
            Landmark(l.x().toDouble(), l.y().toDouble(), l.z().toDouble(), l.visibility().orElse(0f).toDouble())
    }
}
