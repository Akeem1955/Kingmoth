package com.kingmoth.core.combat

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.of
import io.kotest.property.checkAll

/** An action that costs energy. */
private val energyActionArb: Arb<Action> =
    Arb.choice(Arb.enum<AttackKind>().map { Action.Attack(it) }, Arb.constant(Action.BlockStart))

/** Actions that never cost energy. */
private val freeActionArb: Arb<Action> =
    Arb.choice(
        Arb.enum<Dir>().map { Action.Move(it) },
        Arb.of(Action.BlockEnd, Action.Jump, Action.CrouchStart, Action.CrouchEnd),
    )

/**
 * One side's input for a tick: a single energy action alone, or only free actions. A tick never holds two energy
 * actions or a block lowered and raised again, so the energy a tick costs can be read from its events and states.
 */
private val accountedInputArb: Arb<List<Action>> =
    Arb.choice(energyActionArb.map { listOf(it) }, Arb.list(freeActionArb, 0..2))

private val accountedTicksArb: Arb<Map<Side, List<Action>>> =
    arbitrary { mapOf(Side.A to accountedInputArb.bind(), Side.B to accountedInputArb.bind()) }

/** The energy cost of [kind] for [fighter], read from the combat table or the roster Fighter's special. */
private fun configuredCost(
    fighter: FighterState,
    kind: AttackKind,
): Int {
    val roster = preservedGame.fighters.byId
    val special = fighter.fighterId?.let { roster.getValue(it).special }
    return if (kind == AttackKind.COMBO && special != null) {
        special.action.energyCost
    } else {
        kind.def(preservedTable).energyCost
    }
}

/** What [side] paid in the tick from [before] to [after]: each attack it started plus a block it raised. */
private fun paidThisTick(
    before: MatchState,
    after: MatchState,
    side: Side,
): Int {
    val fighter = before.fighter(side)
    val attacks =
        after.events
            .filterIsInstance<CombatEvent.AttackStarted>()
            .filter { it.side == side }
            .sumOf { configuredCost(fighter, it.kind) }
    val raisedBlock = !fighter.blocking && after.fighter(side).blocking
    return attacks + if (raisedBlock) preservedTable.block.energyCost else 0
}

/** Energy stays in 0..pool, never rises, and is unchanged across a round break and the reset after it. */
private fun assertEnergyCarriesOver(
    states: List<MatchState>,
    poolA: Int,
    poolB: Int,
) {
    states.forEach { s ->
        s.a.energy shouldBeInRange 0..poolA
        s.b.energy shouldBeInRange 0..poolB
    }
    states.zipWithNext().forEach { (before, after) ->
        Side.entries.forEach { side ->
            val held = before.fighter(side).energy
            after.fighter(side).energy shouldBeLessThanOrEqual held
            if (before.phase == MatchPhase.ROUND_BREAK) after.fighter(side).energy shouldBe held
        }
    }
}

/** Every drop in energy during a fighting tick is the cost of the actions started in that tick, charged once. */
private fun assertChargedOnce(states: List<MatchState>) {
    states.zipWithNext().filter { (before, _) -> before.phase in fightingPhases }.forEach { (before, after) ->
        Side.entries.forEach { side ->
            withClue({ "tick ${after.tick}, side $side" }) {
                (before.fighter(side).energy - after.fighter(side).energy) shouldBe paidThisTick(before, after, side)
            }
        }
    }
}

private fun costsEnergy(action: Action) = action is Action.Attack || action == Action.BlockStart

/** A Fighter that can start an attack or raise a block right now, with no buffered attack that could also start. */
private fun ready(f: FighterState) = f.action == null && f.airTick == null && !f.blocking && f.bufferedAttack == null

/**
 * Checks a single energy press by [side] in the tick from [before] to [after] against the energy held before the
 * step. Returns true when the press was performed and false when it was refused.
 */
private fun assertPressJudgedOnHeldEnergy(
    before: MatchState,
    after: MatchState,
    side: Side,
    action: Action,
): Boolean {
    val f = before.fighter(side)
    val next = after.fighter(side)
    val cost = if (action is Action.Attack) configuredCost(f, action.kind) else preservedTable.block.energyCost
    val affordable = f.energy >= cost && f.energy > 0
    val started = after.events.filterIsInstance<CombatEvent.AttackStarted>().filter { it.side == side }
    withClue({ "tick ${after.tick}, $side presses $action holding ${f.energy}, cost $cost" }) {
        if (affordable) {
            next.energy shouldBe f.energy - cost
            after.events shouldNotContain CombatEvent.InsufficientEnergy(side)
            if (action is Action.Attack) started shouldBe listOf(CombatEvent.AttackStarted(side, action.kind))
            if (action == Action.BlockStart) next.blocking shouldBe true
        } else {
            next.energy shouldBe f.energy
            after.events shouldContain CombatEvent.InsufficientEnergy(side)
            next.indicatorTicks shouldBe preservedTable.insufficientEnergyIndicatorTicks
            started shouldBe emptyList()
            next.blocking shouldBe false
        }
    }
    return affordable
}

