package com.kingmoth.core.combat

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.ControlAction
import com.kingmoth.core.stats.FighterStats
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe

private val dashGame by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }

/**
 * Unit tests for the general dash (fight-energy-actions-fix spec, tasks 3.5 and 3.6): starting, charging, moving and
 * refusing a dash in the engine, and the double-press gesture that requests it.
 */
class DashTest :
    FunSpec({
        val table = dashGame.combat
        val dash = table.dash
        val engine = CombatEngine(table, dashGame.fighters)
        val start =
            engine.newMatch(
                FighterInit.fresh(FighterStats(100, 0, 0, 0), 300, null),
                FighterInit.fresh(FighterStats(100, 0, 0, 0), 300, null),
            )

        fun a(vararg actions: Action) = mapOf(Side.A to actions.toList())

        /** The states from [from] through a dash in [dir], sending [during] with it and on every tick after. */
        fun dashFrom(
            from: MatchState,
            dir: Dir,
            during: List<Action> = emptyList(),
        ): List<MatchState> =
            (1..dash.durationTicks + 1).runningFold(from) { s, i ->
                engine.step(s, if (i == 1) a(Action.Dash(dir), *during.toTypedArray()) else a(*during.toTypedArray()))
            }

        test("a dash away from the opponent moves the dash distance over the dash duration and costs once") {
            val states = dashFrom(start, Dir.LEFT)
            states[1].events shouldContain CombatEvent.DashStarted(Side.A, Dir.LEFT)
            states.drop(1).forEach { it.a.energy shouldBe start.a.energy - dash.energyCost }
            val moves = states.zipWithNext().map { (b, n) -> n.a.x - b.a.x }
            moves shouldBe (0 until dash.durationTicks).map { -DashArc.step(it, dash) } + 0
            states[dash.durationTicks].a.dash shouldBe null
        }

        test("a dash toward the opponent stops short of it, the same as walking") {
            // Close in until the dash distance would carry A through B.
            val walkTicks = (start.b.x - start.a.x - table.fighterWidth - dash.distance / 2) / table.moveSpeedPerTick
            val near = (1..walkTicks).fold(start) { s, _ -> engine.step(s, a(Action.Move(Dir.RIGHT))) }
            (near.b.x - near.a.x - table.fighterWidth < dash.distance) shouldBe true
            val states = dashFrom(near, Dir.RIGHT)
            states.forEach { (it.b.x - it.a.x >= table.fighterWidth) shouldBe true }
            val maxStep = (0 until dash.durationTicks).maxOf { DashArc.step(it, dash) }
            (states.last().b.x - states.last().a.x - table.fighterWidth < maxStep) shouldBe true
            states.last().b.x shouldBe near.b.x
        }

        test("a dashing Fighter ignores Move, Jump and CrouchStart, and buffers an attack") {
            val withMoves = dashFrom(start, Dir.LEFT, listOf(Action.Move(Dir.RIGHT)))
            val plain = dashFrom(start, Dir.LEFT)
            val dashTicks = dash.durationTicks + 1
            withMoves.take(dashTicks).map { it.a.x } shouldBe plain.take(dashTicks).map { it.a.x }
            val dashing = plain[1]
            engine.step(dashing, a(Action.Jump)).a.airTick shouldBe null
            engine.step(dashing, a(Action.CrouchStart)).a.crouching shouldBe false
            val attacked = engine.step(dashing, a(Action.Attack(AttackKind.PUNCH)))
            attacked.a.bufferedAttack shouldBe AttackKind.PUNCH
            attacked.events shouldNotContain CombatEvent.AttackStarted(Side.A, AttackKind.PUNCH)
            val blocked = engine.step(dashing, a(Action.BlockStart))
            (blocked.a.blocking to blocked.a.energy) shouldBe (false to dashing.a.energy)
        }

        test("a dash without enough energy is refused with the indicator, and a held move still walks") {
            listOf(0, dash.energyCost - 1).forEach { energy ->
                val low = start.copy(a = start.a.copy(energy = energy))
                val after = engine.step(low, a(Action.Dash(Dir.LEFT), Action.Move(Dir.LEFT)))
                withClue("energy $energy, dash cost ${dash.energyCost}") {
                    after.events shouldContain CombatEvent.InsufficientEnergy(Side.A)
                    after.a.energy shouldBe energy
                    after.a.indicatorTicks shouldBe table.insufficientEnergyIndicatorTicks
                    after.a.dash shouldBe null
                    after.a.x shouldBe low.a.x - table.moveSpeedPerTick
                }
            }
        }

        test("a dash while airborne, attacking, blocking, crouching or dashing is refused silently") {
            val busy =
                listOf(
                    Action.Jump,
                    Action.Attack(AttackKind.PUNCH),
                    Action.BlockStart,
                    Action.CrouchStart,
                    Action.Dash(Dir.RIGHT),
                ).map { engine.step(start, a(it)) }
            busy.forEach { before ->
                val after = engine.step(before, a(Action.Dash(Dir.LEFT)))
                withClue("busy: ${before.a}") {
                    val refusalOrStart =
                        after.events.filter { it is CombatEvent.DashStarted || it is CombatEvent.InsufficientEnergy }
                    refusalOrStart shouldBe emptyList()
                    after.a.energy shouldBe before.a.energy
                    after.a.dash?.dir shouldBe before.a.dash?.dir
                }
            }
        }

        test("a double press of the same move control within the window dashes, from the stick or the keyboard") {
            val mapping = InputMapping(dashGame.controls, dash)
            val window = dash.doubleTapWindowTicks.toLong()
            val (first, none) = mapping.movePress(DashGesture.NONE, ControlAction.MOVE_LEFT, 10)
            none shouldBe null
            mapping.movePress(first, ControlAction.MOVE_LEFT, 10 + window).second shouldBe Action.Dash(Dir.LEFT)
            mapping.movePress(first, ControlAction.MOVE_LEFT, 11 + window).second shouldBe null
            mapping.movePress(first, ControlAction.MOVE_RIGHT, 12).second shouldBe null
            // A non-move control leaves the gesture as it was, so it does not break a double press.
            mapping.movePress(first, ControlAction.PUNCH, 11) shouldBe (first to null)
            // The press after a dash starts a new gesture.
            val (afterDash, dashed) = mapping.movePress(first, ControlAction.MOVE_LEFT, 12)
            dashed shouldBe Action.Dash(Dir.LEFT)
            afterDash shouldBe DashGesture.NONE
            mapping.movePress(afterDash, ControlAction.MOVE_LEFT, 13).second shouldBe null
            val keys = dashGame.controls.keyboard.keys
            keys.forEach { key -> mapping.keyboardControl(key) shouldBe dashGame.controls.keyboard.getValue(key) }
            mapping.keyboardControl("NOT_A_KEY") shouldBe null
        }
    })
