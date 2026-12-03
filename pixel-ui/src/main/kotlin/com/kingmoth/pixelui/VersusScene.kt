package com.kingmoth.pixelui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.kingmoth.core.combat.AttackKind
import com.kingmoth.core.combat.MatchOutcome
import com.kingmoth.core.combat.Side
import com.kingmoth.core.config.FightersConfig
import com.kingmoth.core.config.SpecialEffect
import com.kingmoth.core.display.HudLayout

/**
 * Draws the Versus_Style screen at the display's own resolution: the HD Arena scaled to cover the screen, both
 * Fighters and their effects on it, and the HUD on top. [advance] runs once per tick and moves the animations on;
 * [render] can run on every display refresh and only draws.
 */
class VersusScene(
    private val art: VersusArt,
    private val fighters: FightersConfig,
    airTicks: Int,
    worldWidth: Int,
) {
    private val poses = mapOf(Side.A to FighterPose(airTicks), Side.B to FighterPose(airTicks))
    private var current: Pair<VersusFrame, Map<Side, Pose>>? = null
    private var previous: VersusFrame? = null

    /** Arena pixels per engine unit along the floor. */
    private val unit = art.arena.width.toFloat() / worldWidth
    private val image =
        Paint().apply {
            isFilterBitmap = true
            isAntiAlias = true
        }
    private val fill = Paint().apply { isAntiAlias = true }
    private val text =
        Paint().apply {
            isAntiAlias = true
            typeface = Typeface.DEFAULT_BOLD
        }
    private val src = Rect()
    private val dst = RectF()
    private var hud = HdHud(0f, 0f)
    private val shots = ShotRenderer(unit, FLOOR_Y - CELL_FEET_Y)

    /** Moves the animations on to [frame]. Call once per tick. */
    fun advance(frame: VersusFrame) {
        val chosen =
            listOf(Side.A to frame.left, Side.B to frame.right).associate { (side, view) ->
                val won = frame.outcome == MatchOutcome.Won(side) || frame.roundWinner == side
                side to
                    poses
                        .getValue(
                            side,
                        ).next(view, won, frame.tick) {
                            // 0 frames for a fluid-movement strip this Fighter's art does not have.
                            art.fighters
                                .getValue(view.fighterId)
                                .strips[it]
                                ?.frames ?: 0
                        }
            }
        shots.advance(current?.first, frame) { view -> projectileOf(view)?.second }
        previous = current?.first
        current = frame to chosen
    }

    /** The effect strip and reach of [view]'s special when it is a projectile, or null. */
    private fun projectileOf(view: FighterView): Pair<Strip, Int>? {
        val special = fighters.byId.getValue(view.fighterId).special
        val strip = art.fighters.getValue(view.fighterId).effect
        return if (special.effect is SpecialEffect.Projectile && strip != null) strip to special.action.reach else null
    }

    /**
     * Draws the last advanced frame into a [width] by [height] screen canvas. [alpha] (0 to 1) is how far the
     * display is between the previous tick and this one; positions are blended so motion is smooth at any refresh rate.
     */
    fun render(
        canvas: Canvas,
        width: Int,
        height: Int,
        alpha: Float,
    ) {
        val (frame, chosen) = current ?: return
        val scale = maxOf(width.toFloat() / art.arena.width, height.toFloat() / art.arena.height)
        canvas.save()
        canvas.translate((width - art.arena.width * scale) / 2, (height - art.arena.height * scale) / 2)
        canvas.scale(scale, scale)
        canvas.drawBitmap(art.arena, 0f, 0f, image)
        listOf(Side.A to frame.left, Side.B to frame.right).forEach { (side, view) ->
            val at = blended(previous?.let { if (side == Side.A) it.left else it.right }, view, alpha)
            fighter(canvas, view, chosen.getValue(side), at)
            effect(canvas, view, at)
            if (view.insufficientEnergy) noEnergy(canvas, at)
        }
        shots.draw(canvas, previous, frame, alpha, ::projectileOf, ::cell)
        canvas.restore()
        if (hud.width != width.toFloat() ||
            hud.height != height.toFloat()
        ) {
            hud = HdHud(width.toFloat(), height.toFloat())
        }
        drawHud(canvas, frame)
    }

    /** "NO ENERGY" above a Fighter whose action was just refused: it must train to earn more. */
    private fun noEnergy(
        canvas: Canvas,
        at: PointF,
    ) {
        text.textAlign = Paint.Align.CENTER
        text.textSize = WARNING_TEXT
        text.color = HUD_SHADOW
        val y = FLOOR_Y - CELL_FEET_Y - at.y * unit + WARNING_Y
        canvas.drawText("NO ENERGY", at.x * unit + SHADOW_PX, y + SHADOW_PX, text)
        text.color = HUD_YELLOW
        canvas.drawText("NO ENERGY", at.x * unit, y, text)
    }

    private fun fighter(
        canvas: Canvas,
        view: FighterView,
        pose: Pose,
        at: PointF,
    ) {
        val strip =
            art.fighters
                .getValue(view.fighterId)
                .strips
                .getValue(pose.anim)
        val left = at.x * unit - CELL_CENTER_X
        val top = FLOOR_Y - CELL_FEET_Y - at.y * unit
        cell(canvas, strip, pose.frame, PointF(left, top), mirrored = !view.facingRight)
    }

    /** The special's effect strip, from its first active tick to the end of the move. */
    private fun effect(
        canvas: Canvas,
        view: FighterView,
        at: PointF,
    ) {
        val attack = view.attack ?: return
        val strip = art.fighters.getValue(view.fighterId).effect
        if (attack.kind != AttackKind.COMBO || strip == null || attack.elapsed < attack.startupTicks) return
        // A projectile is drawn where it actually flies, by the shot renderer.
        if (projectileOf(view) != null) return
        val span = (attack.totalTicks - attack.startupTicks).coerceAtLeast(1)
        val progress = attack.elapsed - attack.startupTicks
        val frame = (progress * strip.frames / span).coerceIn(0, strip.frames - 1)
        val dir = if (view.facingRight) 1 else -1
        val centerX = at.x * unit + dir * EFFECT_OFFSET
        val top = FLOOR_Y - CELL_FEET_Y - at.y * unit
        cell(canvas, strip, frame, PointF(centerX - strip.cellWidth / 2f, top), mirrored = !view.facingRight)
    }

    private fun cell(
        canvas: Canvas,
        strip: Strip,
        frame: Int,
        at: PointF,
        mirrored: Boolean,
    ) {
        val left = at.x
        val top = at.y
        val width = strip.cellWidth
        src.set(frame * width, 0, (frame + 1) * width, strip.bitmap.height)
        dst.set(left, top, left + width, top + strip.bitmap.height)
        if (mirrored) {
            canvas.save()
            canvas.scale(-1f, 1f, left + width / 2f, 0f)
            canvas.drawBitmap(strip.bitmap, src, dst, image)
            canvas.restore()
        } else {
            canvas.drawBitmap(strip.bitmap, src, dst, image)
        }
    }

    private fun drawHud(
        canvas: Canvas,
        frame: VersusFrame,
    ) {
        val h = hud
        portrait(canvas, frame.left, h.portraitLeft, mirrored = false)
        portrait(canvas, frame.right, h.portraitRight, mirrored = true)
        bar(canvas, h.barLeft, frame.left, fromRight = false)
        bar(canvas, h.barRight, frame.right, fromRight = true)
        text.textSize = h.small
        text.color = if (frame.left.insufficientEnergy) HUD_YELLOW else HUD_WHITE
        text.textAlign = Paint.Align.LEFT
        canvas.drawText("ENERGY ${frame.left.energy}", h.barLeft.left, h.energyBaseline, text)
        text.color = if (frame.right.insufficientEnergy) HUD_YELLOW else HUD_WHITE
        text.textAlign = Paint.Align.RIGHT
        canvas.drawText("ENERGY ${frame.right.energy}", h.barRight.right, h.energyBaseline, text)
        text.textAlign = Paint.Align.CENTER
        text.color = HUD_WHITE
        text.textSize = h.large
        canvas.drawText(frame.secondsLeft?.toString() ?: "SD", h.width / 2, h.timerBaseline, text)
        text.textSize = h.small
        canvas.drawText("ROUND ${frame.round}/${frame.roundsToWin * 2 - 1}", h.width / 2, h.roundBaseline, text)
        banner(canvas, frame)
    }

    /**
     * "K.O." or "TIME" across the middle of the screen during a round break and after a won Match, or "DRAW" after
     * a drawn Match.
     */
    private fun banner(
        canvas: Canvas,
        frame: VersusFrame,
    ) {
        val label = bannerLabel(frame) ?: return
        text.textAlign = Paint.Align.CENTER
        text.textSize = hud.banner
        text.color = HUD_SHADOW
        canvas.drawText(label, hud.width / 2 + hud.shadow, hud.height * BANNER_Y + hud.shadow, text)
        text.color = HUD_YELLOW
        canvas.drawText(label, hud.width / 2, hud.height * BANNER_Y, text)
    }

    private fun portrait(
        canvas: Canvas,
        view: FighterView,
        at: RectF,
        mirrored: Boolean,
    ) {
        val bitmap = art.fighters.getValue(view.fighterId).portrait
        src.set(0, 0, bitmap.width, bitmap.height)
        fill.color = HUD_PANEL
        canvas.drawRoundRect(at, hud.corner, hud.corner, fill)
        if (mirrored) {
            canvas.save()
            canvas.scale(-1f, 1f, at.centerX(), 0f)
            canvas.drawBitmap(bitmap, src, at, image)
            canvas.restore()
        } else {
            canvas.drawBitmap(bitmap, src, at, image)
        }
    }

    /** A magenta health bar. The right-hand bar drains toward the center, as in the reference games. */
    private fun bar(
        canvas: Canvas,
        at: RectF,
        view: FighterView,
        fromRight: Boolean,
    ) {
        fill.color = HUD_PANEL
        canvas.drawRoundRect(at, hud.corner, hud.corner, fill)
        val inner = at.width() - 2 * hud.inset
        val filled = HudLayout.fill(view.health, view.maxHealth, inner.toInt()).toFloat()
        val left = if (fromRight) at.right - hud.inset - filled else at.left + hud.inset
        fill.color = HUD_MAGENTA
        canvas.drawRoundRect(
            left,
            at.top + hud.inset,
            left + filled,
            at.bottom - hud.inset,
            hud.corner,
            hud.corner,
            fill,
        )
    }

    private companion object {
        /** Where Fighters' feet touch the HD Arena floor, in Arena pixels. */
        const val FLOOR_Y = 900f

        /** Fighter cells are 512 px with the feet at y 470 and the body centered at x 256. */
        const val CELL_FEET_Y = 470f
        const val CELL_CENTER_X = 256f
        const val EFFECT_OFFSET = 120f
        const val WARNING_TEXT = 46f
        const val WARNING_Y = 40f
        const val SHADOW_PX = 3f
        const val BANNER_Y = 0.42f
        const val HUD_PANEL = 0xB0140A18.toInt()
        const val HUD_MAGENTA = 0xFFE0308C.toInt()
        const val HUD_WHITE = 0xFFF4F0E8.toInt()
        const val HUD_YELLOW = 0xFFF0C040.toInt()
        const val HUD_SHADOW = 0xC0000000.toInt()
    }
}