/**
 * Preservation properties for the fight-energy-actions-fix spec (Property 2) on Match energy, cost and refusal, the
 * computer opponent, determinism and Match entry. Written before the fix against the unfixed engine, and kept valid
 * after it: energy carry-over is checked only for pools below the number of regular rounds (round share 0), and cost
 * and refusal are judged against the energy a Fighter holds before the step, never against the pool.
 *
 * Observed on the unfixed engine with the bundled tables: with pools 0 to 2 only a punch or a block (cost 2) is ever
 * affordable, so most Matches spend at most one action and run to time-up; energy during a round break and across the
 * reset is unchanged; every energy drop in a fighting tick matches the started attacks and raised blocks of that tick;
 * a refused press leaves the indicator at exactly 30 ticks.
 */
class FightEnergyPreservationTest :
    FunSpec({
        val engine = preservedEngine

        test("Property 2 (small pools): energy stays in 0..pool, never rises, carries over, and is the result") {
            var roundStarts = 0
            checkAll(
                preservedConfig,
                fighterPairArb(smallPoolArb, Arb.int(1..200)),
                matchLogArb(randomTicksArb, preservedRounds * roundWithBreakTicks),
            ) { (a, b), log ->
                val states = engine.playMatch(engine.newMatch(a, b), log)
                if (!engine.reachesStuckSuddenDeath(states)) {
                    assertEnergyCarriesOver(states, a.energy, b.energy)
                    roundStarts +=
                        states.zipWithNext().count { (before, after) ->
                            before.phase == MatchPhase.ROUND_BREAK && after.phase in fightingPhases
                        }
                    val last = states.last()
                    last.result?.let { result ->
                        result.remainingEnergyA shouldBe last.a.energy
                        result.remainingEnergyB shouldBe last.b.energy
                    }
                }
            }
            roundStarts shouldBeGreaterThan 0
        }

        test("Property 2 (cost and refusal): a press is charged once or refused, judged on the energy held") {
            var performed = 0
            var refused = 0
            checkAll(
                preservedConfig,
                fighterPairArb(anyPoolArb, Arb.int(1..200)),
                matchLogArb(accountedTicksArb, 2 * roundWithBreakTicks),
            ) { (a, b), log ->
                val states = engine.playMatch(engine.newMatch(a, b), log)
                assertChargedOnce(states)
                log.forEachIndexed { i, input ->
                    val before = states[i]
                    Side.entries.forEach { side ->
                        val press = input[side].orEmpty().singleOrNull()?.takeIf { costsEnergy(it) }
                        if (press != null && before.phase in fightingPhases && ready(before.fighter(side))) {
                            if (assertPressJudgedOnHeldEnergy(before, states[i + 1], side, press)) {
                                performed++
                            } else {
                                refused++
                            }
                        }
                    }
                }
            }
            performed shouldBeGreaterThan 0
            refused shouldBeGreaterThan 0
        }

        test("Property 2 (computer opponent): small pools follow the same energy rules, deterministic per seed") {
            val opponent = ComputerOpponent(preservedTable, preservedGame.fighters, preservedGame.opponent)
            checkAll(
                preservedConfig,
                Arb.long(),
                fighterPairArb(smallPoolArb, Arb.int(1..200)),
                Arb.int(1..2 * roundWithBreakTicks),
            ) { seed, (a, b), ticks ->
                fun run(): List<MatchState> {
                    var rngA = SplitMix64(seed)
                    var rngB = SplitMix64(seed xor 1L)
                    return (1..ticks).runningFold(engine.newMatch(a, b)) { s, _ ->
                        val moveA = opponent.decide(s, Side.A, rngA).also { rngA = it.rng }
                        val moveB = opponent.decide(s, Side.B, rngB).also { rngB = it.rng }
                        engine.step(s, mapOf(Side.A to moveA.actions, Side.B to moveB.actions))
                    }
                }
                val states = run()
                states shouldBe run()
                if (!engine.reachesStuckSuddenDeath(states)) {
                    assertEnergyCarriesOver(states, a.energy, b.energy)
                    assertChargedOnce(states)
                }
            }
        }

        test("Property 2 (determinism): the same Fighters and inputs give identical states on every tick") {
            checkAll(preservedConfig, fighterPairArb(anyPoolArb, Arb.int(1..200)), mixedLogArb(600)) { (a, b), log ->
                val other = CombatEngine(preservedTable, preservedGame.fighters)
                engine.playMatch(engine.newMatch(a, b), log) shouldBe other.playMatch(other.newMatch(a, b), log)
            }
        }

        test("Property 2 (Match entry): a Fighter with 0 health cannot enter a Match") {
            checkAll(
                preservedConfig,
                preservedFighterArb(anyPoolArb, Arb.int(1..200)),
                preservedFighterArb(anyPoolArb, Arb.int(1..200)),
                Arb.of(listOf(Side.A), listOf(Side.B), Side.entries),
            ) { a, b, empty ->
                val entrantA = if (Side.A in empty) a.copy(health = 0) else a
                val entrantB = if (Side.B in empty) b.copy(health = 0) else b
                shouldThrow<IllegalArgumentException> { engine.newMatch(entrantA, entrantB) }
                engine.newMatch(a, b).phase shouldBe MatchPhase.ROUND
            }
        }
    })
