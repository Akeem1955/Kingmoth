package com.kingmoth.core.combat

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.stats.FighterStats
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.of
import io.kotest.property.checkAll

private val gameConfig by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }
private val table: CombatTable by lazy { gameConfig.combat }
private val fighters by lazy { gameConfig.fighters }
private val config = PropTestConfig(iterations = 150)

private val actionArb: Arb<Action> =
    Arb.choice(
        Arb.enum<Dir>().map { Action.Move(it) },
        Arb.enum<AttackKind>().map { Action.Attack(it) },
        Arb.constant(Action.BlockStart),
        Arb.constant(Action.BlockEnd),
        Arb.constant(Action.Jump),
        Arb.constant(Action.CrouchStart),
        Arb.constant(Action.CrouchEnd),
    )

private val tickInputs: Arb<Map<Side, List<Action>>> =
    arbitrary {
        mapOf(
            Side.A to Arb.list(actionArb, 0..2).bind(),
            Side.B to Arb.list(actionArb, 0..2).bind(),
        )
    }

private val fighterArb: Arb<FighterInit> =
    arbitrary {
        val stats = FighterStats(Arb.int(1..200).bind(), Arb.int(0..20).bind(), Arb.int(0..50).bind(), 0)
        val fighterId = Arb.choice(Arb.constant(null), Arb.of(fighters.fighters.map { it.id })).bind()
        FighterInit.fresh(stats, Arb.int(0..600).bind(), fighterId)
    }

private fun simulate(
    start: MatchState,
    ticks: List<Map<Side, List<Action>>>,
): List<MatchState> {
    val engine = CombatEngine(table, fighters)
    return ticks.runningFold(start) { state, input -> engine.step(state, input) }
}

