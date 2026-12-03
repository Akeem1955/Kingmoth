package com.kingmoth.core.combat

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.HitLevel
import com.kingmoth.core.config.SpecialEffect
import com.kingmoth.core.stats.FighterStats
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.of
import io.kotest.property.checkAll

private val game by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }
private val moveConfig = PropTestConfig(iterations = 120)

private fun fighter(
    health: Int,
    energy: Int,
    id: String?,
) = FighterInit.fresh(FighterStats(health, 0, 0, 0), energy, id)

/** Steps until [side]'s attack has finished, sending [inputs] for [defender] every tick. */
private fun playOut(
    engine: CombatEngine,
    start: MatchState,
    defender: List<Action>,
    ticks: Int = 60,
): List<MatchState> =
    (1..ticks).runningFold(start) { s, i -> engine.step(s, mapOf(Side.B to if (i == 1) defender else emptyList())) }

class MovesPropertyTest :
    FunSpec({
        val table = game.combat
        val engine = CombatEngine(table, game.fighters)

        test("a jump leaves the floor, stays under the jump height, and lands after airTicks") {
            checkAll(moveConfig, Arb.int(1..200)) { health ->
                val start = engine.newMatch(fighter(health, 0, null), fighter(health, 0, null))
                val states =
                    (1..table.jump.airTicks + 2).runningFold(start) { s, i ->
                        engine.step(s, if (i == 1) mapOf(Side.A to listOf(Action.Jump)) else emptyMap())
                    }
                states.all { it.a.height(table) in 0..table.jump.height } shouldBe true
                states.any { it.a.height(table) > table.airHitMaxHeight } shouldBe true
                states.last().a.airTick shouldBe null
            }
        }

        test("a crouching Fighter is never hit by a high attack, and a jumping one never by a low attack") {
            val levels = table.hitLevels
            val (high, low) =
                listOf(AttackKind.PUNCH to levels.punch, AttackKind.KICK to levels.kick).let { pairs ->
                    pairs.first { it.second == HitLevel.HIGH }.first to pairs.first { it.second == HitLevel.LOW }.first
                }
            checkAll(moveConfig, Arb.of(Action.CrouchStart, Action.Jump)) { dodge ->
                val kind = if (dodge == Action.CrouchStart) high else low
                val near =
                    engine.newMatch(fighter(100, 50, null), fighter(100, 50, null)).let { s ->
                        (1..30).fold(s) { acc, _ -> engine.step(acc, mapOf(Side.A to listOf(Action.Move(Dir.RIGHT)))) }
                    }
                val attacked =
                    engine.step(near, mapOf(Side.A to listOf(Action.Attack(kind)), Side.B to listOf(dodge)))
                val states = (1..20).runningFold(attacked) { s, _ -> engine.step(s, emptyMap()) }
                states.flatMap { it.events }.none { it is CombatEvent.Hit } shouldBe true
                // The same attack without the dodge lands, so the miss above comes from the dodge.
                val undodged = engine.step(near, mapOf(Side.A to listOf(Action.Attack(kind))))
                val control = (1..20).runningFold(undodged) { s, _ -> engine.step(s, emptyMap()) }
                control.flatMap { it.events }.any { it is CombatEvent.Hit } shouldBe true
            }
        }

        test("a counter special absorbs a hit that lands in its startup") {
            val counter = game.fighters.fighters.first { it.special.effect == SpecialEffect.Counter }
            val near =
                engine.newMatch(fighter(100, 50, null), fighter(100, 50, counter.id)).let { s ->
                    (1..30).fold(s) { acc, _ -> engine.step(acc, mapOf(Side.A to listOf(Action.Move(Dir.RIGHT)))) }
                }
            val start = engine.step(near, mapOf(Side.B to listOf(Action.Attack(AttackKind.COMBO))))
            val states =
                (1..table.punch.startupTicks + 2).runningFold(start) { s, i ->
                    engine.step(s, if (i == 1) mapOf(Side.A to listOf(Action.Attack(AttackKind.PUNCH))) else emptyMap())
                }
            states.flatMap { it.events }.any { it == CombatEvent.Absorbed(Side.A) } shouldBe true
            states.last().b.health shouldBe 100
        }

        test("a KO stays on screen for the round break, then the next round starts with full health") {
            checkAll(moveConfig, Arb.int(1..30)) { health ->
                val near =
                    engine.newMatch(fighter(200, 300, null), fighter(health, 0, null)).let { s ->
                        (1..30).fold(s) { acc, _ -> engine.step(acc, mapOf(Side.A to listOf(Action.Move(Dir.RIGHT)))) }
                    }
                var s = near
                var guard = 0
                while (s.phase != MatchPhase.ROUND_BREAK && guard++ < 600) {
                    s = engine.step(s, mapOf(Side.A to listOf(Action.Attack(AttackKind.PUNCH))))
                }
                s.phase shouldBe MatchPhase.ROUND_BREAK
                s.b.health shouldBe 0
                repeat(table.roundBreakTicks - 1) {
                    s = engine.step(s, mapOf(Side.A to listOf(Action.Attack(AttackKind.PUNCH))))
                    s.b.health shouldBe 0
                }
                s = engine.step(s, emptyMap())
                s.phase shouldBe MatchPhase.ROUND
                s.round shouldBe 2
                s.b.health shouldBe health
            }
        }

        test("an attack pressed during the last one's recovery is buffered and starts as soon as the Fighter is free") {
            checkAll(moveConfig, Arb.of(AttackKind.PUNCH, AttackKind.KICK)) { kind ->
                val def = kind.def(table)
                val total = def.startupTicks + def.activeTicks + def.recoveryTicks
                val pressAt = (total - table.inputBufferTicks / 2).coerceAtLeast(1)
                var s = engine.newMatch(fighter(100, 100, null), fighter(100, 0, null))
                s = engine.step(s, mapOf(Side.A to listOf(Action.Attack(kind))))
                val started = mutableListOf<Long>()
                repeat(total + table.inputBufferTicks) { i ->
                    val input = if (i + 1 == pressAt) listOf(Action.Attack(AttackKind.PUNCH)) else emptyList()
                    s = engine.step(s, mapOf(Side.A to input))
                    if (s.events.any { it == CombatEvent.AttackStarted(Side.A, AttackKind.PUNCH) }) started += s.tick
                }
                started.size shouldBe 1
            }
        }

        test("a heal special never raises health above the round-start health") {
            val healer = game.fighters.fighters.first { it.special.effect is SpecialEffect.Heal }
            checkAll(moveConfig, Arb.int(1..200)) { health ->
                val start = engine.newMatch(fighter(health, 50, healer.id), fighter(health, 50, null))
                val states =
                    playOut(
                        engine,
                        engine.step(start, mapOf(Side.A to listOf(Action.Attack(AttackKind.COMBO)))),
                        emptyList(),
                    )
                states.all { it.a.health <= it.roundStartHealthA } shouldBe true
            }
        }

        test("the computer opponent is deterministic and keeps energy within the Match rules") {
            val opponent = ComputerOpponent(table, game.fighters, game.opponent)
            checkAll(
                PropTestConfig(iterations = 100),
                Arb.long(),
                Arb.int(1..200),
                Arb.int(0..200),
                Arb.of(game.fighters.fighters.map { it.id }),
            ) { seed, health, energy, id ->
                fun run(): List<MatchState> {
                    var rngA = SplitMix64(seed)
                    var rngB = SplitMix64(seed xor 1L)
                    return (1..600).runningFold(
                        engine.newMatch(fighter(health, energy, id), fighter(health, energy, id)),
                    ) {
                        s,
                        _,
                        ->
                        val a = opponent.decide(s, Side.A, rngA).also { rngA = it.rng }
                        val b = opponent.decide(s, Side.B, rngB).also { rngB = it.rng }
                        engine.step(s, mapOf(Side.A to a.actions, Side.B to b.actions))
                    }
                }
                val states = run()
                states shouldBe run()
                states.all { it.a.energy in 0..energy && it.b.energy in 0..energy } shouldBe true
                // The round energy is one share of the pool; with the unreleased shares it never exceeds the pool.
                states.all { it.a.remainingPool in 0..energy && it.b.remainingPool in 0..energy } shouldBe true
            }
        }
    })
