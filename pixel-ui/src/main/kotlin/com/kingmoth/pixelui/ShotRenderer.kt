package com.kingmoth.pixelui

import android.graphics.Canvas
import android.graphics.PointF
import com.kingmoth.core.combat.Side

/** Draws one effect cell: the strip, its frame, the cell's top-left and whether it is mirrored. */
internal fun interface CellPainter {
    fun paint(
        canvas: Canvas,
        strip: Strip,
        frame: Int,
        at: PointF,
        mirrored: Boolean,
    )
}

/**
 * Draws projectile specials where the engine says they are. While a shot flies it plays the effect strip's flight
 * frames; when it disappears short of its reach it has struck something, so the strip's last frames play there as
 * the impact. A shot that is dodged keeps flying past.
 */
internal class ShotRenderer(
    private val unit: Float,
    private val floorTop: Float,
) {
    private val impacts = mutableMapOf<Side, Impact>()

    private class Impact(
        val x: Int,
        val facingRight: Boolean,
        var ticksLeft: Int,
    )

    /** Moves impacts on by one tick and starts one for every shot that ended early between [before] and [now]. */
    fun advance(
        before: VersusFrame?,
        now: VersusFrame,
        reachOf: (FighterView) -> Int?,
    ) {
        impacts.values.forEach { it.ticksLeft-- }
        impacts.values.removeAll { it.ticksLeft <= 0 }
        if (before == null) return
        sides(before).zip(sides(now)).forEach { (was, cur) ->
            val (side, old) = was
            val new = cur.second
            val x = old.projectileX ?: return@forEach
            val reach = reachOf(old) ?: return@forEach
            val stopped = new.projectileX == null && old.projectileTravelled < reach - FLIGHT_MARGIN
            if (stopped) impacts[side] = Impact(x, shotFacesRight(old), IMPACT_TICKS)
        }
    }

    /** Draws every flying shot, blended between ticks by [alpha], and every impact. */
    fun draw(
        canvas: Canvas,
        previous: VersusFrame?,
        frame: VersusFrame,
        alpha: Float,
        effect: (FighterView) -> Pair<Strip, Int>?,
        painter: CellPainter,
    ) {
        val before = previous?.let { sides(it).toMap() }
        sides(frame).forEach { (side, view) ->
            val (strip, reach) = effect(view) ?: return@forEach
            val x = view.projectileX
            if (x != null) {
                val prevX = before?.get(side)?.projectileX ?: x
                val drawX = prevX + (x - prevX) * alpha
                val flightFrames = (strip.frames - IMPACT_FRAMES).coerceAtLeast(1)
                val f = (view.projectileTravelled * flightFrames / reach.coerceAtLeast(1)).coerceIn(0, flightFrames - 1)
                paint(canvas, strip, f, drawX, shotFacesRight(view), painter)
            }
            impacts[side]?.let { hit ->
                val progress = IMPACT_TICKS - hit.ticksLeft
                val f = (strip.frames - IMPACT_FRAMES + progress * IMPACT_FRAMES / IMPACT_TICKS).coerceIn(0, strip.frames - 1)
                paint(canvas, strip, f, hit.x.toFloat(), hit.facingRight, painter)
            }
        }
    }

    private fun paint(
        canvas: Canvas,
        strip: Strip,
        frame: Int,
        x: Float,
        facingRight: Boolean,
        painter: CellPainter,
    ) {
        val center = x * unit
        painter.paint(canvas, strip, frame, PointF(center - strip.cellWidth / 2f, floorTop), mirrored = !facingRight)
    }

    // A shot flies the way its owner faced when it launched, which is the side of the owner it is on.
    private fun shotFacesRight(view: FighterView): Boolean = view.projectileX?.let { it >= view.x } ?: view.facingRight

    private fun sides(frame: VersusFrame) = listOf(Side.A to frame.left, Side.B to frame.right)

    private companion object {
        // The effect strip's last frames are the impact burst.
        const val IMPACT_FRAMES = 2
        const val IMPACT_TICKS = 8

        // A shot that vanishes within one tick's flight of its reach simply ran out; it did not hit.
        const val FLIGHT_MARGIN = 14
    }
}