/**
 * Where a Fighter is drawn: its floor position and height in engine units, blended from [before] (the previous
 * tick) toward [view] by [alpha]. A round reset moves Fighters far in one tick; that jump is shown as it is.
 */
private fun blended(
    before: FighterView?,
    view: FighterView,
    alpha: Float,
): PointF {
    if (before == null || kotlin.math.abs(before.x - view.x) > SNAP_UNITS) {
        return PointF(view.x.toFloat(), view.height.toFloat())
    }
    return PointF(before.x + (view.x - before.x) * alpha, before.height + (view.height - before.height) * alpha)
}

private const val SNAP_UNITS = 20

/** The banner text for [frame], or null while a round is being fought. */
private fun bannerLabel(frame: VersusFrame): String? {
    val roundEnd = if (frame.left.health == 0 || frame.right.health == 0) "K.O." else "TIME"
    return when (frame.outcome) {
        MatchOutcome.Draw -> "DRAW"
        is MatchOutcome.Won -> roundEnd
        null -> roundEnd.takeIf { frame.roundOver }
    }
}

/** HUD geometry in screen pixels for a [width] by [height] screen, all proportional to the height. */
private class HdHud(
    val width: Float,
    val height: Float,
) {
    val margin = height * MARGIN
    val portraitSize = height * PORTRAIT
    val corner = height * CORNER
    val inset = height * INSET
    val small = height * SMALL_TEXT
    val large = height * LARGE_TEXT
    val banner = height * BANNER_TEXT
    val shadow = height * SHADOW
    private val center = width * CENTER
    private val barHeight = height * BAR
    private val barLeftX = margin * 2 + portraitSize
    private val barWidth = width / 2 - center / 2 - barLeftX - margin
    val portraitLeft = RectF(margin, margin, margin + portraitSize, margin + portraitSize)
    val portraitRight = RectF(width - margin - portraitSize, margin, width - margin, margin + portraitSize)
    val barLeft = RectF(barLeftX, margin, barLeftX + barWidth, margin + barHeight)
    val barRight = RectF(width - barLeftX - barWidth, margin, width - barLeftX, margin + barHeight)
    val energyBaseline = margin + barHeight + small * ENERGY_GAP
    val timerBaseline = margin + large * TIMER_DROP
    val roundBaseline = timerBaseline + small * ROUND_GAP

    // Every HUD size is a fraction of the screen height, so the HUD looks the same on any phone.
    private companion object {
        const val MARGIN = 0.03f
        const val PORTRAIT = 0.15f
        const val CORNER = 0.012f
        const val INSET = 0.006f
        const val SMALL_TEXT = 0.035f
        const val LARGE_TEXT = 0.075f
        const val BANNER_TEXT = 0.18f
        const val SHADOW = 0.006f
        const val CENTER = 0.1f
        const val BAR = 0.045f
        const val ENERGY_GAP = 1.3f
        const val TIMER_DROP = 0.85f
        const val ROUND_GAP = 1.2f
    }
}
