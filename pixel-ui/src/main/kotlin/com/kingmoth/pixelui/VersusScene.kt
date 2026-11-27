package com.kingmoth.pixelui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.kingmoth.core.combat.AttackKind
import com.kingmoth.core.combat.Side
import com.kingmoth.core.config.FightersConfig
import com.kingmoth.core.config.SpecialEffect
import com.kingmoth.core.display.HudLayout
import com.kingmoth.core.display.PixelRect

/**
 * Draws one [VersusFrame] into the 240×180 internal image: Arena, both Fighters, special effects and the
 * Versus_Style HUD. Nothing is filtered, so every pixel stays a hard pixel when the image is scaled up.
 */
class VersusScene(
    private val art: VersusArt,
    private val fighters: FightersConfig,
    airTicks: Int,
) {
    /** The internal image. */
    val image: Bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)

    private val canvas = Canvas(image)
    private var hud = HudLayout.versus(WIDTH, HEIGHT)

    /** The part of the image the screen shows. The HUD is laid out inside it so nothing important is cropped. */
    var viewport: PixelRect = PixelRect(0, 0, WIDTH, HEIGHT)
        set(value) {
            field = value
            hud = HudLayout.versus(value.width, HEIGHT)
        }
    private val poses = mapOf(Side.A to FighterPose(airTicks), Side.B to FighterPose(airTicks))
    private val pixels =
        Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
        }
    private val fill = Paint().apply { isAntiAlias = false }
    private val text =
        Paint().apply {
            isAntiAlias = false
            typeface = Typeface.MONOSPACE
            textSize = TEXT_SIZE
            color = HUD_WHITE
        }
    private val src = Rect()
    private val dst = Rect()

    /** Renders [frame] into [image]. */
    fun draw(frame: VersusFrame) {
        canvas.drawBitmap(art.arena, 0f, 0f, pixels)
        listOf(Side.A to frame.left, Side.B to frame.right).forEach { (side, view) ->
            val won = frame.winner == side || frame.roundWinner == side
            fighter(view, poses.getValue(side).next(view, won, frame.tick) { framesOf(view, it) })
            effect(view)
        }
        drawHud(frame)
    }

    private fun framesOf(
        view: FighterView,
        anim: Anim,
    ) = art.fighters
        .getValue(view.fighterId)
        .strips
        .getValue(anim)
        .frames

    private fun fighter(
        view: FighterView,
        pose: Pose,
    ) {
        val strip =
            art.fighters
                .getValue(view.fighterId)
                .strips
                .getValue(pose.anim)
        val top = FLOOR_Y - FEET_Y - view.height
        cell(strip, pose.frame, view.x - CELL / 2, top, mirrored = !view.facingRight)
    }

    /** The special's effect strip, from its first active tick to the end of the move. */
    private fun effect(view: FighterView) {
        val attack = view.attack ?: return
        val strip = art.fighters.getValue(view.fighterId).effect
        if (attack.kind != AttackKind.COMBO || strip == null || attack.elapsed < attack.startupTicks) return
        val special = fighters.byId.getValue(view.fighterId).special
        val span = (attack.totalTicks - attack.startupTicks).coerceAtLeast(1)
        val progress = attack.elapsed - attack.startupTicks
        val frame = (progress * strip.frames / span).coerceIn(0, strip.frames - 1)
        val dir = if (view.facingRight) 1 else -1
        val travel = if (special.effect == SpecialEffect.Projectile) special.action.reach * progress / span else 0
        val centerX = view.x + dir * (EFFECT_OFFSET + travel)
        val top = FLOOR_Y - FEET_Y - view.height
        cell(strip, frame, centerX - strip.cellWidth / 2, top, mirrored = !view.facingRight)
    }

    private fun cell(
        strip: Strip,
        frame: Int,
        left: Int,
        top: Int,
        mirrored: Boolean,
    ) {
        val width = strip.cellWidth
        src.set(frame * width, 0, (frame + 1) * width, strip.bitmap.height)
        dst.set(left, top, left + width, top + strip.bitmap.height)
        if (mirrored) {
            canvas.save()
            canvas.scale(-1f, 1f, (left + width / 2).toFloat(), 0f)
            canvas.drawBitmap(strip.bitmap, src, dst, pixels)
            canvas.restore()
        } else {
            canvas.drawBitmap(strip.bitmap, src, dst, pixels)
        }
    }

    private fun drawHud(frame: VersusFrame) {
        canvas.save()
        canvas.translate(viewport.left.toFloat(), viewport.top.toFloat())
        portrait(frame.left, hud.portraitA, mirrored = false)
        portrait(frame.right, hud.portraitB, mirrored = true)
        bar(hud.healthBarA, frame.left, fromRight = false)
        bar(hud.healthBarB, frame.right, fromRight = true)
        energy(hud.energyA, frame.left, alignRight = false)
        energy(hud.energyB, frame.right, alignRight = true)
        val center = hud.timer.left + hud.timer.width / 2f
        text.textAlign = Paint.Align.CENTER
        text.color = HUD_WHITE
        val totalRounds = frame.roundsToWin * 2 - 1
        canvas.drawText("${frame.round}/$totalRounds", center, baseline(hud.roundCounter), text)
        canvas.drawText(frame.secondsLeft?.toString() ?: "SD", center, baseline(hud.timer), text)
        banner(frame)
        canvas.restore()
    }

    /** "K.O." or "TIME" across the middle of the Arena while a round break is on. */
    private fun banner(frame: VersusFrame) {
        if (!frame.roundOver && frame.winner == null) return
        val ko = frame.left.health == 0 || frame.right.health == 0
        text.textAlign = Paint.Align.CENTER
        text.textSize = BANNER_SIZE
        text.color = HUD_DARK
        canvas.drawText(if (ko) "K.O." else "TIME", viewport.width / 2f + 1, BANNER_Y + 1, text)
        text.color = HUD_YELLOW
        canvas.drawText(if (ko) "K.O." else "TIME", viewport.width / 2f, BANNER_Y, text)
        text.textSize = TEXT_SIZE
    }

    private fun portrait(
        view: FighterView,
        at: PixelRect,
        mirrored: Boolean,
    ) {
        val bitmap = art.fighters.getValue(view.fighterId).portrait
        src.set(0, 0, bitmap.width, bitmap.height)
        dst.set(at.left, at.top, at.left + at.width, at.top + at.height)
        if (mirrored) {
            canvas.save()
            canvas.scale(-1f, 1f, at.left + at.width / 2f, 0f)
            canvas.drawBitmap(bitmap, src, dst, pixels)
            canvas.restore()
        } else {
            canvas.drawBitmap(bitmap, src, dst, pixels)
        }
    }

    /** A magenta health bar. The right-hand bar drains toward the center, as in the reference games. */
    private fun bar(
        at: PixelRect,
        view: FighterView,
        fromRight: Boolean,
    ) {
        fill.color = HUD_DARK
        canvas.drawRect(rect(at.left, at.top, at.width, at.height), fill)
        val filled = HudLayout.fill(view.health, view.maxHealth, at.width - 2)
        val left = if (fromRight) at.left + 1 + (at.width - 2 - filled) else at.left + 1
        fill.color = HUD_MAGENTA
        canvas.drawRect(rect(left, at.top + 1, filled, at.height - 2), fill)
    }

    /** The Energy_Pool as a whole number. It turns yellow while an action was refused for lack of energy. */
    private fun energy(
        at: PixelRect,
        view: FighterView,
        alignRight: Boolean,
    ) {
        text.color = if (view.insufficientEnergy) HUD_YELLOW else HUD_WHITE
        text.textAlign = if (alignRight) Paint.Align.RIGHT else Paint.Align.LEFT
        val x = if (alignRight) (at.left + at.width).toFloat() else at.left.toFloat()
        canvas.drawText("EN ${view.energy}", x, baseline(at), text)
    }

    companion object {
        /** The internal image size. */
        const val WIDTH = 240
        const val HEIGHT = 180

        /** Where Fighters' feet touch the Arena floor. */
        const val FLOOR_Y = 152
        private const val FEET_Y = 88
        private const val CELL = 96
        private const val EFFECT_OFFSET = 36
        private const val TEXT_SIZE = 8f
        private const val BANNER_SIZE = 24f
        private const val BANNER_Y = 60f

        // The HUD's four colors; with an Arena and two Fighters at 20 each, a screen stays within 64.
        private const val HUD_DARK = 0xFF1A1020.toInt()
        private const val HUD_MAGENTA = 0xFFE0308C.toInt()
        private const val HUD_WHITE = 0xFFF4F0E8.toInt()
        private const val HUD_YELLOW = 0xFFF0C040.toInt()
    }
}

private fun baseline(at: PixelRect) = at.top + at.height - 1f

private fun rect(
    left: Int,
    top: Int,
    width: Int,
    height: Int,
) = Rect(left, top, left + width, top + height)
