package com.kingmoth.pixelui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.kingmoth.core.combat.Action
import com.kingmoth.core.combat.Side
import com.kingmoth.core.display.PixelLayout
import com.kingmoth.core.display.PixelScaler

/** Advances a Match by one tick with the local player's inputs and returns what to draw. */
fun interface FightDriver {
    /** Steps once. */
    fun tick(player: List<Action>): VersusFrame
}

/**
 * The PixelRenderer: a SurfaceView that steps the Match at a fixed [ticksPerSecond] and draws the 240×180 image
 * with whole-number nearest-neighbor scaling, centered with black bars, and the touch controls in the bars.
 */
@SuppressLint("ViewConstructor")
class PixelFightView(
    context: Context,
    private val scene: VersusScene,
    private val driver: FightDriver,
    private val controls: VersusControls,
    ticksPerSecond: Int,
    private val onMatchEnd: (Side) -> Unit,
) : SurfaceView(context),
    SurfaceHolder.Callback,
    Choreographer.FrameCallback {
    private val tickNanos = NANOS_PER_SECOND / ticksPerSecond
    private val pixels =
        Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
        }
    private val src = Rect(0, 0, VersusScene.WIDTH, VersusScene.HEIGHT)
    private val dst = Rect()
    private var layout: PixelLayout? = null
    private var running = false
    private var lastNanos = 0L
    private var pending = 0L
    private var frame: VersusFrame? = null
    private var ended = false

    init {
        holder.addCallback(this)
        isFocusable = true
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(
        holder: SurfaceHolder,
        format: Int,
        width: Int,
        height: Int,
    ) {
        val l = PixelScaler.layout(width, height, VersusScene.WIDTH, VersusScene.HEIGHT)
        layout = l
        dst.set(l.image.left, l.image.top, l.image.left + l.image.width, l.image.top + l.image.height)
        controls.layout(width, height, l.image)
        if (!running) {
            running = true
            lastNanos = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (lastNanos != 0L) pending += (frameTimeNanos - lastNanos).coerceAtMost(MAX_CATCH_UP_NANOS)
        lastNanos = frameTimeNanos
        if (frame == null) pending = tickNanos
        var stepped = false
        while (pending >= tickNanos) {
            pending -= tickNanos
            val next = driver.tick(controls.drain())
            frame = next
            stepped = true
            next.winner?.takeIf { !ended }?.let {
                ended = true
                onMatchEnd(it)
            }
        }
        // The scene advances animation state, so it is drawn once per tick; vsyncs in between reuse the image.
        frame?.takeIf { stepped }?.let { scene.draw(it) }
        if (frame != null) present()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun present() {
        val canvas = holder.lockHardwareCanvas() ?: return
        try {
            canvas.drawColor(Color.BLACK)
            canvas.drawBitmap(scene.image, src, dst, pixels)
            controls.draw(canvas)
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (controls.onTouch(event)) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        return true
    }

    private companion object {
        const val NANOS_PER_SECOND = 1_000_000_000L

        // After a pause, skip ahead rather than replaying many ticks at once.
        const val MAX_CATCH_UP_NANOS = 250_000_000L
    }
}