class CombatPropertyTest :
    FunSpec({
        // Feature: kingmoth, Property 17: Movement stays inside the Arena
        test("Property 17: positions stay inside the Arena, and a free move changes x by the move speed") {
            checkAll(config, fighterArb, fighterArb, Arb.list(Arb.enum<Dir>(), 1..300)) { a, b, moves ->
                val engine = CombatEngine(table, fighters)
                var state = engine.newMatch(a, b)
                moves.forEach { dir ->
                    val before = state.a.x
                    state = engine.step(state, mapOf(Side.A to listOf(Action.Move(dir))))
                    (state.a.x in 0..table.arenaWidth && state.b.x in 0..table.arenaWidth) shouldBe true
                    val delta = state.a.x - before
                    val free =
                        (before + dir.sign * table.moveSpeedPerTick) in 0..table.arenaWidth &&
                            kotlin.math.abs(state.b.x - (before + dir.sign * table.moveSpeedPerTick)) >=
                            table.fighterWidth
                    if (state.phase == MatchPhase.ROUND && free && state.round == 1) {
                        delta shouldBe dir.sign * table.moveSpeedPerTick
                    }
                }
            }
        }

        // Feature: kingmoth, Property 18: Damage formula
        test("Property 18: damage is max(1, reduced - armor), reduced by the block percentage first") {
            checkAll(
                config,
                Arb.int(1..500),
                Arb.int(0..100),
                Arb.boolean(),
                Arb.int(0..100),
            ) { base, armor, blocking, pct ->
                val reduced = if (blocking) -Math.floorDiv(-base * (100 - pct), 100) else base
                Damage.dealt(base, armor, blocking, pct) shouldBe maxOf(1, reduced - armor)
            }
        }

        // Feature: kingmoth, Property 22: Energy accounting
        test("Property 22: attacks need their full cost, cost it once, and nothing is allowed at zero energy") {
            checkAll(config, Arb.int(0..30), Arb.enum<AttackKind>()) { pool, kind ->
                val engine = CombatEngine(table, fighters)
                val stats = FighterStats(100, 0, 0, 0)
                val state = engine.newMatch(FighterInit.fresh(stats, pool, null), FighterInit.fresh(stats, 100, null))
                // Judged against the round energy the Fighter holds, which round 1 opens with, not the whole pool.
                val energy = state.a.energy
                val after = engine.step(state, mapOf(Side.A to listOf(Action.Attack(kind))))
                val cost = kind.def(table).energyCost
                if (energy >= cost && energy > 0) {
                    after.a.energy shouldBe energy - cost
                    after.events.contains(CombatEvent.AttackStarted(Side.A, kind)) shouldBe true
                } else {
                    after.a.energy shouldBe energy
                    after.events.contains(CombatEvent.InsufficientEnergy(Side.A)) shouldBe true
                }
                // Holding the button for the whole attack never charges twice.
                val held = (1..40).fold(after) { s, _ -> engine.step(s, mapOf(Side.A to listOf(Action.Attack(kind)))) }
                val charges =
                    if (energy >= cost &&
                        energy > 0
                    ) {
                        (energy - held.a.energy) % cost == 0
                    } else {
                        held.a.energy == energy
                    }
                charges shouldBe true
            }
            val engine = CombatEngine(table, fighters)
            val zero =
                engine.newMatch(
                    FighterInit.fresh(FighterStats(100, 0, 0, 0), 0, null),
                    FighterInit.fresh(FighterStats(100, 0, 0, 0), 0, null),
                )
            val moved = engine.step(zero, mapOf(Side.A to listOf(Action.Move(Dir.LEFT), Action.BlockStart)))
            moved.a.x shouldBe zero.a.x - table.moveSpeedPerTick
            moved.a.blocking shouldBe false
        }

        // Feature: kingmoth, Property 23: Energy bounds and result
        test("Property 23: energy and the remaining pool stay within 0..start, and the result reports the pool") {
            checkAll(config, fighterArb, fighterArb, Arb.list(tickInputs, 1..400)) { a, b, ticks ->
                val states = simulate(CombatEngine(table, fighters).newMatch(a, b), ticks)
                states.forEach { s ->
                    (s.a.energy in 0..a.energy && s.b.energy in 0..b.energy) shouldBe true
                    (s.a.remainingPool in 0..a.energy && s.b.remainingPool in 0..b.energy) shouldBe true
                }
                states.last().result?.let { result ->
                    result.remainingEnergyA shouldBe states.last().a.remainingPool
                    result.remainingEnergyB shouldBe states.last().b.remainingPool
                }
            }
        }

        // Feature: kingmoth, Property 19: Round outcome
        test("Property 19: KO awards the round, time-up goes to the higher health, a tie starts sudden death") {
            checkAll(config, Arb.int(1..200), Arb.int(1..200)) { healthA, healthB ->
                val engine = CombatEngine(table, fighters)
                val stats = { h: Int -> FighterInit.fresh(FighterStats(h, 0, 0, 0), 0, null) }
                var state = engine.newMatch(stats(healthA), stats(healthB))
                val roundTicks = table.roundSeconds * table.ticksPerSecond
                repeat(roundTicks) { state = engine.step(state, emptyMap()) }
                val ended = state.events.filterIsInstance<CombatEvent.RoundEnded>().single()
                when {
                    healthA > healthB -> ended.winner shouldBe Side.A
                    healthB > healthA -> ended.winner shouldBe Side.B
                    else -> {
                        ended.winner shouldBe null
                        state.phase shouldBe MatchPhase.ROUND_BREAK
                        repeat(table.roundBreakTicks) { state = engine.step(state, emptyMap()) }
                        state.phase shouldBe MatchPhase.SUDDEN_DEATH
                        state.roundTicksLeft shouldBe null
                    }
                }
            }
        }

        // Feature: kingmoth, Property 20: Match ends at rounds-to-win
        test("Property 20: the Match ends exactly when a Fighter first reaches roundsToWin") {
            checkAll(config, fighterArb, fighterArb, Arb.list(tickInputs, 1..2000)) { a, b, ticks ->
                val states = simulate(CombatEngine(table, fighters).newMatch(a, b), ticks)
                val endIndex = states.indexOfFirst { it.phase == MatchPhase.MATCH_END }
                if (endIndex >= 0) {
                    val end = states[endIndex]
                    val result = checkNotNull(end.result)
                    when (val outcome = result.outcome) {
                        is MatchOutcome.Won -> {
                            maxOf(result.roundWinsA, result.roundWinsB) shouldBe table.roundsToWin
                            val winnerWins = if (outcome.side == Side.A) result.roundWinsA else result.roundWinsB
                            winnerWins shouldBe table.roundsToWin
                            states[endIndex - 1].let { maxOf(it.roundWinsA, it.roundWinsB) } shouldBe
                                table.roundsToWin - 1
                        }
                        // A stuck sudden death can end the Match as a draw before anyone reaches roundsToWin.
                        MatchOutcome.Draw -> {
                            val before = states[endIndex - 1]
                            before.phase shouldBe MatchPhase.SUDDEN_DEATH
                            (result.roundWinsA to result.roundWinsB) shouldBe (before.roundWinsA to before.roundWinsB)
                            (maxOf(result.roundWinsA, result.roundWinsB) < table.roundsToWin) shouldBe true
                        }
                    }
                    states.drop(endIndex).all { it.phase == MatchPhase.MATCH_END } shouldBe true
                } else {
                    states.all { maxOf(it.roundWinsA, it.roundWinsB) < table.roundsToWin } shouldBe true
                }
            }
        }

        test("the same inputs always produce the same Match") {
            checkAll(
                PropTestConfig(iterations = 100),
                fighterArb,
                fighterArb,
                Arb.list(tickInputs, 1..300),
            ) { a, b, ticks ->
                val engine = CombatEngine(table, fighters)
                simulate(engine.newMatch(a, b), ticks) shouldBe simulate(engine.newMatch(a, b), ticks)
            }
        }
    })

class InputMappingPropertyTest :
    FunSpec({
        // Feature: kingmoth, Property 21: Input method equivalence
        test("Property 21: keypad, keyboard and touch produce the same action and the same Match") {
            val controls = gameConfig.controls
            val mapping = InputMapping(controls, table.dash)
            checkAll(
                config,
                Arb.enum<com.kingmoth.core.config.ControlAction>(),
                Arb.enum<Press>(),
                fighterArb,
                fighterArb,
            ) { control, press, a, b ->
                val touch = mapping.toAction(control, press)
                val keypad =
                    controls.keypad
                        .filterValues { it == control }
                        .keys
                        .map { mapping.fromKeypad(it, press) }
                val keyboard =
                    controls.keyboard.filterValues { it == control }.keys.map {
                        mapping.fromKeyboard(
                            it,
                            press,
                        )
                    }
                (keypad + keyboard).forEach { it shouldBe touch }
                val engine = CombatEngine(table, fighters)
                val start = engine.newMatch(a, b)
                val viaTouch = engine.step(start, mapOf(Side.A to listOfNotNull(touch)))
                val viaKeys = engine.step(start, mapOf(Side.A to listOfNotNull((keypad + keyboard).first())))
                viaTouch shouldBe viaKeys
            }
        }
    })
