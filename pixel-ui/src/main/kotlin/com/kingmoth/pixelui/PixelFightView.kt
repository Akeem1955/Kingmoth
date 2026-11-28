package com.kingmoth.pixelui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.kingmoth.core.combat.Action
import com.kingmoth.core.combat.Side
import com.kingmoth.core.display.PixelRect

/** Advances a Match by one tick with the local player's inputs and returns what to draw. */
fun interface FightDriver {
    /** Steps once. */
    fun tick(player: List<Action>): VersusFrame
}

/**
 * The fight renderer: a SurfaceView that steps the Match at a fixed [ticksPerSecond] and draws the HD scene at the
 * display's own resolution on every refresh, with the touch controls on top.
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
    private var running = false
    private var lastNanos = 0L
    private var pending = 0L
    private var started = false
    private var ended = false
    private var surfaceWidth = 0
    private var surfaceHeight = 0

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
        surfaceWidth = width
        surfaceHeight = height
        controls.layout(width, height, PixelRect(0, 0, width, height))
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
        if (!started) pending = tickNanos
        while (pending >= tickNanos) {
            pending -= tickNanos
            val next = driver.tick(controls.drain())
            // Animation state moves once per tick; refreshes in between redraw the same poses.
            scene.advance(next)
            started = true
            next.winner?.takeIf { !ended }?.let {
                ended = true
                onMatchEnd(it)
            }
        }
        if (started) present()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun present() {
        val canvas = holder.lockHardwareCanvas() ?: return
        try {
            canvas.drawColor(Color.BLACK)
            scene.render(canvas, surfaceWidth, surfaceHeight, (pending.toFloat() / tickNanos).coerceIn(0f, 1f))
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
