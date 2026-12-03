package com.kingmoth.core.combat

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.SpecialEffect
import com.kingmoth.core.stats.FighterStats
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe

private val exitGame by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }

/**
 * Unit tests for the sudden-death exit and the draw outcome (fight-energy-actions-fix spec, task 3.4): who wins a
 * stuck sudden death, how the engine ends it, and which hits count as the last hit.
 */
class SuddenDeathExitTest :
    FunSpec({
        val table = exitGame.combat
        val engine = CombatEngine(table, exitGame.fighters)

        fun fighter(
            energy: Int,
            id: String? = null,
        ) = FighterInit.fresh(FighterStats(200, 0, 0, 0), energy, id)

        /** A sudden death in which neither Fighter has energy, with the given health and last-hit ticks. */
        fun stuck(
            healthA: Int,
            healthB: Int,
            lastHitA: Long?,
            lastHitB: Long?,
        ): MatchState {
            val start = engine.newMatch(fighter(0), fighter(0))
            return start.copy(
                tick = 2_000,
                phase = MatchPhase.SUDDEN_DEATH,
                roundTicksLeft = null,
                a = start.a.copy(health = healthA),
                b = start.b.copy(health = healthB),
                lastHitTickA = lastHitA,
                lastHitTickB = lastHitB,
            )
        }

        /** A's Fighter walked up to B, so a punch from A reaches. */
        fun closeIn(start: MatchState): MatchState =
            (1..30).fold(start) { s, _ -> engine.step(s, mapOf(Side.A to listOf(Action.Move(Dir.RIGHT)))) }

        test("resolveStuck: the Fighter with more health wins, whoever hit last") {
            resolveStuck(stuck(150, 120, null, 900)) shouldBe Side.A
            resolveStuck(stuck(120, 150, 900, null)) shouldBe Side.B
        }

        test("resolveStuck: with equal health, A wins when A landed the later last hit") {
            resolveStuck(stuck(150, 150, 900, 400)) shouldBe Side.A
            resolveStuck(stuck(150, 150, 900, null)) shouldBe Side.A
        }

        test("resolveStuck: with equal health, B wins when B landed the later last hit") {
            resolveStuck(stuck(150, 150, 400, 900)) shouldBe Side.B
            resolveStuck(stuck(150, 150, null, 900)) shouldBe Side.B
        }

        test("resolveStuck: equal health and last hits on the same tick is a draw") {
            resolveStuck(stuck(150, 150, 900, 900)) shouldBe null
        }

        test("resolveStuck: equal health and no hit in the Match is a draw") {
            resolveStuck(stuck(150, 150, null, null)) shouldBe null
        }

        test("a stuck sudden death with no deciding hit ends the Match as a draw on that tick") {
            val before = stuck(150, 150, null, null)
            val after = engine.step(before, emptyMap())
            val result = checkNotNull(after.result)
            after.phase shouldBe MatchPhase.MATCH_END
            result.outcome shouldBe MatchOutcome.Draw
            (result.roundWinsA to result.roundWinsB) shouldBe (before.roundWinsA to before.roundWinsB)
            result.remainingEnergyA shouldBe after.a.remainingPool
            result.remainingEnergyB shouldBe after.b.remainingPool
            after.events shouldBe listOf(CombatEvent.RoundEnded(null), CombatEvent.MatchEnded(result))
            after.roundWinner shouldBe null
        }

        test("a stuck sudden death decided by the last hit awards the round to the last hitter") {
            val after = engine.step(stuck(150, 150, 400, 900), emptyMap())
            after.events shouldBe listOf(CombatEvent.RoundEnded(Side.B))
            after.roundWinsB shouldBe 1
            after.roundWinner shouldBe Side.B
            (after.phase to after.afterBreak) shouldBe (MatchPhase.ROUND_BREAK to MatchPhase.ROUND)
        }

        test("a sudden death in which a Fighter can still attack is not stuck") {
            val before = stuck(150, 150, null, null).let { it.copy(a = it.a.copy(energy = table.punch.energyCost)) }
            val after = engine.step(before, emptyMap())
            after.phase shouldBe MatchPhase.SUDDEN_DEATH
            after.events shouldBe emptyList()
        }

        test("a blocked hit counts as the attacker's last hit on the tick it lands") {
            val near = closeIn(engine.newMatch(fighter(300), fighter(300)))
            val blocking = engine.step(near, mapOf(Side.B to listOf(Action.BlockStart)))
            blocking.b.blocking shouldBe true
            val states =
                (1..20).runningFold(blocking) { s, i ->
                    engine.step(s, if (i == 1) mapOf(Side.A to listOf(Action.Attack(AttackKind.PUNCH))) else emptyMap())
                }
            val hitState = states.first { s -> s.events.any { it is CombatEvent.Hit } }
            val hit = hitState.events.filterIsInstance<CombatEvent.Hit>().single()
            (hit.attacker to hit.blocked) shouldBe (Side.A to true)
            hitState.lastHitTickA shouldBe hitState.tick
            hitState.lastHitTickB shouldBe null
            states.last().lastHitTickA shouldBe hitState.tick
        }

        test("an absorbed hit is not a last hit") {
            val counter = exitGame.fighters.fighters.first { it.special.effect == SpecialEffect.Counter }
            val near = closeIn(engine.newMatch(fighter(300), fighter(300, counter.id)))
            val countering = engine.step(near, mapOf(Side.B to listOf(Action.Attack(AttackKind.COMBO))))
            val states =
                (1..table.punch.startupTicks + 2).runningFold(countering) { s, i ->
                    engine.step(s, if (i == 1) mapOf(Side.A to listOf(Action.Attack(AttackKind.PUNCH))) else emptyMap())
                }
            states.flatMap { it.events } shouldContain CombatEvent.Absorbed(Side.A)
            states.forEach { it.lastHitTickA shouldBe null }
        }
    })
