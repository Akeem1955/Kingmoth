package com.kingmoth.feature.workout

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kingmoth.core.pose.PoseFrame
import java.util.concurrent.Executors

/**
 * The live camera feed with on-device pose estimation. Frames go straight from CameraX to MediaPipe and are never
 * stored or sent. Switching [front] rebinds the camera; the caller's tracker state is untouched.
 */
@Composable
fun CameraPose(
    front: Boolean,
    onFrame: (PoseFrame) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    DisposableEffect(front) {
        val executor = Executors.newSingleThreadExecutor()
        val estimator =
            PoseEstimator.create(context, onFrame, onError).getOrElse {
                onError("The pose model could not start: ${it.message}")
                null
            }
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val analysis =
                ImageAnalysis
                    .Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
            analysis.setAnalyzer(executor) { image -> image.use { estimator?.detect(it, mirror = front) } }
            val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(owner, selector, preview, analysis)
            }.onFailure { onError("The camera cannot be accessed: ${it.message}") }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            // Ending the session releases the camera so other apps can use it.
            if (providerFuture.isDone) providerFuture.get().unbindAll()
            executor.shutdown()
            estimator?.close()
        }
    }
    AndroidView(factory = { previewView }, modifier = modifier)
}
